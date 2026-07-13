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
import thoven.achievement.net.jsonutil.endpoint.HttpFileParser
import thoven.achievement.net.jsonutil.endpoint.PayloadKind

/**
 * 从 HTTP Client 请求或普通编辑器选区打开 API Workbench。
 */
class OpenEndpointWorkbenchAction : AnAction() {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val virtualFile = e.getData(CommonDataKeys.VIRTUAL_FILE)
        val service = EndpointContextService.getInstance(project)
        val selectionModel = editor.selectionModel

        val context = if (isHttpFile(virtualFile?.extension)) {
            val parsed = HttpFileParser.parse(
                text = editor.document.text,
                caretOffset = editor.caretModel.offset,
                sourceFilePath = virtualFile?.path
            )

            parsed.getOrNull()?.let { endpoint ->
                EndpointContext(
                    endpoint = endpoint,
                    response = null,
                    activePayload = PayloadKind.REQUEST
                )
            } ?: run {
                createStandaloneContext(editor, selectionModel.selectedText)
                    ?: return showError(
                        project,
                        "当前 HTTP 请求无法解析: ${parsed.exceptionOrNull()?.message}"
                    )
            }
        } else {
            createStandaloneContext(editor, selectionModel.selectedText)
                ?: return showError(project, "请打开 `.http` 请求或选中要处理的文本")
        }

        service.setContext(context.withRequestWriteTarget(editor))
        showToolWindow(project)
    }

    override fun update(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        val virtualFile = e.getData(CommonDataKeys.VIRTUAL_FILE)
        val hasSelection = editor?.selectionModel?.hasSelection() == true
        val visible = isHttpFile(virtualFile?.extension) || hasSelection
        e.presentation.isEnabledAndVisible = visible
    }

    private fun createStandaloneContext(
        editor: com.intellij.openapi.editor.Editor,
        selectedText: String?
    ): EndpointContext? {
        val text = selectedText?.takeIf { it.isNotBlank() } ?: return null
        val selectionModel = editor.selectionModel
        val payload = EndpointPayloadSnapshot(
            kind = PayloadKind.STANDALONE,
            text = text,
            range = thoven.achievement.net.jsonutil.endpoint.SourceRange(
                selectionModel.selectionStart,
                selectionModel.selectionEnd
            )
        )
        val target = EndpointWriteTarget(
            document = editor.document,
            range = TextRange(selectionModel.selectionStart, selectionModel.selectionEnd),
            expectedText = text,
            label = "当前选区"
        )

        return EndpointContext(
            endpoint = null,
            response = payload,
            activePayload = PayloadKind.STANDALONE,
            writeTargets = mapOf(PayloadKind.STANDALONE to target)
        )
    }

    private fun EndpointContext.withRequestWriteTarget(
        editor: com.intellij.openapi.editor.Editor
    ): EndpointContext {
        val body = endpoint?.request?.body ?: return this
        val bodyRange = body.range ?: return this
        val target = EndpointWriteTarget(
            document = editor.document,
            range = TextRange(bodyRange.start, bodyRange.end),
            expectedText = body.text,
            label = "HTTP 请求体"
        )
        return copy(writeTargets = writeTargets + (PayloadKind.REQUEST to target))
    }

    private fun showToolWindow(project: Project) {
        ToolWindowManager.getInstance(project)
            .getToolWindow(TOOL_WINDOW_ID)
            ?.show()
    }

    private fun showError(project: Project, message: String) {
        com.intellij.openapi.ui.Messages.showErrorDialog(project, message, "API Workbench")
    }

    private fun isHttpFile(extension: String?): Boolean {
        return extension?.lowercase() == "http" || extension?.lowercase() == "rest"
    }

    private companion object {
        const val TOOL_WINDOW_ID = "JSON Utilities"
    }
}
