package thoven.achievement.net.jsonutil.action

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.ui.Messages
import thoven.achievement.net.jsonutil.service.SqlConverter
import thoven.achievement.net.jsonutil.settings.JsonUtilsSettings

/**
 * SQL INSERT 转 JSON 操作
 */
class SqlToJsonAction : AnAction() {
    
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val project = e.project ?: return
        val document = editor.document
        
        val selectionModel = editor.selectionModel
        val selectedText = selectionModel.selectedText
        
        if (selectedText.isNullOrBlank()) {
            Messages.showWarningDialog(
                project,
                "请选中 SQL INSERT 语句",
                "SQL 转 JSON"
            )
            return
        }
        
        val result = SqlConverter.insertToJson(selectedText, JsonUtilsSettings.currentIndentSize())
        
        if (result.isSuccess) {
            val json = result.getOrNull() ?: return
            
            WriteCommandAction.runWriteCommandAction(project) {
                document.replaceString(
                    selectionModel.selectionStart,
                    selectionModel.selectionEnd,
                    json
                )
            }
        } else {
            Messages.showErrorDialog(
                project,
                "转换失败: ${result.exceptionOrNull()?.message}",
                "转换错误"
            )
        }
    }
    
    override fun update(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        val hasSelection = editor?.selectionModel?.hasSelection() == true
        e.presentation.isEnabledAndVisible = hasSelection
    }
}
