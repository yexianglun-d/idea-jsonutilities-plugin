package thoven.achievement.net.jsonutil.endpoint

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * 在内存中解析请求变量，缺少任意变量时不会返回部分替换结果。
 */
object HttpVariableResolver {

    private val variablePattern = Regex("\\{\\{([^{}]+)}}")

    fun resolve(
        request: HttpRequestSnapshot,
        variables: JsonObject
    ): Result<HttpRequestSnapshot> {
        return runCatching {
            val texts = buildList {
                add(request.target)
                addAll(request.headers.values)
                request.body?.text?.let(::add)
            }
            val expressions = texts.flatMap { text ->
                variablePattern.findAll(text).map { it.groupValues[1].trim() }.toList()
            }.distinct()
            val missing = expressions.filter { expression ->
                expression.isEmpty() || findValue(variables, expression) == null
            }
            require(missing.isEmpty()) {
                "请求缺少环境变量: ${missing.joinToString()}"
            }

            request.copy(
                target = replaceVariables(request.target, variables),
                headers = request.headers.entries.associateTo(linkedMapOf()) { (name, value) ->
                    name to replaceVariables(value, variables)
                },
                body = request.body?.copy(
                    text = replaceVariables(request.body.text, variables)
                )
            )
        }
    }

    private fun replaceVariables(text: String, variables: JsonObject): String {
        return variablePattern.replace(text) { match ->
            val expression = match.groupValues[1].trim()
            renderValue(requireNotNull(findValue(variables, expression)))
        }
    }

    private fun findValue(variables: JsonObject, expression: String): JsonElement? {
        if (expression.isBlank()) {
            return null
        }

        var current: JsonElement = variables
        expression.split('.').forEach { segment ->
            if (segment.isBlank() || !current.isJsonObject) {
                return null
            }
            current = current.asJsonObject[segment] ?: return null
        }
        return current
    }

    private fun renderValue(value: JsonElement): String {
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
            value.asString
        } else {
            value.toString()
        }
    }
}
