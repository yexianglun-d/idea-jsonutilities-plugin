package thoven.achievement.net.jsonutil.toolwindow

import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import thoven.achievement.net.jsonutil.service.FormatConverter
import thoven.achievement.net.jsonutil.service.JsonCleaner
import thoven.achievement.net.jsonutil.service.JsonFormatter
import thoven.achievement.net.jsonutil.service.JsonPathQuery
import thoven.achievement.net.jsonutil.service.JsonToJavaConverter
import thoven.achievement.net.jsonutil.service.JwtService
import thoven.achievement.net.jsonutil.service.SqlConverter
import thoven.achievement.net.jsonutil.settings.JsonUtilsSettings
import thoven.achievement.net.jsonutil.ui.JsonTreeViewer
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.JSplitPane
import javax.swing.SpinnerNumberModel

/**
 * JSON 工具窗口主面板
 */
class JsonToolWindowPanel(private val project: Project) : JPanel(BorderLayout()) {

    private val inputArea = JBTextArea()
    private val outputArea = JBTextArea()
    private val treeViewer = JsonTreeViewer()

    private val classNameField = JBTextField("JsonEntity")
    private val tableNameField = JBTextField("my_table")
    private val jsonPathField = JBTextField("$")
    private val jwtSecretField = JBTextField()
    private val jwtExpirationSpinner = JSpinner(SpinnerNumberModel(60, 1, 7 * 24 * 60, 1))
    private val statusLabel = JBLabel("准备就绪：粘贴内容后选择上方操作")
    private lateinit var resultTabs: JBTabbedPane

    init {
        configureFields()
        setupUI()
    }

    private fun configureFields() {
        classNameField.toolTipText = "JSON 转 Java 时使用的类名"
        tableNameField.toolTipText = "JSON 转 SQL 时使用的表名"
        jsonPathField.toolTipText = "例如 $.store.book[0].title"
        jwtSecretField.toolTipText = "JWT 生成 / 验证时使用的密钥"
        inputArea.toolTipText = "支持 JSON / YAML / Properties / SQL / JWT"
        outputArea.toolTipText = "操作结果会显示在这里"
    }

    private fun setupUI() {
        border = JBUI.Borders.empty(10)

        val headerPanel = JPanel(BorderLayout(0, 10))
        headerPanel.add(createParameterPanel(), BorderLayout.NORTH)
        headerPanel.add(createOperationPanel(), BorderLayout.CENTER)
        add(headerPanel, BorderLayout.NORTH)
        add(createWorkspacePanel(), BorderLayout.CENTER)
    }

