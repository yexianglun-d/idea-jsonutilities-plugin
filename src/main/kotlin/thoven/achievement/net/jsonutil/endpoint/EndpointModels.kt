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

enum class EndpointSourceKind {
    HTTP_FILE,
    SPRING_CONTROLLER
}

/**
 * 端点的稳定来源身份。UI 和历史只持久化定位信息，不保存请求内容。
 */
data class EndpointSourceSnapshot(
    val kind: EndpointSourceKind,
    val sourceFilePath: String,
    val requestStartOffset: Int = 0,
    val moduleName: String? = null,
    val controllerClassName: String? = null,
    val controllerMethodKey: String? = null,
    val controllerMappingKey: String? = null
) {
    init {
        require(sourceFilePath.isNotBlank()) { "端点来源文件不能为空" }
        require(requestStartOffset >= 0) { "端点来源偏移不能小于 0" }
        if (kind == EndpointSourceKind.SPRING_CONTROLLER) {
            require(!moduleName.isNullOrBlank()) { "Controller 来源缺少模块" }
            require(!controllerClassName.isNullOrBlank()) { "Controller 来源缺少类名" }
            require(!controllerMethodKey.isNullOrBlank()) { "Controller 来源缺少方法标识" }
            require(!controllerMappingKey.isNullOrBlank()) { "Controller 来源缺少映射标识" }
        }
    }

    companion object {
        fun httpFile(sourceFilePath: String, requestStartOffset: Int): EndpointSourceSnapshot {
            return EndpointSourceSnapshot(
                kind = EndpointSourceKind.HTTP_FILE,
                sourceFilePath = sourceFilePath,
                requestStartOffset = requestStartOffset
            )
        }
    }
}

data class HttpEndpointSnapshot(
    val request: HttpRequestSnapshot,
    val sourceFilePath: String? = null,
    val source: EndpointSourceSnapshot? = sourceFilePath?.let {
        EndpointSourceSnapshot.httpFile(it, request.requestRange.start)
    }
)

data class EndpointResponseMetadata(
    val statusCode: Int,
    val headers: Map<String, List<String>>,
    val durationMillis: Long,
    val receivedAtEpochMillis: Long
)
