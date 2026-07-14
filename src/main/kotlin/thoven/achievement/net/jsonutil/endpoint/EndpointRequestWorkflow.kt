package thoven.achievement.net.jsonutil.endpoint

import com.google.gson.JsonObject
import java.nio.file.Files
import java.nio.file.Path

data class PreparedEndpointRequest(
    val request: HttpRequestSnapshot,
    val catalog: HttpEnvironmentCatalog
)

/**
 * 编排发送前的环境解析和响应后的最小历史记录，避免 UI 接触敏感变量值。
 */
object EndpointRequestWorkflow {

    fun prepare(
        projectRoot: Path,
        endpoint: HttpEndpointSnapshot,
        environmentName: String?,
        visibleBodyText: String?
    ): Result<PreparedEndpointRequest> {
        return runCatching {
            val sourceFile = (endpoint.source?.sourceFilePath ?: endpoint.sourceFilePath)
                ?.let(Path::of)
                ?: throw IllegalArgumentException("当前请求缺少源文件，无法读取环境配置")
            val catalog = HttpEnvironmentService.load(projectRoot, sourceFile).getOrThrow()
            val variables = environmentName
                ?.let { catalog.variables(it).getOrThrow() }
                ?: JsonObject()
            val visibleRequest = endpoint.request.copy(
                body = endpoint.request.body?.let { body ->
                    visibleBodyText?.let { body.copy(text = it) } ?: body
                }
            )
            val resolved = HttpVariableResolver.resolve(visibleRequest, variables).getOrThrow()
            PreparedEndpointRequest(resolved, catalog)
        }
    }

    fun historyEntry(
        projectRoot: Path,
        endpoint: HttpEndpointSnapshot,
        environmentName: String?,
        metadata: EndpointResponseMetadata
    ): Result<RecentRequestEntry> {
        return runCatching {
            val source = endpoint.source ?: endpoint.sourceFilePath?.let {
                EndpointSourceSnapshot.httpFile(it, endpoint.request.requestRange.start)
            } ?: throw IllegalArgumentException("当前请求缺少源文件，无法记录历史")
            val sourcePath = Path.of(source.sourceFilePath).toAbsolutePath().normalize()
            require(Files.isRegularFile(sourcePath)) {
                "当前请求文件不存在: ${sourcePath.fileName}"
            }
            val realSourcePath = sourcePath.toRealPath()
            val realProjectRoot = projectRoot.toRealPath()
            require(realSourcePath.startsWith(realProjectRoot)) {
                "当前请求文件位于项目目录之外"
            }

            RecentRequestEntry(
                sourceKind = source.kind.name,
                sourceFilePath = realSourcePath.toString(),
                requestStartOffset = source.requestStartOffset,
                moduleName = source.moduleName,
                controllerClassName = source.controllerClassName,
                controllerMethodKey = source.controllerMethodKey,
                controllerMappingKey = source.controllerMappingKey,
                requestMethod = endpoint.request.method,
                environmentName = environmentName,
                statusCode = metadata.statusCode,
                durationMillis = metadata.durationMillis,
                executedAtEpochMillis = metadata.receivedAtEpochMillis
            )
        }
    }
}
