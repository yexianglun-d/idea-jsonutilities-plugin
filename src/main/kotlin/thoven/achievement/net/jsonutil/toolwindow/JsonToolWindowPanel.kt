package thoven.achievement.net.jsonutil.toolwindow

import com.intellij.openapi.Disposable
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.util.TextRange
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import thoven.achievement.net.jsonutil.endpoint.EndpointContext
import thoven.achievement.net.jsonutil.endpoint.EndpointContextListener
import thoven.achievement.net.jsonutil.endpoint.EndpointContextService
import thoven.achievement.net.jsonutil.endpoint.EndpointContextFormatter
import thoven.achievement.net.jsonutil.endpoint.EndpointPayloadSnapshot
import thoven.achievement.net.jsonutil.endpoint.EndpointRequestWorkflow
import thoven.achievement.net.jsonutil.endpoint.EndpointSourceKind
import thoven.achievement.net.jsonutil.endpoint.EndpointWriteBack
import thoven.achievement.net.jsonutil.endpoint.ExecutedHttpResponse
import thoven.achievement.net.jsonutil.endpoint.HttpEndpointSnapshot
import thoven.achievement.net.jsonutil.endpoint.HttpEnvironmentCatalog
import thoven.achievement.net.jsonutil.endpoint.HttpEnvironmentService
import thoven.achievement.net.jsonutil.endpoint.HttpRequestExecutor
import thoven.achievement.net.jsonutil.endpoint.PayloadKind
import thoven.achievement.net.jsonutil.endpoint.RecentRequestEntry
import thoven.achievement.net.jsonutil.endpoint.RecentRequestReloadService
import thoven.achievement.net.jsonutil.endpoint.RequestDraft
import thoven.achievement.net.jsonutil.endpoint.RequestHistoryService
import thoven.achievement.net.jsonutil.service.FormatConverter
import thoven.achievement.net.jsonutil.service.JsonCleaner
import thoven.achievement.net.jsonutil.service.JsonFormatter
import thoven.achievement.net.jsonutil.service.JsonPathQuery
import thoven.achievement.net.jsonutil.service.JsonSchemaService
import thoven.achievement.net.jsonutil.service.JsonToJavaConverter
import thoven.achievement.net.jsonutil.service.JwtService
import thoven.achievement.net.jsonutil.service.SqlConverter
import thoven.achievement.net.jsonutil.settings.JsonUtilsSettings
import thoven.achievement.net.jsonutil.ui.JsonResultDiffDialog
import thoven.achievement.net.jsonutil.ui.JsonTreeViewer
import thoven.achievement.net.jsonutil.ui.ControllerCollectionPanel
import thoven.achievement.net.jsonutil.ui.HttpRequestEditorPanel
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.datatransfer.StringSelection
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JComboBox
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.JSplitPane
import javax.swing.SpinnerNumberModel
import javax.swing.SwingUtilities

private enum class WorkbenchOperation {
    BASIC,
    JSON_PATH,
    JAVA,
    SCHEMA,
    SQL,
    FORMAT_CONVERSION,
    JWT
}

/**
 * JSON 工具窗口主面板
 */
