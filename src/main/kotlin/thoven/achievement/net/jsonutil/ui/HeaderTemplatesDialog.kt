package thoven.achievement.net.jsonutil.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.JBUI
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import java.awt.BorderLayout
import java.awt.Dimension
import javax.swing.JComponent
import javax.swing.JPanel

class HeaderTemplatesDialog(
    project: Project,
    headers: List<RequestHeaderDraft>
) : DialogWrapper(project) {

    private val editor = JBTextArea(
        headers.filter { it.enabled }.joinToString("\n") { "${it.name}: ${it.value}" }
    )

    init {
        title = "Controller 公共 Header"
        init()
    }

    override fun createCenterPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, 8))
        panel.preferredSize = Dimension(JBUI.scale(560), JBUI.scale(300))
        panel.add(
            JBLabel("<html>每行一个 <b>Name: Value</b>。敏感值请使用 {{variable}}，并放在 private 环境文件中。</html>"),
            BorderLayout.NORTH
        )
        panel.add(JBScrollPane(editor), BorderLayout.CENTER)
        return panel
    }

    fun parsedHeaders(): Result<List<RequestHeaderDraft>> {
        return runCatching {
            editor.text.lineSequence()
                .map(String::trim)
                .filter(String::isNotEmpty)
                .mapIndexed { index, line ->
                    val separator = line.indexOf(':')
                    require(separator > 0) { "第 ${index + 1} 行缺少 Header 名称或冒号" }
                    RequestHeaderDraft(
                        name = line.substring(0, separator).trim(),
                        value = line.substring(separator + 1).trim()
                    )
                }
                .toList()
        }
    }
}