    private fun createParameterPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, 8))
        panel.border = BorderFactory.createTitledBorder("操作参数")

        val fieldsPanel = JPanel(GridLayout(0, 2, 8, 8))
        fieldsPanel.border = JBUI.Borders.empty(6)
        fieldsPanel.add(createFieldCard("Java 类名", classNameField))
        fieldsPanel.add(createFieldCard("表名", tableNameField))
        fieldsPanel.add(createFieldCard("JSONPath", jsonPathField))
        fieldsPanel.add(createFieldCard("JWT Secret", jwtSecretField))
        fieldsPanel.add(createFieldCard("过期分钟", jwtExpirationSpinner))
        fieldsPanel.add(
            createHintCard(
                "格式化缩进",
                "读取自 Settings > JSON Utilities（当前 ${JsonUtilsSettings.currentIndentSize()} 空格）"
            )
        )
        fieldsPanel.add(
            createHintCard(
                "输入支持",
                "同一面板内支持 JSON、YAML、Properties、SQL、JWT，并自动刷新结构视图"
            )
        )

        panel.add(fieldsPanel, BorderLayout.CENTER)
        return panel
    }

    private fun createFieldCard(label: String, component: JComponent): JComponent {
        val panel = JPanel(BorderLayout(0, 4))
        panel.add(JBLabel(label), BorderLayout.NORTH)
        panel.add(component, BorderLayout.CENTER)
        return panel
    }

    private fun createHintCard(title: String, text: String): JComponent {
        val panel = JPanel(BorderLayout())
        panel.border = BorderFactory.createCompoundBorder(
            BorderFactory.createEtchedBorder(),
            JBUI.Borders.empty(8)
        )

        val titleLabel = JBLabel(title)
        titleLabel.font = titleLabel.font.deriveFont(titleLabel.font.size2D - 1f)
        val textLabel = JBLabel("<html><body style='width:220px'>$text</body></html>")
        textLabel.font = textLabel.font.deriveFont(textLabel.font.size2D - 1f)

        panel.add(titleLabel, BorderLayout.NORTH)
        panel.add(textLabel, BorderLayout.CENTER)
        return panel
    }

    private fun createOperationPanel(): JComponent {
        val tabs = JBTabbedPane()
        tabs.border = JBUI.Borders.empty()
        tabs.preferredSize = Dimension(0, 230)

        tabs.addTab(
            "基础",
            createActionGrid(
                "格式化" to { formatJson() },
                "压缩" to { compactJson() },
                "清理修复" to { cleanJson() },
                "解转义" to { unescapeJson() },
                "转义" to { escapeJson() },
                "验证 JSON" to { validateJson() },
                "清空" to { clearAll() }
            )
        )
        tabs.addTab(
            "转换",
            createActionGrid(
                "JSON → YAML" to { jsonToYaml() },
                "YAML → JSON" to { yamlToJson() },
                "JSON → Properties" to { jsonToProperties() },
                "Properties → JSON" to { propertiesToJson() }
            )
        )
        tabs.addTab(
            "生成 / 查询",
            createActionGrid(
                "JSON → Java" to { jsonToJava() },
                "JSONPath 查询" to { queryJsonPath() }
            )
        )
        tabs.addTab(
            "JWT / SQL",
            createActionGrid(
                "JWT 解码" to { jwtDecode() },
                "生成 JWT" to { jwtGenerate() },
                "验证 JWT" to { jwtVerify() },
                "JSON → SQL INSERT" to { jsonToSqlInsert() },
                "JSON → CREATE TABLE" to { jsonToCreateTable() },
                "SQL → JSON" to { sqlToJson() }
            )
        )

        return tabs
    }

    private fun createActionGrid(vararg actions: Pair<String, () -> Unit>): JComponent {
        val container = JPanel(BorderLayout())
        container.border = JBUI.Borders.empty(8, 4)

        val grid = JPanel(GridLayout(0, 2, 8, 8))
        actions.forEach { (label, action) ->
            grid.add(
                JButton(label).apply {
                    isFocusPainted = false
                    addActionListener { action() }
                }
            )
        }
        if (actions.size % 2 != 0) {
            grid.add(JPanel())
        }

        container.add(grid, BorderLayout.NORTH)
        return container
    }

    private fun createWorkspacePanel(): JComponent {
        configureTextAreas()

        val panel = JPanel(BorderLayout(0, 8))
        val splitPane = JSplitPane(JSplitPane.VERTICAL_SPLIT)
        splitPane.topComponent = createInputPanel()
        splitPane.bottomComponent = createOutputPanel()
        splitPane.resizeWeight = 0.48
        splitPane.dividerLocation = 320
        splitPane.border = JBUI.Borders.empty()

        panel.add(splitPane, BorderLayout.CENTER)
        panel.add(createStatusBar(), BorderLayout.SOUTH)
        return panel
    }

    private fun configureTextAreas() {
        inputArea.lineWrap = false
        inputArea.wrapStyleWord = false
        outputArea.lineWrap = false
        outputArea.wrapStyleWord = false
        outputArea.isEditable = false
    }

    private fun createEditorPanel(title: String, area: JBTextArea): JComponent {
        val panel = JPanel(BorderLayout())
        panel.border = BorderFactory.createTitledBorder(title)
        panel.add(JBScrollPane(area), BorderLayout.CENTER)
        return panel
    }

    private fun createInputPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, 6))
        panel.border = BorderFactory.createTitledBorder("输入")

        val header = JPanel(BorderLayout())
        header.border = JBUI.Borders.empty(4, 6)
        header.add(JBLabel("支持 JSON / YAML / Properties / SQL / JWT"), BorderLayout.WEST)
        header.add(
            JButton("清空输入").apply {
                addActionListener {
                    inputArea.text = ""
                    showSuccess("已清空输入区")
                }
            },
            BorderLayout.EAST
        )

        panel.add(header, BorderLayout.NORTH)
        panel.add(JBScrollPane(inputArea), BorderLayout.CENTER)
        return panel
    }

    private fun createOutputPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, 6))
        panel.border = BorderFactory.createTitledBorder("结果")

        val header = JPanel(BorderLayout())
        header.border = JBUI.Borders.empty(4, 6)
        header.add(JBLabel("输出结果会自动尝试刷新树形结构"), BorderLayout.WEST)

        val actions = JPanel(GridLayout(1, 2, 8, 0))
        actions.add(
            JButton("输出覆盖输入").apply {
                addActionListener { promoteOutputToInput() }
            }
        )
        actions.add(
            JButton("清空输出").apply {
                addActionListener {
                    outputArea.text = ""
                    treeViewer.clear()
                    showSuccess("已清空输出区")
                }
            }
        )
        header.add(actions, BorderLayout.EAST)

        resultTabs = JBTabbedPane()
        resultTabs.addTab("输出", createEditorPanel("转换结果", outputArea))
        resultTabs.addTab("结构", createTreePanel())

        panel.add(header, BorderLayout.NORTH)
        panel.add(resultTabs, BorderLayout.CENTER)
        return panel
    }

    private fun createStatusBar(): JComponent {
        val panel = JPanel(BorderLayout())
        panel.border = BorderFactory.createCompoundBorder(
            BorderFactory.createEtchedBorder(),
            JBUI.Borders.empty(6, 8)
        )
        panel.add(statusLabel, BorderLayout.CENTER)
        return panel
    }

    private fun createTreePanel(): JPanel {
        val panel = JPanel(BorderLayout(0, 6))
        panel.border = BorderFactory.createTitledBorder("树形视图")

        val toolbar = JPanel(GridLayout(1, 2, 8, 0))
        toolbar.border = JBUI.Borders.empty(6)
        toolbar.add(JButton("展开全部").apply { addActionListener { treeViewer.expandAll() } })
        toolbar.add(JButton("折叠全部").apply { addActionListener { treeViewer.collapseAll() } })

        panel.add(toolbar, BorderLayout.NORTH)
        panel.add(treeViewer, BorderLayout.CENTER)
        return panel
    }

    private fun formatJson() {
        val cleaned = requireCleanJson("格式化 JSON") ?: return
        handleResult(
            result = JsonFormatter.format(cleaned, JsonUtilsSettings.currentIndentSize()),
            operationName = "格式化 JSON",
            successMessage = "已格式化 JSON"
        )
    }

    private fun compactJson() {
        val cleaned = requireCleanJson("压缩 JSON") ?: return
        handleResult(
            result = JsonFormatter.compact(cleaned),
            operationName = "压缩 JSON",
            successMessage = "已压缩 JSON"
        )
    }

    private fun cleanJson() {
        val input = requireInput() ?: return
        val result = JsonCleaner.clean(input)
        if (result.isSuccess) {
            val cleaned = result.getOrNull().orEmpty()
            outputArea.text = cleaned
            updateTreeIfJson(cleaned)
            resultTabs.selectedIndex = 0
            showSuccess("已清理并修复 JSON，可继续格式化或转换")
        } else {
            showError("清理失败", result.exceptionOrNull()?.message)
        }
    }

    private fun unescapeJson() {
        val input = requireInput() ?: return
        val result = JsonCleaner.unescapeJson(input)
        outputArea.text = result
        updateTreeIfJson(result)
        resultTabs.selectedIndex = 0
        showSuccess(if (result == input.trim()) "未检测到需要继续解转义的内容" else "已完成解转义")
    }

    private fun escapeJson() {
        val input = requireInput() ?: return
        outputArea.text = JsonCleaner.escapeJson(input)
        treeViewer.clear()
        resultTabs.selectedIndex = 0
        showSuccess("已生成转义后的字符串")
    }

    private fun validateJson() {
        val input = requireInput() ?: return
        val result = JsonFormatter.validate(input)
        if (result.isSuccess) {
            outputArea.text = "JSON 校验通过，可以继续进行格式化、转换或树形浏览。"
            updateTreeIfJson(input)
            resultTabs.selectedIndex = 0
            showSuccess("JSON 校验通过")
        } else {
            showError("JSON 校验失败", result.exceptionOrNull()?.message)
        }
    }

    private fun jsonToYaml() {
        val cleaned = requireCleanJson("JSON 转 YAML") ?: return
        handleResult(
            result = FormatConverter.jsonToYaml(cleaned),
            operationName = "JSON 转 YAML",
            successMessage = "已转换为 YAML"
        )
    }

    private fun yamlToJson() {
        val input = requireInput() ?: return
        handleResult(
            result = FormatConverter.yamlToJson(input, JsonUtilsSettings.currentIndentSize()),
            operationName = "YAML 转 JSON",
            successMessage = "已转换为 JSON"
        )
    }

    private fun jsonToProperties() {
        val cleaned = requireCleanJson("JSON 转 Properties") ?: return
        handleResult(
            result = FormatConverter.jsonToProperties(cleaned),
            operationName = "JSON 转 Properties",
            successMessage = "已转换为 Properties"
        )
    }

    private fun propertiesToJson() {
        val input = requireInput() ?: return
        handleResult(
            result = FormatConverter.propertiesToJson(input, JsonUtilsSettings.currentIndentSize()),
            operationName = "Properties 转 JSON",
            successMessage = "已转换为 JSON"
        )
    }

    private fun jsonToJava() {
        val cleaned = requireCleanJson("JSON 转 Java") ?: return
        val className = classNameField.text.trim().ifEmpty { "JsonEntity" }
        handleResult(
            result = JsonToJavaConverter.convert(cleaned, className, true),
            operationName = "JSON 转 Java",
            successMessage = "已生成 Java 实体类"
        )
    }

    private fun queryJsonPath() {
        val cleaned = requireCleanJson("JSONPath 查询") ?: return
        val path = requireJsonPath() ?: return
        handleResult(
            result = JsonPathQuery.query(cleaned, path, JsonUtilsSettings.currentIndentSize()),
            operationName = "JSONPath 查询",
            successMessage = "已执行 JSONPath 查询"
        )
    }

    private fun jwtDecode() {
        val input = requireInput() ?: return
        handleResult(
            result = JwtService.decode(input.trim()),
            operationName = "JWT 解码",
            successMessage = "已解码 JWT"
        )
    }

    private fun jwtGenerate() {
        val cleaned = requireCleanJson("生成 JWT") ?: return
        val secret = requireSecret("生成 JWT") ?: return
        val expiration = (jwtExpirationSpinner.value as? Int) ?: 60
        handleResult(
            result = JwtService.generateFromJson(cleaned, secret, expiration),
            operationName = "生成 JWT",
            successMessage = "已生成 JWT"
        )
    }

    private fun jwtVerify() {
        val input = requireInput() ?: return
        val secret = requireSecret("验证 JWT") ?: return
        handleResult(
            result = JwtService.verify(input.trim(), secret),
            operationName = "验证 JWT",
            successMessage = "JWT 验证通过"
        )
    }

    private fun jsonToSqlInsert() {
        val cleaned = requireCleanJson("JSON 转 SQL INSERT") ?: return
        val tableName = tableNameField.text.trim().ifEmpty { "my_table" }
        handleResult(
            result = SqlConverter.jsonToInsert(cleaned, tableName),
            operationName = "JSON 转 SQL INSERT",
            successMessage = "已生成 SQL INSERT"
        )
    }

    private fun jsonToCreateTable() {
        val cleaned = requireCleanJson("JSON 转 CREATE TABLE") ?: return
        val tableName = tableNameField.text.trim().ifEmpty { "my_table" }
        handleResult(
            result = SqlConverter.jsonToCreateTable(cleaned, tableName),
            operationName = "JSON 转 CREATE TABLE",
            successMessage = "已生成 CREATE TABLE"
        )
    }

    private fun sqlToJson() {
        val input = requireInput() ?: return
        handleResult(
            result = SqlConverter.insertToJson(input, JsonUtilsSettings.currentIndentSize()),
            operationName = "SQL 转 JSON",
            successMessage = "已转换为 JSON"
        )
    }

    private fun requireInput(): String? {
        val input = inputArea.text.trim()
        if (input.isEmpty()) {
            updateStatus("请输入内容后再执行操作", isError = true)
            inputArea.requestFocusInWindow()
            return null
        }
        return input
    }

    private fun requireCleanJson(operationName: String): String? {
        val input = requireInput() ?: return null
        val result = JsonCleaner.clean(input)
        if (result.isFailure) {
            showError("$operationName 失败", result.exceptionOrNull()?.message)
            return null
        }
        return result.getOrNull()
    }

    private fun requireJsonPath(): String? {
        val path = jsonPathField.text.trim()
        if (path.isEmpty()) {
            updateStatus("请输入 JSONPath 表达式", isError = true)
            jsonPathField.requestFocusInWindow()
            return null
        }

        val validation = JsonPathQuery.validatePath(path)
        if (validation.isFailure) {
            showError("JSONPath 无效", validation.exceptionOrNull()?.message)
            jsonPathField.requestFocusInWindow()
            return null
        }

        return path
    }

    private fun requireSecret(operationName: String): String? {
        val secret = jwtSecretField.text.trim()
        if (secret.isEmpty()) {
            updateStatus("$operationName 需要填写 JWT Secret", isError = true)
            jwtSecretField.requestFocusInWindow()
            return null
        }
        return secret
    }

    private fun handleResult(
        result: Result<String>,
        operationName: String,
        successMessage: String
    ) {
        if (result.isSuccess) {
            val text = result.getOrNull().orEmpty()
            outputArea.text = text
            updateTreeIfJson(text)
            resultTabs.selectedIndex = 0
            showSuccess(successMessage)
        } else {
            showError("$operationName 失败", result.exceptionOrNull()?.message)
        }
    }

    private fun updateTreeIfJson(text: String) {
        val validation = JsonFormatter.validate(text)
        if (validation.isSuccess) {
            treeViewer.displayJson(text)
        } else {
            treeViewer.clear()
        }
    }

    private fun showError(title: String, message: String?) {
        val detail = message?.takeIf { it.isNotBlank() } ?: "未知错误"
        val fullMessage = "$title：$detail"
        outputArea.text = fullMessage
        treeViewer.clear()
        resultTabs.selectedIndex = 0
        updateStatus(fullMessage, isError = true)
    }

    private fun showSuccess(message: String) {
        updateStatus(message, isError = false)
    }

    private fun updateStatus(message: String, isError: Boolean) {
        statusLabel.text = message
        statusLabel.foreground = if (isError) {
            JBColor(0xC7222D, 0xFF6B68)
        } else {
            JBColor(0x1E6F3D, 0x6A8759)
        }
    }

    private fun promoteOutputToInput() {
        val output = outputArea.text.trim()
        if (output.isEmpty()) {
            updateStatus("当前没有可回填的输出内容", isError = true)
            return
        }

        inputArea.text = outputArea.text
        showSuccess("已将输出内容回填到输入区")
    }

    private fun clearAll() {
        inputArea.text = ""
        outputArea.text = ""
        treeViewer.clear()
        resultTabs.selectedIndex = 0
        showSuccess("已清空输入、输出和树形视图")
    }
}
