package thoven.achievement.net.jsonutil.service

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * 根据 JSON 示例生成并校验常用的 JSON Schema Draft-07 结构。
 * 该服务只处理本地文本，不执行远程请求，也不上传用户数据。
 */
object JsonSchemaService {

    private const val DRAFT_07 = "http://json-schema.org/draft-07/schema#"
    private const val MAX_ERRORS = 20

    fun generate(json: String, indent: Int = 2): Result<String> {
        return runCatching {
            val value = JsonParser.parseString(json)
            val schema = JsonObject()
            schema.addProperty("\$schema", DRAFT_07)

            schemaFor(value).entrySet().forEach { (name, child) ->
                schema.add(name, child)
            }

            JsonFormatter.format(schema.toString(), indent).getOrThrow()
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(it) }
        )
    }

    fun validate(json: String, schema: String): Result<String> {
        return runCatching {
            val value = JsonParser.parseString(json)
            val schemaElement = JsonParser.parseString(schema)
            require(schemaElement.isJsonObject) { "JSON Schema 必须是对象" }

            val errors = mutableListOf<String>()
            validateElement(value, schemaElement.asJsonObject, "$", errors)
            if (errors.isEmpty()) {
                "JSON Schema 校验通过"
            } else {
                throw IllegalArgumentException(errors.joinToString("\n"))
            }
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(it) }
        )
    }

    private fun schemaFor(value: JsonElement): JsonObject {
        return when {
            value.isJsonObject -> objectSchema(value.asJsonObject)
            value.isJsonArray -> arraySchema(value.asJsonArray)
            value.isJsonPrimitive -> primitiveSchema(value)
            else -> JsonObject().apply { addProperty("type", "null") }
        }
    }

    private fun objectSchema(value: JsonObject): JsonObject {
        val schema = JsonObject()
        schema.addProperty("type", "object")

        val properties = JsonObject()
        val required = JsonArray()
        value.entrySet().forEach { (name, child) ->
            properties.add(name, schemaFor(child))
            required.add(name)
        }

        schema.add("properties", properties)
        if (required.size() > 0) {
            schema.add("required", required)
        }
        return schema
    }

    private fun arraySchema(value: JsonArray): JsonObject {
        val schema = JsonObject()
        schema.addProperty("type", "array")
        if (value.size() == 0) {
            schema.add("items", JsonObject())
            return schema
        }

        val itemSchema = value.map(::schemaFor).reduce(::mergeSchemas)
        schema.add("items", itemSchema)
        return schema
    }

    private fun primitiveSchema(value: JsonElement): JsonObject {
        val primitive = value.asJsonPrimitive
        val type = when {
            primitive.isBoolean -> "boolean"
            primitive.isString -> "string"
            primitive.isNumber -> if (isInteger(primitive.asString)) "integer" else "number"
            else -> "string"
        }
        return JsonObject().apply { addProperty("type", type) }
    }

    private fun mergeSchemas(left: JsonObject, right: JsonObject): JsonObject {
        val leftTypes = schemaTypes(left)
        val rightTypes = schemaTypes(right)
        if (leftTypes == rightTypes && leftTypes.singleOrNull() == "object") {
            return mergeObjectSchemas(left, right)
        }

        if (leftTypes == rightTypes && leftTypes.singleOrNull() == "array") {
            val result = JsonObject().apply { addProperty("type", "array") }
            val leftItems = left["items"]?.takeIf { it.isJsonObject }?.asJsonObject
            val rightItems = right["items"]?.takeIf { it.isJsonObject }?.asJsonObject
            if (leftItems != null && rightItems != null) {
                result.add("items", mergeSchemas(leftItems, rightItems))
            } else {
                result.add("items", JsonObject())
            }
            return result
        }

        val types = linkedSetOf<String>()
        types.addAll(leftTypes)
        types.addAll(rightTypes)
        return JsonObject().apply {
            if (types.size == 1) {
                addProperty("type", types.first())
            } else {
                add("type", JsonArray().also { types.forEach(it::add) })
            }
        }
    }

    private fun mergeObjectSchemas(left: JsonObject, right: JsonObject): JsonObject {
        val result = JsonObject().apply { addProperty("type", "object") }
        val properties = JsonObject()
        val leftProperties = left["properties"]?.takeIf { it.isJsonObject }?.asJsonObject
        val rightProperties = right["properties"]?.takeIf { it.isJsonObject }?.asJsonObject
        val names = linkedSetOf<String>()
        leftProperties?.keySet()?.let(names::addAll)
        rightProperties?.keySet()?.let(names::addAll)

        names.forEach { name ->
            val leftProperty = leftProperties?.get(name)?.takeIf { it.isJsonObject }?.asJsonObject
            val rightProperty = rightProperties?.get(name)?.takeIf { it.isJsonObject }?.asJsonObject
            properties.add(
                name,
                when {
                    leftProperty != null && rightProperty != null -> mergeSchemas(leftProperty, rightProperty)
                    leftProperty != null -> leftProperty
                    else -> rightProperty ?: JsonObject()
                }
            )
        }
        result.add("properties", properties)

        val required = requiredNames(left).intersect(requiredNames(right))
        if (required.isNotEmpty()) {
            result.add("required", JsonArray().also { required.forEach(it::add) })
        }
        return result
    }

    private fun validateElement(
        value: JsonElement,
        schema: JsonObject,
        path: String,
        errors: MutableList<String>
    ) {
        if (errors.size >= MAX_ERRORS) {
            return
        }

        val expectedTypes = schemaTypes(schema)
        if (expectedTypes.isNotEmpty() && expectedTypes.none { typeMatches(it, value) }) {
            errors.add("$path 类型不匹配：期望 ${expectedTypes.joinToString(" / ")}，实际 ${actualType(value)}")
            return
        }

        val enumValues = schema["enum"]?.takeIf { it.isJsonArray }?.asJsonArray
        if (enumValues != null && enumValues.none { it == value }) {
            errors.add("$path 不在 enum 允许值中")
            return
        }

        when {
            value.isJsonObject -> validateObject(value.asJsonObject, schema, path, errors)
            value.isJsonArray -> validateArray(value.asJsonArray, schema, path, errors)
        }
    }

    private fun validateObject(
        value: JsonObject,
        schema: JsonObject,
        path: String,
        errors: MutableList<String>
    ) {
        val required = schema["required"]?.takeIf { it.isJsonArray }?.asJsonArray.orEmpty()
        required.forEach { name ->
            if (name.isJsonPrimitive && !value.has(name.asString)) {
                errors.add("$path 缺少必填字段: ${name.asString}")
            }
        }

        val properties = schema["properties"]?.takeIf { it.isJsonObject }?.asJsonObject ?: return
        properties.entrySet().forEach { (name, propertySchema) ->
            if (value.has(name) && propertySchema.isJsonObject) {
                validateElement(value[name], propertySchema.asJsonObject, "$path.$name", errors)
            }
        }
    }

    private fun validateArray(
        value: JsonArray,
        schema: JsonObject,
        path: String,
        errors: MutableList<String>
    ) {
        val itemSchema = schema["items"]?.takeIf { it.isJsonObject }?.asJsonObject ?: return
        value.forEachIndexed { index, item ->
            validateElement(item, itemSchema, "$path[$index]", errors)
        }
    }

    private fun schemaTypes(schema: JsonObject): List<String> {
        val type = schema["type"] ?: return emptyList()
        return if (type.isJsonArray) {
            type.asJsonArray.mapNotNull { it.takeIf(JsonElement::isJsonPrimitive)?.asString }
        } else if (type.isJsonPrimitive) {
            listOf(type.asString)
        } else {
            emptyList()
        }
    }

    private fun requiredNames(schema: JsonObject): Set<String> {
        return schema["required"]
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?.mapNotNull { it.takeIf(JsonElement::isJsonPrimitive)?.asString }
            ?.toSet()
            .orEmpty()
    }

    private fun typeMatches(expected: String, value: JsonElement): Boolean {
        val actual = actualType(value)
        return expected == actual || (expected == "number" && actual == "integer")
    }

    private fun actualType(value: JsonElement): String {
        return when {
            value.isJsonNull -> "null"
            value.isJsonObject -> "object"
            value.isJsonArray -> "array"
            value.asJsonPrimitive.isBoolean -> "boolean"
            value.asJsonPrimitive.isNumber && isInteger(value.asJsonPrimitive.asString) -> "integer"
            value.asJsonPrimitive.isNumber -> "number"
            else -> "string"
        }
    }

    private fun isInteger(value: String): Boolean {
        return value.matches(Regex("-?(0|[1-9]\\d*)"))
    }
}
