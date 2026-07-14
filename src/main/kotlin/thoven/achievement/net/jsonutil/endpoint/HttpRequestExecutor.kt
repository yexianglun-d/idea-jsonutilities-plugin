package thoven.achievement.net.jsonutil.endpoint

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.Base64

data class ExecutedHttpResponse(
    val body: String,
    val metadata: EndpointResponseMetadata
)

/**
 * 执行已经解析完成的 HTTP 请求。环境变量必须在发送前完成替换。
 */
object HttpRequestExecutor {

    private val client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()

    private val unresolvedVariable = Regex("\\{\\{[^}]+}}")
    private val restrictedHeaders = setOf(
        "connection",
        "content-length",
        "expect",
        "host",
        "upgrade"
    )
    private val supportedMethods = setOf(
        "GET",
        "POST",
        "PUT",
        "PATCH",
        "DELETE",
        "HEAD",
        "OPTIONS",
        "TRACE"
    )

    fun execute(request: HttpRequestSnapshot): Result<ExecutedHttpResponse> {
        return runCatching {
            validateRequest(request)

            val method = request.method.uppercase()
            val builder = HttpRequest.newBuilder(URI.create(request.target))
                .timeout(Duration.ofSeconds(30))

            request.headers.forEach { (name, value) ->
                builder.header(name, value)
            }

            val bodyPublisher = request.body?.text?.let {
                HttpRequest.BodyPublishers.ofString(it, StandardCharsets.UTF_8)
            } ?: HttpRequest.BodyPublishers.noBody()
            builder.method(method, bodyPublisher)

            val startedAt = System.nanoTime()
            val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray())
            val durationMillis = (System.nanoTime() - startedAt) / 1_000_000
            val headers = response.headers().map()
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .mapValues { (_, values) -> values.toList() }

            ExecutedHttpResponse(
                body = decodeBody(response.body(), response),
                metadata = EndpointResponseMetadata(
                    statusCode = response.statusCode(),
                    headers = headers,
                    durationMillis = durationMillis,
                    receivedAtEpochMillis = System.currentTimeMillis()
                )
            )
        }
    }

    private fun validateRequest(request: HttpRequestSnapshot) {
        val method = request.method.uppercase()
        require(method in supportedMethods) { "暂不支持 HTTP 方法: $method" }

        val unresolved = buildList {
            addAll(unresolvedVariable.findAll(request.target).map { it.value })
            request.headers.values.forEach { value ->
                addAll(unresolvedVariable.findAll(value).map { it.value })
            }
            request.body?.text?.let { body ->
                addAll(unresolvedVariable.findAll(body).map { it.value })
            }
        }.distinct()
        require(unresolved.isEmpty()) {
            "请求仍包含未解析变量: ${unresolved.joinToString()}"
        }

        val uri = runCatching { URI.create(request.target) }
            .getOrElse { throw IllegalArgumentException("请求 URL 无效: ${it.message}") }
        require(uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
            "仅支持 http 和 https 请求"
        }
        require(!uri.host.isNullOrBlank()) { "请求 URL 缺少主机地址" }

        val restricted = request.headers.keys.filter { it.lowercase() in restrictedHeaders }
        require(restricted.isEmpty()) {
            "JDK HTTP Client 不允许手动设置请求头: ${restricted.joinToString()}"
        }
    }

    private fun decodeBody(bytes: ByteArray, response: HttpResponse<ByteArray>): String {
        if (bytes.isEmpty()) {
            return ""
        }

        val contentType = response.headers().firstValue("Content-Type").orElse("")
        if (!isTextual(contentType)) {
            val preview = Base64.getEncoder().encodeToString(bytes.take(96).toByteArray())
            return buildString {
                appendLine("[二进制响应，${bytes.size} 字节，Content-Type: ${contentType.ifBlank { "未知" }}]")
                append("Base64 预览: $preview")
            }
        }

        return String(bytes, responseCharset(contentType))
    }

    private fun isTextual(contentType: String): Boolean {
        if (contentType.isBlank()) {
            return true
        }
        val normalized = contentType.lowercase()
        return normalized.startsWith("text/") || listOf(
            "json",
            "xml",
            "javascript",
            "yaml",
            "x-www-form-urlencoded",
            "graphql"
        ).any(normalized::contains)
    }

    private fun responseCharset(contentType: String): Charset {
        val charsetName = Regex("charset\\s*=\\s*[\"']?([^;\"']+)", RegexOption.IGNORE_CASE)
            .find(contentType)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
        return charsetName
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: StandardCharsets.UTF_8
    }
}
