package thoven.achievement.net.jsonutil.endpoint

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class RequestParameterLocation {
    PATH,
    QUERY
}

data class RequestParameterDraft(
    val location: RequestParameterLocation,
    val name: String,
    val value: String,
    val enabled: Boolean = true
)

data class RequestHeaderDraft(
    val name: String,
    val value: String,
    val enabled: Boolean = true
)

/**
 * 可编辑请求草稿。转换结果仍使用既有 HttpRequestSnapshot 执行链路。
 */
data class RequestDraft(
    val method: String,
    val url: String,
    val parameters: List<RequestParameterDraft> = emptyList(),
    val headers: List<RequestHeaderDraft> = emptyList(),
    val body: String? = null,
    val source: EndpointSourceSnapshot? = null,
    val warnings: List<String> = emptyList(),
    val requestRange: SourceRange = SourceRange(0, 0)
) {

    fun toEndpoint(): Result<HttpEndpointSnapshot> {
        return runCatching {
            val normalizedMethod = method.trim().uppercase()
            require(normalizedMethod.isNotBlank() && normalizedMethod != ANY_METHOD) {
                "请先选择具体 HTTP Method"
            }
            require(url.isNotBlank()) { "请求 URL 不能为空" }

            val enabledHeaders = headers.filter { it.enabled }
            enabledHeaders.forEach { require(it.name.isNotBlank()) { "请求头名称不能为空" } }
            val duplicate = enabledHeaders
                .groupBy { it.name.lowercase() }
                .entries
                .firstOrNull { it.value.size > 1 }
            require(duplicate == null) { "存在重复请求头: ${duplicate?.value?.first()?.name}" }

            var target = url.trim()
            parameters.filter { it.enabled && it.location == RequestParameterLocation.PATH }
                .forEach { parameter ->
                    require(parameter.name.isNotBlank()) { "路径参数名称不能为空" }
                    val placeholder = "{${parameter.name}}"
                    require(target.contains(placeholder)) { "路径参数未出现在 URL 中: ${parameter.name}" }
                    target = target.replace(placeholder, encodeComponent(parameter.value))
                }

            val query = parameters
                .filter { it.enabled && it.location == RequestParameterLocation.QUERY }
                .joinToString("&") { parameter ->
                    require(parameter.name.isNotBlank()) { "查询参数名称不能为空" }
                    "${encodeComponent(parameter.name)}=${encodeComponent(parameter.value)}"
                }
            if (query.isNotEmpty()) {
                target += if (target.contains('?')) "&$query" else "?$query"
            }

            val request = HttpRequestSnapshot(
                method = normalizedMethod,
                target = target,
                headers = enabledHeaders.associateTo(linkedMapOf()) { it.name to it.value },
                body = body?.let { EndpointPayloadSnapshot(PayloadKind.REQUEST, it, null) },
                requestRange = requestRange
            )
            HttpEndpointSnapshot(
                request = request,
                sourceFilePath = source?.sourceFilePath,
                source = source
            )
        }
    }

    companion object {
        private const val ANY_METHOD = "ANY"
        private val variablePattern = Regex("\\{\\{[^{}]+}}")

        fun fromEndpoint(endpoint: HttpEndpointSnapshot): RequestDraft {
            val targetParts = endpoint.request.target.split('?', limit = 2)
            val parameters = targetParts.getOrNull(1)
                ?.split('&')
                ?.filter { it.isNotBlank() }
                ?.map { pair ->
                    val parts = pair.split('=', limit = 2)
                    RequestParameterDraft(
                        location = RequestParameterLocation.QUERY,
                        name = decodeComponent(parts[0]),
                        value = decodeComponent(parts.getOrElse(1) { "" })
                    )
                }
                .orEmpty()
            return RequestDraft(
                method = endpoint.request.method,
                url = targetParts[0],
                parameters = parameters,
                headers = endpoint.request.headers.map { (name, value) ->
                    RequestHeaderDraft(name, value)
                },
                body = endpoint.request.body?.text,
                source = endpoint.source,
                requestRange = endpoint.request.requestRange
            )
        }

        private fun encodeComponent(value: String): String {
            val result = StringBuilder()
            var cursor = 0
            variablePattern.findAll(value).forEach { match ->
                result.append(urlEncode(value.substring(cursor, match.range.first)))
                result.append(match.value)
                cursor = match.range.last + 1
            }
            result.append(urlEncode(value.substring(cursor)))
            return result.toString()
        }

        private fun urlEncode(value: String): String {
            return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
        }

        private fun decodeComponent(value: String): String {
            return runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8) }
                .getOrDefault(value)
        }
    }
}
