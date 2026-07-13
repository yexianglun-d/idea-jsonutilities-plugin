package thoven.achievement.net.jsonutil.ui

import com.intellij.diff.DiffManager
import com.intellij.diff.contents.DiffContentFactory
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.project.Project

/**
 * 使用 IDEA 原生 Diff 视图预览输入和生成结果，不负责写文件。
 */
object JsonResultDiffDialog {

    fun show(
        project: Project,
        title: String,
        original: String,
        generated: String
    ) {
        val factory = DiffContentFactory.getInstance()
        val request = SimpleDiffRequest(
            title,
            factory.create(project, original),
            factory.create(project, generated),
            "原始内容",
            "生成结果"
        )
        DiffManager.getInstance().showDiff(project, request)
    }
}
