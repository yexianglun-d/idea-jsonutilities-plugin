package thoven.achievement.net.jsonutil.action

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.ui.Messages
import thoven.achievement.net.jsonutil.service.JwtService

/**
 * JWT 验证操作
 */
class JwtVerifyAction : AnAction() {

    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val project = e.project ?: return
        val document = editor.document

        val selectionModel = editor.selectionModel
        val selectedText = selectionModel.selectedText

        if (selectedText.isNullOrBlank()) {
            Messages.showWarningDialog(
                project,
                "请选中 JWT Token",
                "JWT 验证"
            )
            return
        }

        val secret = Messages.showInputDialog(
            project,
            "请输入 JWT 密钥 (Secret):",
            "JWT 验证",
            null,
            "your-256-bit-secret",
            null
        )?.trim() ?: return

        if (secret.isEmpty()) {
            Messages.showWarningDialog(
                project,
                "JWT 密钥不能为空",
                "JWT 验证"
            )
            return
        }

        val result = JwtService.verify(selectedText, secret)

        if (result.isSuccess) {
            val verified = result.getOrNull() ?: return

            WriteCommandAction.runWriteCommandAction(project) {
                document.replaceString(
                    selectionModel.selectionStart,
                    selectionModel.selectionEnd,
                    verified
                )
            }
        } else {
            Messages.showErrorDialog(
                project,
                "验证失败: ${result.exceptionOrNull()?.message}",
                "JWT 验证错误"
            )
        }
    }

    override fun update(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        val hasSelection = editor?.selectionModel?.hasSelection() == true
        e.presentation.isEnabledAndVisible = hasSelection
    }
}
