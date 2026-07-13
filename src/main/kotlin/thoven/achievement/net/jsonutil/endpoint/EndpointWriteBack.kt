package thoven.achievement.net.jsonutil.endpoint

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project

/**
 * 负责校验并安全替换端点数据源。
 */
object EndpointWriteBack {

    fun canWrite(target: EndpointWriteTarget): Boolean {
        val document = target.document
        val range = target.range
        if (range.startOffset < 0 || range.endOffset > document.textLength) {
            return false
        }

        return runCatching { document.getText(range) == target.expectedText }.getOrDefault(false)
    }

    fun replace(
        project: Project,
        target: EndpointWriteTarget,
        replacement: String
    ): Result<Unit> {
        if (!canWrite(target)) {
            return Result.failure(
                IllegalStateException("${target.label} 已发生变化，请重新导入后再写回")
            )
        }

        return runCatching {
            WriteCommandAction.runWriteCommandAction(project) {
                if (!canWrite(target)) {
                    throw IllegalStateException("${target.label} 已发生变化，请重新导入后再写回")
                }
                target.document.replaceString(
                    target.range.startOffset,
                    target.range.endOffset,
                    replacement
                )
            }
        }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { Result.failure(it) }
        )
    }
}
