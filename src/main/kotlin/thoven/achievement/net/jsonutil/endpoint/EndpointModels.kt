package thoven.achievement.net.jsonutil.endpoint

/**
 * 当前工作台正在处理的数据来源。
 */
enum class PayloadKind {
    REQUEST,
    RESPONSE,
    STANDALONE
}

/**
 * 文档中的半开区间，便于直接传给 Document.replaceString。
 */
data class SourceRange(
    val start: Int,
    val end: Int
) {
    init {
        require(start >= 0) { "范围起点不能小于 0" }
        require(end >= start) { "范围终点不能小于起点" }
    }
}

data class EndpointPayloadSnapshot(
    val kind: PayloadKind,
    val text: String,
    val range: SourceRange?
)

data class HttpRequestSnapshot(
    val method: String,
    val target: String,
    val headers: LinkedHashMap<String, String>,
    val body: EndpointPayloadSnapshot?,
    val requestRange: SourceRange
)

data class HttpEndpointSnapshot(
    val request: HttpRequestSnapshot,
    val sourceFilePath: String? = null
)

data class EndpointResponseMetadata(
    val statusCode: Int,
    val headers: Map<String, List<String>>,
    val durationMillis: Long,
    val receivedAtEpochMillis: Long
)
