package thoven.achievement.net.jsonutil.action

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.ui.Messages
import thoven.achievement.net.jsonutil.service.JsonCleaner
import thoven.achievement.net.jsonutil.service.SqlConverter

/**
 * JSON 转 CREATE TABLE 操作
 */
class JsonToSqlCreateTableAction : AnAction() {
    
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val project = e.project ?: return
        val document = editor.document
        
        val selectionModel = editor.selectionModel
        val selectedText = selectionModel.selectedText
        
        if (selectedText.isNullOrBlank()) {
            Messages.showWarningDialog(
                project,
                "请选中 JSON 文本",
                "JSON 转 CREATE TABLE"
            )
            return
        }
        
        // 询问表名
        val tableName = Messages.showInputDialog(
            project,
            "请输入表名:",
            "JSON 转 CREATE TABLE",
            null,
            "my_table",
            null
        ) ?: return
        
        // 清理 JSON
        val cleanResult = JsonCleaner.clean(selectedText)
        if (cleanResult.isFailure) {
            Messages.showErrorDialog(
                project,
                "JSON 格式错误: ${cleanResult.exceptionOrNull()?.message}",
                "转换错误"
            )
            return
        }
        
        val cleanedJson = cleanResult.getOrNull() ?: return
        val result = SqlConverter.jsonToCreateTable(cleanedJson, tableName)
        
        if (result.isSuccess) {
            val sql = result.getOrNull() ?: return
            
            WriteCommandAction.runWriteCommandAction(project) {
                document.replaceString(
                    selectionModel.selectionStart,
                    selectionModel.selectionEnd,
                    sql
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

