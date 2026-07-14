package thoven.achievement.net.jsonutil.endpoint

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 将当前端点上下文转换为可复制的安全摘要。
 * 默认不包含请求体，避免用户无意间复制敏感业务数据。
 */
object EndpointContextFormatter {

    private val responseTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault())

    private val sensitiveHeaderNames = setOf(
        "authorization",
        "proxy-authorization",
        "cookie",
        "set-cookie",
        "x-api-key",
        "x-auth-token",
        "x-access-token"
    )

    fun format(context: EndpointContext): String {
        val endpoint = context.endpoint
        if (endpoint == null) {
            return buildString {
                appendLine("API Workbench 独立文本")
                appendLine("当前载荷: ${payloadLabel(context.activePayload)}")
                appendLine("文本状态: ${payloadState(context.response)}")
            }.trimEnd()
        }

        val request = endpoint.request
        return buildString {
            appendLine("${request.method} ${request.target}")
            appendLine("来源: ${endpoint.sourceFilePath ?: "当前编辑器"}")
            appendLine("请求范围: ${request.requestRange.start}-${request.requestRange.end}")
            appendLine("当前载荷: ${payloadLabel(context.activePayload)}")
            appendLine("请求头:")
            if (request.headers.isEmpty()) {
                appendLine("  （无）")
            } else {
                request.headers.forEach { (name, value) ->
                    appendLine("  $name: ${displayHeaderValue(name, value)}")
                }
            }
            appendLine("请求体: ${payloadState(request.body)}")
            appendLine("响应: ${responseState(context)}")
            context.responseMetadata?.let { metadata ->
                appendLine("响应头:")
                appendResponseHeaders(metadata.headers)
            }
        }.trimEnd()
    }

    fun responseDetails(context: EndpointContext): String {
        val response = context.response ?: return "尚未获得响应。"
        val metadata = context.responseMetadata
            ?: return "当前响应由编辑器选区手动导入，没有 HTTP 状态码、耗时或响应头信息。\n\n响应体: ${payloadState(response)}"

        return buildString {
            appendLine("HTTP ${metadata.statusCode}")
            appendLine("耗时: ${metadata.durationMillis} ms")
            appendLine(
                "接收时间: ${responseTimeFormatter.format(Instant.ofEpochMilli(metadata.receivedAtEpochMillis))}"
            )
            appendLine("响应体: ${payloadState(response)}")
            appendLine()
            appendLine("响应头:")
            appendResponseHeaders(metadata.headers)
        }.trimEnd()
    }

    fun summary(context: EndpointContext?): String {
        val endpoint = context?.endpoint ?: return "独立文本模式"
        val request = endpoint.request
        val bodyState = if (request.body == null) "无 Body" else "有 Body"
        val responseState = responseState(context)
        return "${request.method} ${request.target} · ${request.headers.size} 个请求头 · $bodyState · $responseState"
    }

    private fun responseState(context: EndpointContext): String {
        val metadata = context.responseMetadata
        return when {
            metadata != null -> "HTTP ${metadata.statusCode} · ${metadata.durationMillis} ms"
            context.response != null -> "已导入响应"
            else -> "等待响应"
        }
    }

    private fun StringBuilder.appendResponseHeaders(headers: Map<String, List<String>>) {
        if (headers.isEmpty()) {
            appendLine("  （无）")
            return
        }

        headers.forEach { (name, values) ->
            val value = if (name.lowercase() in sensitiveHeaderNames) {
                "（已隐藏）"
            } else {
                values.joinToString(", ")
            }
            appendLine("  $name: $value")
        }
    }

    private fun payloadState(payload: EndpointPayloadSnapshot?): String {
        return if (payload == null) {
            "未提供"
        } else {
            "已提供（${payload.text.length} 字符）"
        }
    }

    private fun payloadLabel(kind: PayloadKind): String {
        return when (kind) {
            PayloadKind.REQUEST -> "请求"
            PayloadKind.RESPONSE -> "响应"
            PayloadKind.STANDALONE -> "独立文本"
        }
    }

    private fun displayHeaderValue(name: String, value: String): String {
        return if (name.lowercase() in sensitiveHeaderNames) "（已隐藏）" else value
    }
}