class JsonToolWindowPanel(private val project: Project) : JPanel(BorderLayout()), Disposable,
    EndpointContextListener {

    private val inputArea = JBTextArea()
    private val outputArea = JBTextArea()
    private val treeViewer = JsonTreeViewer()
    private val requestEditor = HttpRequestEditorPanel(inputArea)

    private val classNameField = JBTextField("JsonEntity")
    private val tableNameField = JBTextField("my_table")
    private val jsonPathField = JBTextField("$")
    private val jwtSecretField = JBTextField()
    private val jwtExpirationSpinner = JSpinner(SpinnerNumberModel(60, 1, 7 * 24 * 60, 1))
    private val statusLabel = JBLabel("准备就绪：粘贴内容后选择上方操作")
    private val endpointSummaryLabel = JBLabel("独立文本模式")
    private val copyEndpointButton = JButton("复制端点详情").apply {
        isEnabled = false
        isVisible = false
    }
    private val sendRequestButton = JButton("发送请求").apply {
        isEnabled = false
        isVisible = false
    }
    private val responseDetailsButton = JButton("响应详情").apply {
        isEnabled = false
        isVisible = false
    }
    private val environmentLabel = JBLabel("环境").apply {
        isVisible = false
    }
    private val environmentCombo = JComboBox<String>().apply {
        isEnabled = false
        isVisible = false
    }
    private val recentRequestsButton = JButton("最近请求").apply {
        isEnabled = false
        isVisible = false
    }
    private val payloadTabs = JBTabbedPane()
    private val parameterCards = JPanel(CardLayout())
    private lateinit var controllerCollectionPanel: ControllerCollectionPanel
    private var currentOperation = WorkbenchOperation.BASIC
    private var currentContext: EndpointContext? = null
    private var resultSourceText = ""
    private var generatedSchemaText = ""
    private var renderingContext = false
    private var requestInFlight = false
    private var updatingEnvironmentCombo = false
    private var currentEnvironmentCatalog = HttpEnvironmentCatalog.empty()
    private var currentEnvironmentSourcePath: String? = null
    private var pendingEnvironmentName: String? = null
    private var hasPendingEnvironment = false
    private var preferEndpointDraftOnce = false
    private lateinit var resultTabs: JBTabbedPane

    init {
        configureFields()
        setupUI()
        EndpointContextService.getInstance(project).addListener(this, this)
    }

    override fun dispose() {
        // Context listener is removed by EndpointContextService through this Disposable.
    }

    override fun contextChanged(context: EndpointContext?) {
        if (SwingUtilities.isEventDispatchThread()) {
            renderContext(context)
        } else {
            SwingUtilities.invokeLater { renderContext(context) }
        }
    }

    private fun configureFields() {
        classNameField.toolTipText = "JSON 转 Java 时使用的类名"
        tableNameField.toolTipText = "JSON 转 SQL 时使用的表名"
        jsonPathField.toolTipText = "例如 $.store.book[0].title"
        jwtSecretField.toolTipText = "JWT 生成 / 验证时使用的密钥"
        inputArea.toolTipText = "支持 JSON / YAML / Properties / SQL / JWT"
        outputArea.toolTipText = "操作结果会显示在这里"
        environmentCombo.toolTipText = "读取 http-client.env.json 与 http-client.private.env.json"
        environmentCombo.preferredSize = Dimension(JBUI.scale(140), JBUI.scale(28))
        environmentCombo.addActionListener {
            if (!updatingEnvironmentCombo && environmentCombo.isVisible) {
                val environment = selectedEnvironmentName() ?: NO_ENVIRONMENT
                showSuccess("已选择 HTTP 环境：$environment")
            }
        }
    }

    private fun setupUI() {
        border = JBUI.Borders.empty(10)

        val controlsPanel = JPanel(BorderLayout(0, 10))
        val sourceAndParameters = JPanel(BorderLayout(0, 8))
        controllerCollectionPanel = ControllerCollectionPanel(
            project = project,
            parentDisposable = this,
            draftSupplier = requestEditor::currentDraft,
            onDraftSelected = { draft, endpoint -> loadControllerDraft(draft, endpoint.displayName) },
            onStatus = { message, isError -> updateStatus(message, isError) }
        )
        requestEditor.addChangeListener { controllerCollectionPanel.markCurrentDraftDirty() }
        sourceAndParameters.add(controllerCollectionPanel, BorderLayout.NORTH)
        sourceAndParameters.add(createParameterPanel(), BorderLayout.CENTER)
        controlsPanel.add(sourceAndParameters, BorderLayout.NORTH)
        controlsPanel.add(createOperationPanel(), BorderLayout.CENTER)

        val mainSplitPane = JSplitPane(JSplitPane.VERTICAL_SPLIT)
        mainSplitPane.topComponent = createControlsScrollPane(controlsPanel)
        mainSplitPane.bottomComponent = createWorkspacePanel()
        mainSplitPane.resizeWeight = 0.34
        mainSplitPane.setContinuousLayout(true)
        mainSplitPane.border = JBUI.Borders.empty()
        mainSplitPane.topComponent.minimumSize = Dimension(0, JBUI.scale(300))
        mainSplitPane.bottomComponent.minimumSize = Dimension(0, JBUI.scale(260))

        installInitialDividerLocation(
            splitPane = mainSplitPane,
            proportion = 0.34,
            minPixels = JBUI.scale(300),
            maxPixels = JBUI.scale(430)
        )

        add(mainSplitPane, BorderLayout.CENTER)
    }

    private fun createControlsScrollPane(content: JComponent): JComponent {
        return JBScrollPane(content).apply {
            border = JBUI.Borders.empty()
            horizontalScrollBarPolicy = JBScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        }
    }

    private fun createParameterPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, 8))
        panel.border = BorderFactory.createTitledBorder("操作参数")

        parameterCards.border = JBUI.Borders.empty(6)
        parameterCards.add(
            createParameterGrid(
                createHintCard("快速开始", "粘贴内容后选择上方操作"),
                createHintCard("输入支持", "JSON、YAML、Properties、SQL、JWT")
            ),
            WorkbenchOperation.BASIC.name
        )
        parameterCards.add(
            createParameterGrid(
                createFieldCard("JSONPath", jsonPathField),
                createHintCard("使用提示", "例如 $.data.items[0].id")
            ),
            WorkbenchOperation.JSON_PATH.name
        )
        parameterCards.add(
            createParameterGrid(
                createFieldCard("Java 类名", classNameField),
                createHintCard("生成范围", "根据当前请求或响应 JSON 生成 Java DTO")
            ),
            WorkbenchOperation.JAVA.name
        )
        parameterCards.add(
            createParameterGrid(
                createHintCard("生成 Schema", "根据当前 JSON 示例生成 Draft-07 Schema"),
                createHintCard("校验 Schema", "生成后替换输入 JSON，再重复校验")
            ),
            WorkbenchOperation.SCHEMA.name
        )
        parameterCards.add(
            createParameterGrid(
                createFieldCard("表名", tableNameField),
                createHintCard("输出范围", "生成 SQL INSERT 或 CREATE TABLE")
            ),
            WorkbenchOperation.SQL.name
        )
        parameterCards.add(
            createParameterGrid(
                createHintCard(
                    "格式化缩进",
                    "读取自 Settings > JSON Utilities（当前 ${JsonUtilsSettings.currentIndentSize()} 空格）"
                ),
                createHintCard("输入支持", "支持 JSON、YAML、Properties、SQL、JWT")
            ),
            WorkbenchOperation.FORMAT_CONVERSION.name
        )
        parameterCards.add(
            createParameterGrid(
                createFieldCard("JWT Secret", jwtSecretField),
                createFieldCard("过期分钟", jwtExpirationSpinner)
            ),
            WorkbenchOperation.JWT.name
        )

        showParameterCard(WorkbenchOperation.BASIC)
        panel.add(parameterCards, BorderLayout.CENTER)
        return panel
    }

    private fun createParameterGrid(vararg components: JComponent): JComponent {
        val panel = JPanel(GridLayout(0, 2, 8, 8))
        components.forEach { panel.add(it) }
        if (components.size % 2 != 0) {
            panel.add(JPanel())
        }
        return panel
    }

    private fun showParameterCard(operation: WorkbenchOperation) {
        currentOperation = operation
        (parameterCards.layout as CardLayout).show(parameterCards, operation.name)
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
        tabs.preferredSize = Dimension(0, JBUI.scale(164))

        tabs.addTab(
            "基础",
            createActionGrid(4,
                "格式化" to operation(WorkbenchOperation.BASIC) { formatJson() },
                "压缩" to operation(WorkbenchOperation.BASIC) { compactJson() },
                "清理修复" to operation(WorkbenchOperation.BASIC) { cleanJson() },
                "解转义" to operation(WorkbenchOperation.BASIC) { unescapeJson() },
                "转义" to operation(WorkbenchOperation.BASIC) { escapeJson() },
                "验证 JSON" to operation(WorkbenchOperation.BASIC) { validateJson() },
                "清空" to operation(WorkbenchOperation.BASIC) { clearAll() }
            )
        )
        tabs.addTab(
            "转换",
            createActionGrid(
                "JSON → YAML" to operation(WorkbenchOperation.FORMAT_CONVERSION) { jsonToYaml() },
                "YAML → JSON" to operation(WorkbenchOperation.FORMAT_CONVERSION) { yamlToJson() },
                "JSON → Properties" to operation(WorkbenchOperation.FORMAT_CONVERSION) { jsonToProperties() },
                "Properties → JSON" to operation(WorkbenchOperation.FORMAT_CONVERSION) { propertiesToJson() }
            )
        )
        tabs.addTab(
            "生成 / 契约",
            createActionGrid(
                "JSON → Java" to operation(WorkbenchOperation.JAVA) { jsonToJava() },
                "JSONPath 查询" to operation(WorkbenchOperation.JSON_PATH) { queryJsonPath() },
                "生成 Schema" to operation(WorkbenchOperation.SCHEMA) { generateSchema() },
                "校验 Schema" to operation(WorkbenchOperation.SCHEMA) { validateSchema() }
            )
        )
        tabs.addTab(
            "JWT",
            createActionGrid(
                "JWT 解码" to operation(WorkbenchOperation.JWT) { jwtDecode() },
                "生成 JWT" to operation(WorkbenchOperation.JWT) { jwtGenerate() },
                "验证 JWT" to operation(WorkbenchOperation.JWT) { jwtVerify() }
            )
        )
        tabs.addTab(
            "SQL",
            createActionGrid(
                "JSON → SQL INSERT" to operation(WorkbenchOperation.SQL) { jsonToSqlInsert() },
                "JSON → CREATE TABLE" to operation(WorkbenchOperation.SQL) { jsonToCreateTable() },
                "SQL → JSON" to operation(WorkbenchOperation.SQL) { sqlToJson() }
            )
        )
        tabs.addChangeListener {
            when (tabs.selectedIndex) {
                0 -> showParameterCard(WorkbenchOperation.BASIC)
                1 -> showParameterCard(WorkbenchOperation.FORMAT_CONVERSION)
                2 -> showParameterCard(WorkbenchOperation.JAVA)
                3 -> showParameterCard(WorkbenchOperation.JWT)
                4 -> showParameterCard(WorkbenchOperation.SQL)
            }
        }

        return tabs
    }

    private fun operation(
        operation: WorkbenchOperation,
        action: () -> Unit
    ): () -> Unit = {
        showParameterCard(operation)
        action()
    }

    private fun createActionGrid(vararg actions: Pair<String, () -> Unit>): JComponent {
        return createActionGrid(3, *actions)
    }

    private fun createActionGrid(
        columns: Int,
        vararg actions: Pair<String, () -> Unit>
    ): JComponent {
        val container = JPanel(BorderLayout())
        container.border = JBUI.Borders.empty(8, 4)

        val grid = JPanel(GridLayout(0, columns, 8, 8))
        actions.forEach { (label, action) ->
            grid.add(
                JButton(label).apply {
                    isFocusPainted = false
                    addActionListener { action() }
                }
            )
        }
        repeat((columns - actions.size % columns) % columns) {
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
        splitPane.resizeWeight = 0.6
        splitPane.setContinuousLayout(true)
        splitPane.border = JBUI.Borders.empty()
        splitPane.topComponent.minimumSize = Dimension(0, JBUI.scale(170))
        splitPane.bottomComponent.minimumSize = Dimension(0, JBUI.scale(170))

        installInitialDividerLocation(
            splitPane = splitPane,
            proportion = 0.6,
            minPixels = JBUI.scale(180),
            maxPixels = JBUI.scale(420)
        )

        panel.add(splitPane, BorderLayout.CENTER)
        panel.add(createStatusBar(), BorderLayout.SOUTH)
        return panel
    }

    private fun installInitialDividerLocation(
        splitPane: JSplitPane,
        proportion: Double,
        minPixels: Int,
        maxPixels: Int
    ) {
        SwingUtilities.invokeLater {
            val availableSize = when (splitPane.orientation) {
                JSplitPane.VERTICAL_SPLIT -> splitPane.height
                else -> splitPane.width
            }

            if (availableSize <= 0) {
                return@invokeLater
            }

            val target = (availableSize * proportion).toInt().coerceIn(minPixels, maxPixels)
            splitPane.dividerLocation = target
        }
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

        val header = JPanel(BorderLayout(0, 4))
        header.border = JBUI.Borders.empty(4, 6)
        val titleRow = JPanel(BorderLayout())
        titleRow.add(endpointSummaryLabel, BorderLayout.WEST)
        val actions = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 0))
        actions.add(environmentLabel)
        actions.add(environmentCombo)
        actions.add(
            sendRequestButton.apply {
                addActionListener { executeCurrentRequest() }
            }
        )
        actions.add(
            recentRequestsButton.apply {
                addActionListener { showRecentRequests() }
            }
        )
        actions.add(
            responseDetailsButton.apply {
                addActionListener { showResponseDetails() }
            }
        )
        actions.add(
            copyEndpointButton.apply {
                addActionListener { copyEndpointDetails() }
            }
        )
        actions.add(
            JButton("清空输入").apply {
                addActionListener {
                    inputArea.text = ""
                    showSuccess("已清空输入区")
                }
            }
        )
        titleRow.add(actions, BorderLayout.EAST)

        configurePayloadTabs()
        header.add(titleRow, BorderLayout.NORTH)
        header.add(payloadTabs, BorderLayout.CENTER)
        panel.add(header, BorderLayout.NORTH)
        panel.add(requestEditor, BorderLayout.CENTER)
        return panel
    }

    private fun configurePayloadTabs() {
        payloadTabs.removeAll()
        payloadTabs.addTab("请求", JPanel())
        payloadTabs.addTab("响应", JPanel())
        payloadTabs.preferredSize = Dimension(0, JBUI.scale(30))
        payloadTabs.isVisible = false
        payloadTabs.addChangeListener {
            if (renderingContext) {
                return@addChangeListener
            }
            val kind = when (payloadTabs.selectedIndex) {
                0 -> PayloadKind.REQUEST
                1 -> PayloadKind.RESPONSE
                else -> return@addChangeListener
            }
            EndpointContextService.getInstance(project).selectPayload(kind)
        }
    }

    private fun createOutputPanel(): JComponent {
        val panel = JPanel(BorderLayout(0, 6))
        panel.border = BorderFactory.createTitledBorder("结果")

        val header = JPanel(BorderLayout(0, 4))
        header.border = JBUI.Borders.empty(4, 6)
        header.add(JBLabel("JSON 输出可自动刷新结构"), BorderLayout.NORTH)

        val actions = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 0))
        actions.add(
            JButton("复制结果").apply {
                addActionListener { copyOutput() }
            }
        )
        actions.add(
            JButton("预览差异").apply {
                addActionListener { previewOutput() }
            }
        )
        actions.add(
            JButton("写回源内容").apply {
                addActionListener { writeOutputBack() }
            }
        )
        actions.add(
            JButton("输出覆盖输入").apply {
                addActionListener { promoteOutputToInput() }
            }
        )
        actions.add(
            JButton("清空输出").apply {
                addActionListener {
                    outputArea.text = ""
                    generatedSchemaText = ""
                    treeViewer.clear()
                    showSuccess("已清空输出区")
                }
            }
        )
        header.add(actions, BorderLayout.SOUTH)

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
            publishResult(cleaned)
            showSuccess("已清理并修复 JSON，可继续格式化或转换")
        } else {
            showError("清理失败", result.exceptionOrNull()?.message)
        }
    }

    private fun unescapeJson() {
        val input = requireInput() ?: return
        val result = JsonCleaner.unescapeJson(input)
        publishResult(result)
        showSuccess(if (result == input.trim()) "未检测到需要继续解转义的内容" else "已完成解转义")
    }

    private fun escapeJson() {
        val input = requireInput() ?: return
        publishResult(JsonCleaner.escapeJson(input), treeText = null)
        showSuccess("已生成转义后的字符串")
    }

    private fun validateJson() {
        val input = requireInput() ?: return
        val result = JsonFormatter.validate(input)
        if (result.isSuccess) {
            publishResult(
                text = "JSON 校验通过，可以继续进行格式化、转换或树形浏览。",
                treeText = input
            )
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

    private fun generateSchema() {
        val cleaned = requireCleanJson("生成 JSON Schema") ?: return
        generatedSchemaText = ""
        val result = JsonSchemaService.generate(cleaned, JsonUtilsSettings.currentIndentSize())
        if (result.isSuccess) {
            generatedSchemaText = result.getOrNull().orEmpty()
        }
        handleResult(
            result = result,
            operationName = "生成 JSON Schema",
            successMessage = "已生成 JSON Schema",
            preserveGeneratedSchema = true
        )
    }

    private fun validateSchema() {
        val input = requireCleanJson("校验 JSON Schema") ?: return
        if (generatedSchemaText.isBlank()) {
            updateStatus("请先生成 JSON Schema，再替换输入内容后校验", isError = true)
            return
        }

        val result = JsonSchemaService.validate(input, generatedSchemaText)
        if (result.isSuccess) {
            showSuccess(result.getOrNull().orEmpty())
        } else {
            showError("JSON Schema 校验失败", result.exceptionOrNull()?.message)
        }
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
        successMessage: String,
        preserveGeneratedSchema: Boolean = false
    ) {
        if (result.isSuccess) {
            val text = result.getOrNull().orEmpty()
            publishResult(text, preserveGeneratedSchema = preserveGeneratedSchema)
            showSuccess(successMessage)
        } else {
            showError("$operationName 失败", result.exceptionOrNull()?.message)
        }
    }

    private fun publishResult(
        text: String,
        sourceText: String = inputArea.text,
        treeText: String? = text,
        preserveGeneratedSchema: Boolean = false
    ) {
        if (!preserveGeneratedSchema) {
            generatedSchemaText = ""
        }
        resultSourceText = sourceText
        outputArea.text = text
        if (treeText == null) {
            treeViewer.clear()
        } else {
            updateTreeIfJson(treeText)
        }
        resultTabs.selectedIndex = 0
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

    private fun copyOutput() {
        val output = outputArea.text
        if (output.isBlank()) {
            updateStatus("当前没有可复制的结果", isError = true)
            return
        }

        CopyPasteManager.getInstance().setContents(StringSelection(output))
        showSuccess("已复制结果")
    }

    private fun copyEndpointDetails() {
        val context = currentContext
        if (context == null) {
            updateStatus("当前没有可复制的端点上下文", isError = true)
            return
        }

        CopyPasteManager.getInstance().setContents(
            StringSelection(EndpointContextFormatter.format(context))
        )
        showSuccess("已复制端点详情")
    }

    private fun showResponseDetails() {
        val context = currentContext
        if (context == null || context.response == null) {
            updateStatus("当前没有可查看的响应", isError = true)
            return
        }

        Messages.showInfoMessage(
            project,
            EndpointContextFormatter.responseDetails(context),
            "HTTP 响应详情"
        )
    }

    private fun loadControllerDraft(draft: RequestDraft, displayName: String) {
        val previousEnvironment = selectedEnvironmentName()
        requestEditor.loadDraft(draft)
        val endpoint = draft.toEndpoint().getOrNull()
        currentContext = endpoint?.let {
            EndpointContext(
                endpoint = it,
                response = null,
                activePayload = PayloadKind.REQUEST
            )
        }
        endpointSummaryLabel.text = displayName
        endpointSummaryLabel.toolTipText = draft.source?.controllerClassName
        payloadTabs.isVisible = true
        payloadTabs.setEnabledAt(1, false)
        renderingContext = true
        try {
            payloadTabs.selectedIndex = 0
        } finally {
            renderingContext = false
        }
        refreshEnvironmentOptionsForSourcePath(
            draft.source?.sourceFilePath,
            previousEnvironment
        )
        copyEndpointButton.isVisible = endpoint != null
        copyEndpointButton.isEnabled = endpoint != null
        updateRequestActions()
        outputArea.text = ""
        generatedSchemaText = ""
        resultSourceText = draft.body.orEmpty()
        treeViewer.clear()
        resultTabs.selectedIndex = 0
    }

    private fun executeCurrentRequest() {
        val context = currentContext
        val draft = requestEditor.currentDraft()
        if (!requestEditor.isRequestMode() || draft == null) {
            updateStatus("请先从 .http/.rest 文件或项目接口加载一个请求", isError = true)
            return
        }
        val endpointResult = draft.toEndpoint()
        if (endpointResult.isFailure) {
            showError("请求参数不完整", endpointResult.exceptionOrNull()?.message)
            return
        }
        val endpoint = endpointResult.getOrThrow()
        if (requestInFlight) {
            return
        }

        val projectRoot = projectRootPath()
        if (projectRoot == null) {
            updateStatus("当前项目缺少根目录，无法读取 HTTP 环境", isError = true)
            return
        }
        val environmentName = selectedEnvironmentName()
        val preparation = EndpointRequestWorkflow.prepare(
            projectRoot = projectRoot,
            endpoint = endpoint,
            environmentName = environmentName,
            visibleBodyText = draft.body
        )
        if (preparation.isFailure) {
            showError("请求发送失败", preparation.exceptionOrNull()?.message)
            return
        }
        val prepared = preparation.getOrThrow()
        currentEnvironmentCatalog = prepared.catalog
        updateEnvironmentOptions(prepared.catalog, environmentName)

        EndpointContextService.getInstance(project).setContext(
            EndpointContext(
                endpoint = endpoint,
                response = null,
                activePayload = PayloadKind.REQUEST,
                writeTargets = context?.writeTargets.orEmpty()
            )
        )

        requestInFlight = true
        updateRequestActions()
        updateStatus("正在发送 ${endpoint.request.method} ${endpoint.request.target}", isError = false)

        object : Task.Backgroundable(project, "发送 HTTP 请求", false) {
            private var executionResult: Result<ExecutedHttpResponse>? = null

            override fun run(indicator: ProgressIndicator) {
                indicator.text = "${endpoint.request.method} ${endpoint.request.target}"
                executionResult = HttpRequestExecutor.execute(prepared.request)
            }

            override fun onSuccess() {
                finishRequestExecution()
                if (project.isDisposed) {
                    return
                }

                val activeEndpoint = currentContext?.endpoint
                if (activeEndpoint != endpoint) {
                    updateStatus("请求已完成，但当前端点已切换，响应未载入", isError = true)
                    return
                }

                val result = executionResult
                if (result == null || result.isFailure) {
                    showError("请求发送失败", result?.exceptionOrNull()?.message)
                    return
                }

                val executed = result.getOrThrow()
                EndpointRequestWorkflow.historyEntry(
                    projectRoot = projectRoot,
                    endpoint = endpoint,
                    environmentName = environmentName,
                    metadata = executed.metadata
                ).onSuccess { entry ->
                    RequestHistoryService.getInstance(project).record(entry)
                }
                EndpointContextService.getInstance(project).updateResponse(
                    response = EndpointPayloadSnapshot(
                        kind = PayloadKind.RESPONSE,
                        text = executed.body,
                        range = null
                    ),
                    target = null,
                    metadata = executed.metadata
                )
            }

            override fun onThrowable(error: Throwable) {
                finishRequestExecution()
                if (!project.isDisposed) {
                    showError("请求发送失败", error.message)
                }
            }
        }.queue()
    }

    private fun finishRequestExecution() {
        requestInFlight = false
        updateRequestActions()
    }

    private fun updateRequestActions() {
        val context = currentContext
        val hasEndpoint = context?.endpoint != null ||
            (requestEditor.isRequestMode() && controllerCollectionPanel.hasActiveEndpoint())
        val hasResponse = context?.response != null
        val hasEnvironmentSource = requestEditor.currentDraft()?.source?.sourceFilePath != null
        val hasHistory = RequestHistoryService.getInstance(project).recent().isNotEmpty()
        sendRequestButton.isVisible = hasEndpoint
        sendRequestButton.isEnabled = hasEndpoint && !requestInFlight
        sendRequestButton.text = if (requestInFlight) "发送中..." else "发送请求"
        responseDetailsButton.isVisible = hasResponse
        responseDetailsButton.isEnabled = hasResponse
        environmentLabel.isVisible = hasEnvironmentSource
        environmentCombo.isVisible = hasEnvironmentSource
        environmentCombo.isEnabled = hasEnvironmentSource && !requestInFlight
        recentRequestsButton.isVisible = hasHistory
        recentRequestsButton.isEnabled = hasHistory && !requestInFlight
    }

    private fun selectedEnvironmentName(): String? {
        val selected = environmentCombo.selectedItem as? String
        return selected?.takeUnless { it == NO_ENVIRONMENT }
    }

    private fun refreshEnvironmentOptions(
        endpoint: HttpEndpointSnapshot?,
        preferredEnvironment: String?
    ): String? {
        return refreshEnvironmentOptionsForSourcePath(endpoint?.sourceFilePath, preferredEnvironment)
    }

    private fun refreshEnvironmentOptionsForSourcePath(
        sourcePath: String?,
        preferredEnvironment: String?
    ): String? {
        val projectRoot = projectRootPath()
        if (sourcePath == null || projectRoot == null) {
            currentEnvironmentCatalog = HttpEnvironmentCatalog.empty()
            currentEnvironmentSourcePath = null
            updateEnvironmentOptions(currentEnvironmentCatalog, null)
            return null
        }

        val result = HttpEnvironmentService.load(projectRoot, Path.of(sourcePath))
        if (result.isFailure) {
            currentEnvironmentCatalog = HttpEnvironmentCatalog.empty()
            currentEnvironmentSourcePath = sourcePath
            updateEnvironmentOptions(currentEnvironmentCatalog, null)
            return result.exceptionOrNull()?.message ?: "环境文件读取失败"
        }

        currentEnvironmentCatalog = result.getOrThrow()
        currentEnvironmentSourcePath = sourcePath
        updateEnvironmentOptions(currentEnvironmentCatalog, preferredEnvironment)
        return if (
            preferredEnvironment != null && preferredEnvironment !in currentEnvironmentCatalog.names
        ) {
            "环境不存在: $preferredEnvironment"
        } else {
            null
        }
    }

    private fun updateEnvironmentOptions(
        catalog: HttpEnvironmentCatalog,
        preferredEnvironment: String?
    ) {
        updatingEnvironmentCombo = true
        try {
            environmentCombo.removeAllItems()
            environmentCombo.addItem(NO_ENVIRONMENT)
            catalog.names.forEach(environmentCombo::addItem)
            environmentCombo.selectedItem = preferredEnvironment
                ?.takeIf { it in catalog.names }
                ?: NO_ENVIRONMENT
        } finally {
            updatingEnvironmentCombo = false
        }
    }

    private fun showRecentRequests() {
        val entries = RequestHistoryService.getInstance(project).recent()
        if (entries.isEmpty()) {
            updateRequestActions()
            updateStatus("当前项目还没有请求历史", isError = true)
            return
        }

        val entriesByLabel = entries.associateBy(::historyEntryLabel)
        JBPopupFactory.getInstance()
            .createPopupChooserBuilder(entriesByLabel.keys.toList())
            .setTitle("最近请求：选择后加载并重发")
            .setItemChosenCallback { label ->
                entriesByLabel[label]?.let(::loadAndResend)
            }
            .createPopup()
            .showUnderneathOf(recentRequestsButton)
    }

    private fun loadAndResend(entry: RecentRequestEntry) {
        val projectRoot = projectRootPath()
        if (projectRoot == null) {
            updateStatus("当前项目缺少根目录，无法加载历史请求", isError = true)
            return
        }
        val loaded = RecentRequestReloadService.load(project, projectRoot, entry)
        if (loaded.isFailure) {
            showError("历史请求加载失败", loaded.exceptionOrNull()?.message)
            return
        }

        pendingEnvironmentName = entry.environmentName
        hasPendingEnvironment = true
        preferEndpointDraftOnce = true
        EndpointContextService.getInstance(project).setContext(
            EndpointContext(
                endpoint = loaded.getOrThrow(),
                response = null,
                activePayload = PayloadKind.REQUEST
            )
        )
        if (
            entry.environmentName != null &&
            selectedEnvironmentName() != entry.environmentName
        ) {
            showError("历史请求重发失败", "环境不存在: ${entry.environmentName}")
            return
        }
        executeCurrentRequest()
    }

    private fun historyEntryLabel(entry: RecentRequestEntry): String {
        val source = if (entry.sourceKind == EndpointSourceKind.SPRING_CONTROLLER.name) {
            val className = entry.controllerClassName?.substringAfterLast('.') ?: "未知 Controller"
            val methodName = entry.controllerMethodKey?.substringBefore('(') ?: "未知方法"
            "$className.$methodName · ${entry.controllerMappingKey.orEmpty()}"
        } else {
            val fileName = runCatching { Path.of(entry.sourceFilePath).fileName.toString() }
                .getOrDefault("未知文件")
            "$fileName @${entry.requestStartOffset}"
        }
        val environment = entry.environmentName ?: NO_ENVIRONMENT
        val time = HISTORY_TIME_FORMATTER.format(Instant.ofEpochMilli(entry.executedAtEpochMillis))
        return "$source · $environment · " +
            "HTTP ${entry.statusCode} · ${entry.durationMillis} ms · $time"
    }

    private fun projectRootPath(): Path? = project.basePath?.let(Path::of)

    private fun previewOutput() {
        val output = outputArea.text
        if (output.isBlank()) {
            updateStatus("当前没有可预览的结果", isError = true)
            return
        }

        val original = resultSourceText.ifBlank { inputArea.text }
        if (original.isBlank()) {
            updateStatus("当前没有可比较的输入内容", isError = true)
            return
        }

        JsonResultDiffDialog.show(project, "API Workbench 结果预览", original, output)
    }

    private fun writeOutputBack() {
        val output = outputArea.text
        if (output.isBlank()) {
            updateStatus("当前没有可写回的结果", isError = true)
            return
        }

        val context = currentContext
        val target = context?.activeWriteTarget()
        if (context == null || target == null) {
            updateStatus("当前内容没有可写回的源文档", isError = true)
            return
        }

        val writeResult = EndpointWriteBack.replace(project, target, output)
        if (writeResult.isFailure) {
            showError("写回失败", writeResult.exceptionOrNull()?.message)
            return
        }

        val updatedTarget = target.copy(
            range = TextRange(target.range.startOffset, target.range.startOffset + output.length),
            expectedText = output
        )
        EndpointContextService.getInstance(project).updateWriteTarget(
            kind = context.activePayload,
            target = updatedTarget,
            updatedText = output
        )
        inputArea.text = output
        resultSourceText = output
        showSuccess("已安全写回源内容")
    }

    private fun renderContext(context: EndpointContext?) {
        val previousEnvironment = selectedEnvironmentName()
        currentContext = context
        if (context == null) {
            endpointSummaryLabel.text = "独立文本模式"
            endpointSummaryLabel.toolTipText = null
            copyEndpointButton.isEnabled = false
            copyEndpointButton.isVisible = false
            payloadTabs.isVisible = false
            payloadTabs.setEnabledAt(1, false)
            pendingEnvironmentName = null
            hasPendingEnvironment = false
            requestEditor.showRawText(inputArea.text)
            refreshEnvironmentOptions(null, null)
            updateRequestActions()
            return
        }

        renderingContext = true
        try {
            val endpoint = context.endpoint
            val preferredEnvironment = if (hasPendingEnvironment) {
                pendingEnvironmentName
            } else {
                previousEnvironment.takeIf {
                    endpoint?.sourceFilePath == currentEnvironmentSourcePath
                }
            }
            pendingEnvironmentName = null
            hasPendingEnvironment = false
            val environmentError = refreshEnvironmentOptions(endpoint, preferredEnvironment)
            endpointSummaryLabel.text = EndpointContextFormatter.summary(context)
            endpointSummaryLabel.toolTipText = EndpointContextFormatter.format(context)
            copyEndpointButton.isEnabled = true
            copyEndpointButton.isVisible = true
            updateRequestActions()

            payloadTabs.isVisible = endpoint != null
            payloadTabs.setEnabledAt(1, context.response != null)
            if (endpoint != null) {
                val selectedIndex = when (context.activePayload) {
                    PayloadKind.REQUEST -> 0
                    PayloadKind.RESPONSE -> 1
                    PayloadKind.STANDALONE -> 0
                }
                if (payloadTabs.selectedIndex != selectedIndex) {
                    payloadTabs.selectedIndex = selectedIndex
                }
            }

            val text = when (context.activePayload) {
                PayloadKind.REQUEST -> {
                    val endpointDraft = context.endpoint?.let(RequestDraft::fromEndpoint)
                    val controllerDraft = endpointDraft
                        ?.takeUnless { preferEndpointDraftOnce }
                        ?.takeIf(controllerCollectionPanel::isControllerSource)
                        ?.let { controllerCollectionPanel.restoreActiveDraft() }
                    val draft = controllerDraft ?: endpointDraft
                    if (draft != null) {
                        requestEditor.loadDraft(draft)
                    }
                    preferEndpointDraftOnce = false
                    draft?.body.orEmpty()
                }
                PayloadKind.RESPONSE,
                PayloadKind.STANDALONE -> context.response?.text.orEmpty().also(requestEditor::showRawText)
            }
            outputArea.text = ""
            generatedSchemaText = ""
            resultSourceText = text
            treeViewer.clear()
            resultTabs.selectedIndex = 0
            if (environmentError != null) {
                showError("HTTP 环境读取失败", environmentError)
            } else {
                showSuccess(
                    when {
                        context.responseMetadata != null -> {
                            "请求完成：HTTP ${context.responseMetadata.statusCode}，耗时 ${context.responseMetadata.durationMillis} ms"
                        }
                        endpoint == null -> "已加载独立文本"
                        else -> "已加载当前接口端点"
                    }
                )
            }
        } finally {
            renderingContext = false
        }
    }

    private fun clearAll() {
        inputArea.text = ""
        outputArea.text = ""
        generatedSchemaText = ""
        treeViewer.clear()
        resultTabs.selectedIndex = 0
        showSuccess("已清空输入、输出和树形视图")
    }

    private companion object {
        const val NO_ENVIRONMENT = "无环境"
        val HISTORY_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter
            .ofPattern("MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault())
    }
}
