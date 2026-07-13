package thoven.achievement.net.jsonutil.action

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.wm.ToolWindowManager
import thoven.achievement.net.jsonutil.endpoint.EndpointContext
import thoven.achievement.net.jsonutil.endpoint.EndpointContextService
import thoven.achievement.net.jsonutil.endpoint.EndpointPayloadSnapshot
import thoven.achievement.net.jsonutil.endpoint.EndpointWriteTarget
import thoven.achievement.net.jsonutil.endpoint.PayloadKind
import thoven.achievement.net.jsonutil.endpoint.SourceRange

/**
 * 将编辑器中选中的响应内容导入当前 API 端点。
 */
class ImportEndpointResponseAction : AnAction() {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val selectedText = editor.selectionModel.selectedText?.takeIf { it.isNotBlank() }
            ?: return
        val selectionModel = editor.selectionModel
        val target = EndpointWriteTarget(
            document = editor.document,
            range = TextRange(selectionModel.selectionStart, selectionModel.selectionEnd),
            expectedText = selectedText,
            label = "响应选区"
        )
        val response = EndpointPayloadSnapshot(
            kind = PayloadKind.RESPONSE,
            text = selectedText,
            range = SourceRange(selectionModel.selectionStart, selectionModel.selectionEnd)
        )
        val service = EndpointContextService.getInstance(project)

        if (service.current() == null) {
            service.setContext(
                EndpointContext(
                    endpoint = null,
                    response = response,
                    activePayload = PayloadKind.RESPONSE,
                    writeTargets = mapOf(PayloadKind.RESPONSE to target)
                )
            )
        } else {
            service.updateResponse(response, target)
        }

        ToolWindowManager.getInstance(project)
            .getToolWindow(TOOL_WINDOW_ID)
            ?.show()
    }

    override fun update(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        e.presentation.isEnabledAndVisible = editor?.selectionModel?.hasSelection() == true
    }

    private companion object {
        const val TOOL_WINDOW_ID = "JSON Utilities"
    }
}
