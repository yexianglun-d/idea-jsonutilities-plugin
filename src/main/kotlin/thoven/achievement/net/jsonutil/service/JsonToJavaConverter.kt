package thoven.achievement.net.jsonutil.service

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * JSON 转 Java 实体类转换器
 */
object JsonToJavaConverter {

    private const val INDENT = "    "

    /**
     * 将 JSON 转换为 Java 实体类
     */
    fun convert(
        json: String,
        className: String = "JsonEntity",
        useSerializable: Boolean = true
    ): Result<String> {
        return try {
            val jsonElement = JsonParser.parseString(json)

            if (!jsonElement.isJsonObject) {
                return Result.failure(IllegalArgumentException("JSON 必须是对象结构，才能生成 Java 实体类"))
            }

            val rootClass = buildClassSpec(
                jsonObject = jsonElement.asJsonObject,
                className = sanitizeClassName(className).ifBlank { "JsonEntity" }
            )

            val imports = linkedSetOf<String>()
            if (useSerializable) {
                imports.add("import java.io.Serializable;")
            }
            if (containsList(rootClass)) {
                imports.add("import java.util.List;")
            }

            val result = buildString {
                appendLine("// Generated from JSON")
                appendLine()

                imports.forEach { appendLine(it) }
                if (imports.isNotEmpty()) {
                    appendLine()
                }

                append(renderClass(rootClass, useSerializable, level = 0, root = true))
            }

            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class ClassSpec(
        val name: String,
        val fields: List<FieldSpec>,
        val nestedClasses: List<ClassSpec>
    )

    private data class FieldSpec(
        val name: String,
        val type: String
    )

    private data class TypeResolution(
        val type: String,
        val nestedClass: ClassSpec? = null
    )

    /**
     * 递归构建类定义。
     */
    private fun buildClassSpec(
        jsonObject: JsonObject,
        className: String
    ): ClassSpec {
        val fields = mutableListOf<FieldSpec>()
        val nestedClasses = mutableListOf<ClassSpec>()
        val usedNestedNames = mutableSetOf<String>()

        jsonObject.entrySet().forEachIndexed { index, (key, value) ->
            val fieldName = sanitizeFieldName(key).ifBlank { "field${index + 1}" }
            val suggestedClassName = nextAvailableClassName(
                baseName = toClassName(fieldName),
                usedNames = usedNestedNames
            )
            val resolution = resolveType(value, suggestedClassName)

            fields.add(FieldSpec(fieldName, resolution.type))
            resolution.nestedClass?.let { nestedClasses.add(it) }
        }

        return ClassSpec(className, fields, nestedClasses)
    }

    /**
     * 获取字段类型。
     */
    private fun resolveType(
        element: JsonElement,
        suggestedClassName: String
    ): TypeResolution {
        return when {
            element.isJsonPrimitive -> TypeResolution(resolvePrimitiveType(element))
            element.isJsonObject -> {
                val nestedClass = buildClassSpec(element.asJsonObject, suggestedClassName)
                TypeResolution(nestedClass.name, nestedClass)
            }

            element.isJsonArray -> resolveArrayType(element, suggestedClassName)
            element.isJsonNull -> TypeResolution("Object")
            else -> TypeResolution("Object")
        }
    }

    private fun resolveArrayType(
        element: JsonElement,
        suggestedClassName: String
    ): TypeResolution {
        val array = element.asJsonArray
        if (array.size() == 0) {
            return TypeResolution("List<Object>")
        }

        val nonNullItems = array.filterNot { it.isJsonNull }
        if (nonNullItems.isEmpty()) {
            return TypeResolution("List<Object>")
        }

        val firstItem = nonNullItems.first()
        val firstCategory = typeCategory(firstItem)
        if (nonNullItems.any { typeCategory(it) != firstCategory }) {
            return TypeResolution("List<Object>")
        }

        val itemResolution = resolveType(firstItem, "${suggestedClassName}Item")
        return TypeResolution("List<${itemResolution.type}>", itemResolution.nestedClass)
    }

    private fun resolvePrimitiveType(element: JsonElement): String {
        val primitive = element.asJsonPrimitive
        return when {
            primitive.isBoolean -> "Boolean"
            primitive.isNumber -> {
                val numericValue = primitive.asString
                when {
                    numericValue.contains(".") || numericValue.contains("e", ignoreCase = true) -> "Double"
                    numericValue.toLongOrNull() == null -> "Double"
                    numericValue.toLong() > Int.MAX_VALUE || numericValue.toLong() < Int.MIN_VALUE -> "Long"
                    else -> "Integer"
                }
            }

            else -> "String"
        }
    }

    private fun typeCategory(element: JsonElement): String {
        return when {
            element.isJsonNull -> "null"
            element.isJsonObject -> "object"
            element.isJsonArray -> "array"
            element.isJsonPrimitive -> resolvePrimitiveType(element)
            else -> "object"
        }
    }

    /**
     * 渲染 Java 类。
     */
    private fun renderClass(
        classSpec: ClassSpec,
        useSerializable: Boolean,
        level: Int,
        root: Boolean
    ): String {
        val indent = INDENT.repeat(level)
        val nestedIndent = INDENT.repeat(level + 1)
        val classKeyword = if (root) "public class" else "public static class"

        return buildString {
            append(indent)
            append(classKeyword)
            append(' ')
            append(classSpec.name)
            if (useSerializable) {
                append(" implements Serializable")
            }
            appendLine(" {")

            if (useSerializable) {
                append(nestedIndent)
                appendLine("private static final long serialVersionUID = 1L;")
                appendLine()
            }

            classSpec.fields.forEach { field ->
                append(nestedIndent)
                append("private ")
                append(field.type)
                append(' ')
                append(field.name)
                appendLine(";")
            }

            if (classSpec.fields.isNotEmpty()) {
                appendLine()
            }

            classSpec.fields.forEachIndexed { index, field ->
                append(nestedIndent)
                append("public ")
                append(field.type)
                append(" get")
                append(capitalizeFirst(field.name))
                appendLine("() {")
                append(nestedIndent)
                append(INDENT)
                append("return ")
                append(field.name)
                appendLine(";")
                append(nestedIndent)
                appendLine("}")
                appendLine()

                append(nestedIndent)
                append("public void set")
                append(capitalizeFirst(field.name))
                append('(')
                append(field.type)
                append(' ')
                append(field.name)
                appendLine(") {")
                append(nestedIndent)
                append(INDENT)
                append("this.")
                append(field.name)
                append(" = ")
                append(field.name)
                appendLine(";")
                append(nestedIndent)
                appendLine("}")

                if (index != classSpec.fields.lastIndex || classSpec.nestedClasses.isNotEmpty()) {
                    appendLine()
                }
            }

            classSpec.nestedClasses.forEachIndexed { index, nestedClass ->
                append(renderClass(nestedClass, useSerializable, level + 1, root = false))
                if (index != classSpec.nestedClasses.lastIndex) {
                    appendLine()
                    appendLine()
                } else {
                    appendLine()
                }
            }

            append(indent)
            append('}')
        }
    }

    private fun containsList(classSpec: ClassSpec): Boolean {
        if (classSpec.fields.any { it.type.startsWith("List<") }) {
            return true
        }

        return classSpec.nestedClasses.any { containsList(it) }
    }

    private fun nextAvailableClassName(baseName: String, usedNames: MutableSet<String>): String {
        val sanitizedBaseName = sanitizeClassName(baseName).ifBlank { "NestedModel" }
        var candidate = sanitizedBaseName
        var suffix = 2

        while (!usedNames.add(candidate)) {
            candidate = "$sanitizedBaseName$suffix"
            suffix++
        }

        return candidate
    }

    /**
     * 清理字段名。
     */
    private fun sanitizeFieldName(name: String): String {
        val pieces = name
            .trim()
            .split(Regex("[^a-zA-Z0-9]+"))
            .filter { it.isNotBlank() }

        var result = when {
            pieces.isEmpty() -> ""
            else -> pieces.first().replaceFirstChar { it.lowercaseChar() } +
                pieces.drop(1).joinToString("") { capitalizeFirst(it) }
        }

        if (result.isNotEmpty() && result[0].isDigit()) {
            result = "_$result"
        }

        if (isJavaKeyword(result)) {
            result = "_$result"
        }

        return result
    }

    private fun sanitizeClassName(name: String): String {
        val words = name
            .trim()
            .split(Regex("[^a-zA-Z0-9]+"))
            .filter { it.isNotBlank() }

        var result = if (words.isEmpty()) {
            ""
        } else {
            words.joinToString("") { capitalizeFirst(it) }
        }

        if (result.isNotEmpty() && result[0].isDigit()) {
            result = "Json$result"
        }

        if (isJavaKeyword(result.lowercase())) {
            result = "${result}Model"
        }

        return result
    }

    private fun toClassName(fieldName: String): String {
        return sanitizeClassName(fieldName).ifBlank { "NestedModel" }
    }

    /**
     * 首字母大写。
     */
    private fun capitalizeFirst(str: String): String {
        return if (str.isEmpty()) str else str.replaceFirstChar { it.uppercaseChar() }
    }

    /**
     * 检查是否是 Java 关键字。
     */
    private fun isJavaKeyword(word: String): Boolean {
        val keywords = setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char",
            "class", "const", "continue", "default", "do", "double", "else", "enum",
            "extends", "final", "finally", "float", "for", "goto", "if", "implements",
            "import", "instanceof", "int", "interface", "long", "native", "new", "package",
            "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient",
            "try", "void", "volatile", "while"
        )
        return keywords.contains(word)
    }
}
