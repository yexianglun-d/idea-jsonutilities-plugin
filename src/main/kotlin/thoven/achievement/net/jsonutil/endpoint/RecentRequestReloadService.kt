package thoven.achievement.net.jsonutil.endpoint

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import thoven.achievement.net.jsonutil.controller.ControllerCollectionRef
import thoven.achievement.net.jsonutil.controller.ControllerWorkspaceService
import thoven.achievement.net.jsonutil.controller.SpringControllerScanner
import java.nio.file.Path

/**
 * 历史记录只保存源码身份；重放时从当前文件或最新 Controller PSI 重建请求。
 */
object RecentRequestReloadService {

    fun load(
        project: Project,
        projectRoot: Path,
        entry: RecentRequestEntry
    ): Result<HttpEndpointSnapshot> {
        val sourceKind = runCatching { EndpointSourceKind.valueOf(entry.sourceKind) }
            .getOrDefault(EndpointSourceKind.HTTP_FILE)
        if (sourceKind == EndpointSourceKind.HTTP_FILE) {
            return RecentRequestLoader.load(projectRoot, entry)
        }
        if (DumbService.getInstance(project).isDumb) {
            return Result.failure(IllegalStateException("项目索引尚未完成，无法重新解析 Controller 历史"))
        }

        return ReadAction.compute<Result<HttpEndpointSnapshot>, RuntimeException> {
            runCatching {
                val moduleName = entry.moduleName?.takeIf(String::isNotBlank)
                    ?: throw IllegalArgumentException("Controller 历史缺少模块信息")
                val className = entry.controllerClassName?.takeIf(String::isNotBlank)
                    ?: throw IllegalArgumentException("Controller 历史缺少类名")
                val methodKey = entry.controllerMethodKey?.takeIf(String::isNotBlank)
                    ?: throw IllegalArgumentException("Controller 历史缺少方法标识")
                val mappingKey = entry.controllerMappingKey?.takeIf(String::isNotBlank)
                    ?: throw IllegalArgumentException("Controller 历史缺少映射标识")
                val reference = ControllerCollectionRef(
                    moduleName = moduleName,
                    classQualifiedName = className,
                    sourceFilePath = entry.sourceFilePath
                )
                val controller = SpringControllerScanner.resolve(project, reference).getOrThrow()
                val endpoint = controller.endpoints.firstOrNull {
                    it.methodKey == methodKey && it.mappingKey == mappingKey
                } ?: throw IllegalArgumentException("Controller 方法或映射已变化，请重新选择接口")
                val workspace = ControllerWorkspaceService.getInstance(project)
                var draft = endpoint.toDraft(workspace.baseUrl(), workspace.defaultHeaders())
                if (endpoint.httpMethod == "ANY") {
                    val selectedMethod = entry.requestMethod?.takeIf {
                        it.isNotBlank() && !it.equals("ANY", ignoreCase = true)
                    } ?: throw IllegalArgumentException("历史 ANY 映射缺少已选择的 HTTP Method")
                    draft = draft.copy(method = selectedMethod)
                }
                draft.toEndpoint().getOrThrow()
            }
        }
    }
}
