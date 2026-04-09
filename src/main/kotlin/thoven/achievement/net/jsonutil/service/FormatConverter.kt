package thoven.achievement.net.jsonutil.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.util.Properties

/**
 * 格式转换服务
 * JSON ⇌ YAML ⇌ Properties
 */
object FormatConverter {

    private val jsonMapper = ObjectMapper()
    private val yamlMapper = ObjectMapper(
        YAMLFactory()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
    )

    /**
     * JSON 转 YAML
     */
    fun jsonToYaml(json: String): Result<String> {
        return try {
            JsonParser.parseString(json)
            val jsonNode = jsonMapper.readTree(json)
            Result.success(yamlMapper.writeValueAsString(jsonNode).trimEnd())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * YAML 转 JSON
     */
    fun yamlToJson(yaml: String, indent: Int = 2): Result<String> {
        return try {
            val yamlNode = yamlMapper.readTree(yaml)
            val rawJson = jsonMapper.writeValueAsString(yamlNode)
            val json = JsonFormatter.format(rawJson, indent).getOrDefault(rawJson)
            Result.success(json)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * JSON 转 Properties
     * 将嵌套的 JSON 扁平化为 properties 格式
     */
    fun jsonToProperties(json: String): Result<String> {
        return try {
            val jsonElement = JsonParser.parseString(json)

            if (!jsonElement.isJsonObject) {
                return Result.failure(IllegalArgumentException("JSON 必须是对象结构，才能转换为 Properties"))
            }

            val flattened = linkedMapOf<String, String?>()
            flattenElement(jsonElement, prefix = "", flattened)

            val propertiesText = buildString {
                appendLine("#Generated from JSON")
                flattened.forEach { (key, value) ->
                    append(escapePropertyKey(key))
                    append('=')
                    append(escapePropertyValue(value))
                    appendLine()
                }
            }.trimEnd()

            Result.success(propertiesText)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Properties 转 JSON
     */
    fun propertiesToJson(propertiesText: String, indent: Int = 2): Result<String> {
        return try {
            val properties = Properties()
            properties.load(propertiesText.reader())

            val rootMap = linkedMapOf<String, Any?>()

            properties.forEach { key, value ->
                setNestedValue(rootMap, key.toString(), value.toString())
            }

            val rawJson = jsonMapper.writeValueAsString(rootMap)
            val json = JsonFormatter.format(rawJson, indent).getOrDefault(rawJson)
            Result.success(json)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 扁平化 JSON 元素。
     */
    private fun flattenElement(
        element: JsonElement,
        prefix: String,
        flattened: MutableMap<String, String?>
    ) {
        when {
            element.isJsonObject -> {
                element.asJsonObject.entrySet().forEach { (key, value) ->
                    val newKey = if (prefix.isEmpty()) key else "$prefix.$key"
                    flattenElement(value, newKey, flattened)
                }
            }

            element.isJsonArray -> {
                element.asJsonArray.forEachIndexed { index, item ->
                    val newKey = "$prefix[$index]"
                    flattenElement(item, newKey, flattened)
                }
            }

            element.isJsonNull -> {
                flattened[prefix] = null
            }

            else -> {
                flattened[prefix] = element.asJsonPrimitive.asString
            }
        }
    }

    private sealed interface PathToken {
        data class Property(val name: String) : PathToken
        data class Index(val value: Int) : PathToken
    }

    /**
     * 设置嵌套值。
     */
    private fun setNestedValue(root: MutableMap<String, Any?>, key: String, value: String) {
        val tokens = parsePath(key)
        if (tokens.isEmpty()) {
            return
        }

        insertValue(root, tokens, parseValue(value))
    }

    @Suppress("UNCHECKED_CAST")
    private fun insertValue(
        container: Any,
        tokens: List<PathToken>,
        value: Any?
    ) {
        val current = tokens.first()

        if (tokens.size == 1) {
            when (current) {
                is PathToken.Property -> {
                    (container as MutableMap<String, Any?>)[current.name] = value
                }

                is PathToken.Index -> {
                    val list = container as MutableList<Any?>
                    ensureListSize(list, current.value)
                    list[current.value] = value
                }
            }
            return
        }

        val nextToken = tokens[1]
        val nextContainer = when (current) {
            is PathToken.Property -> {
                val map = container as MutableMap<String, Any?>
                val existing = map[current.name]
                val resolved = ensureContainer(existing, nextToken)
                map[current.name] = resolved
                resolved
            }

            is PathToken.Index -> {
                val list = container as MutableList<Any?>
                ensureListSize(list, current.value)
                val existing = list[current.value]
                val resolved = ensureContainer(existing, nextToken)
                list[current.value] = resolved
                resolved
            }
        }

        insertValue(nextContainer, tokens.drop(1), value)
    }

    private fun ensureContainer(existing: Any?, nextToken: PathToken): Any {
        return when (nextToken) {
            is PathToken.Property -> existing as? MutableMap<*, *> ?: linkedMapOf<String, Any?>()
            is PathToken.Index -> existing as? MutableList<*> ?: mutableListOf<Any?>()
        }
    }

    private fun ensureListSize(list: MutableList<Any?>, index: Int) {
        while (list.size <= index) {
            list.add(null)
        }
    }

    private fun parsePath(key: String): List<PathToken> {
        val tokens = mutableListOf<PathToken>()
        val current = StringBuilder()
        var index = 0

        while (index < key.length) {
            when (val char = key[index]) {
                '.' -> {
                    if (current.isNotEmpty()) {
                        tokens.add(PathToken.Property(current.toString()))
                        current.clear()
                    }
                }

                '[' -> {
                    if (current.isNotEmpty()) {
                        tokens.add(PathToken.Property(current.toString()))
                        current.clear()
                    }

                    val endIndex = key.indexOf(']', startIndex = index)
                    if (endIndex < 0) {
                        current.append(key.substring(index))
                        break
                    }

                    val arrayIndex = key.substring(index + 1, endIndex).toIntOrNull()
                    if (arrayIndex != null) {
                        tokens.add(PathToken.Index(arrayIndex))
                    }
                    index = endIndex
                }

                else -> current.append(char)
            }
            index++
        }

        if (current.isNotEmpty()) {
            tokens.add(PathToken.Property(current.toString()))
        }

        return tokens
    }

    /**
     * 解析值类型。
     */
    private fun parseValue(value: String): Any? {
        return when {
            value.equals("null", ignoreCase = true) -> null
            value.equals("true", ignoreCase = true) -> true
            value.equals("false", ignoreCase = true) -> false
            value.toIntOrNull() != null -> value.toInt()
            value.toLongOrNull() != null -> value.toLong()
            value.toDoubleOrNull() != null -> value.toDouble()
            else -> value
        }
    }

    private fun escapePropertyKey(key: String): String {
        return key
            .replace("\\", "\\\\")
            .replace(" ", "\\ ")
            .replace("=", "\\=")
            .replace(":", "\\:")
    }

    private fun escapePropertyValue(value: String?): String {
        val actual = value ?: "null"
        return actual
            .replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}
