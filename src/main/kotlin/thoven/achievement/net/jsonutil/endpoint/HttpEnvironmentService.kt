package thoven.achievement.net.jsonutil.endpoint

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.file.Files
import java.nio.file.Path

class HttpEnvironmentCatalog internal constructor(
    private val valuesByEnvironment: Map<String, JsonObject>
) {
    val names: List<String> = valuesByEnvironment.keys.sorted()

    fun variables(name: String): Result<JsonObject> {
        val variables = valuesByEnvironment[name]
            ?: return Result.failure(IllegalArgumentException("环境不存在: $name"))
        return Result.success(variables.deepCopy())
    }

    companion object {
        fun empty(): HttpEnvironmentCatalog = HttpEnvironmentCatalog(emptyMap())
    }
}

/**
 * 读取 IDEA HTTP Client 的 public/private 环境文件，不持久化变量值。
 */
object HttpEnvironmentService {

    private const val PUBLIC_ENV_FILE = "http-client.env.json"
    private const val PRIVATE_ENV_FILE = "http-client.private.env.json"

    fun load(projectRoot: Path, sourceFile: Path): Result<HttpEnvironmentCatalog> {
        return runCatching {
            val normalizedRoot = projectRoot.toRealPath()
            val normalizedSource = sourceFile.toRealPath()
            require(normalizedSource.startsWith(normalizedRoot)) {
                "HTTP 请求文件位于项目目录之外"
            }

            val sourceDirectory = normalizedSource.parent
                ?: throw IllegalArgumentException("HTTP 请求文件缺少父目录")
            val directories = generateSequence(sourceDirectory) { directory ->
                directory.parent?.takeIf { it.startsWith(normalizedRoot) }
            }.takeWhile { it.startsWith(normalizedRoot) }
                .toList()
                .asReversed()

            val publicValues = linkedMapOf<String, JsonObject>()
            val privateValues = linkedMapOf<String, JsonObject>()
            directories.forEach { directory ->
                mergeFile(publicValues, directory.resolve(PUBLIC_ENV_FILE))
            }
            directories.forEach { directory ->
                mergeFile(privateValues, directory.resolve(PRIVATE_ENV_FILE))
            }

            val merged = linkedMapOf<String, JsonObject>()
            publicValues.forEach { (name, values) ->
                mergeEnvironment(merged, name, values)
            }
            privateValues.forEach { (name, values) ->
                mergeEnvironment(merged, name, values)
            }
            HttpEnvironmentCatalog(merged.mapValues { (_, values) -> values.deepCopy() })
        }
    }

    private fun mergeFile(target: MutableMap<String, JsonObject>, file: Path) {
        if (!Files.isRegularFile(file)) {
            return
        }

        val environments = readEnvironmentFile(file)
        environments.forEach { (name, values) ->
            mergeEnvironment(target, name, values)
        }
    }

    private fun readEnvironmentFile(file: Path): Map<String, JsonObject> {
        return try {
            Files.newBufferedReader(file).use { reader ->
                val root = JsonParser.parseReader(reader)
                require(root.isJsonObject) { "根节点必须是 JSON 对象" }
                root.asJsonObject.entrySet().associate { (name, value) ->
                    require(value.isJsonObject) { "环境 $name 必须是 JSON 对象" }
                    name to value.asJsonObject.deepCopy()
                }
            }
        } catch (error: Exception) {
            throw IllegalArgumentException(
                "环境文件 ${file.fileName} 解析失败: ${error.message ?: "未知错误"}",
                error
            )
        }
    }

    private fun mergeEnvironment(
        target: MutableMap<String, JsonObject>,
        name: String,
        incoming: JsonObject
    ) {
        val existing = target.getOrPut(name) { JsonObject() }
        deepMerge(existing, incoming)
    }

    private fun deepMerge(target: JsonObject, incoming: JsonObject) {
        incoming.entrySet().forEach { (name, incomingValue) ->
            val currentValue = target[name]
            if (currentValue?.isJsonObject == true && incomingValue.isJsonObject) {
                deepMerge(currentValue.asJsonObject, incomingValue.asJsonObject)
            } else {
                target.add(name, copyJson(incomingValue))
            }
        }
    }

    private fun copyJson(value: JsonElement): JsonElement = value.deepCopy()
}
