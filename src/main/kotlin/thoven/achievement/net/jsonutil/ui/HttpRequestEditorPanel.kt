package thoven.achievement.net.jsonutil.ui

import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import thoven.achievement.net.jsonutil.endpoint.RequestDraft
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterLocation
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JPanel
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.table.DefaultTableModel

/**
 * `.http` 与 Spring Controller 共用的轻量请求编辑器。
 */
class HttpRequestEditorPanel(private val bodyArea: JBTextArea) : JPanel(BorderLayout(0, 6)) {

    private val methodCombo = JComboBox(HTTP_METHODS)
    private val urlField = JBTextField()
    private val parameterModel = TypedTableModel(
        arrayOf("启用", "位置", "名称", "值"),
        setOf(0)
    )
    private val headerModel = TypedTableModel(
        arrayOf("启用", "名称", "值"),
        setOf(0)
    )
    private val parameterTable = JBTable(parameterModel)
    private val headerTable = JBTable(headerModel)
    private val detailsTabs = JBTabbedPane()
    private val requestLinePanel = JPanel(BorderLayout(6, 0))
    private val changeListeners = mutableListOf<() -> Unit>()
    private var loadedDraft: RequestDraft? = null
    private var loading = false
    private var requestMode = false

    init {
        methodCombo.isEditable = true
        methodCombo.preferredSize = Dimension(JBUI.scale(100), JBUI.scale(28))
        requestLinePanel.add(methodCombo, BorderLayout.WEST)
        requestLinePanel.add(urlField, BorderLayout.CENTER)

        parameterTable.emptyText.text = "暂无 Path / Query 参数"
        headerTable.emptyText.text = "暂无 Header"
        parameterTable.rowHeight = JBUI.scale(24)
        headerTable.rowHeight = JBUI.scale(24)

        detailsTabs.addTab("Body", JBScrollPane(bodyArea))
        detailsTabs.addTab("Path / Query", createTablePanel(parameterTable, parameterModel, 4))
        detailsTabs.addTab("Headers", createTablePanel(headerTable, headerModel, 3))

        add(requestLinePanel, BorderLayout.NORTH)
        add(detailsTabs, BorderLayout.CENTER)
        installChangeListeners()
        setRequestMode(false)
    }

    fun loadDraft(draft: RequestDraft) {
        loading = true
        try {
            loadedDraft = draft.copy(
                parameters = draft.parameters.map { it.copy() },
                headers = draft.headers.map { it.copy() }
            )
            methodCombo.selectedItem = draft.method
            urlField.text = draft.url
            replaceRows(parameterModel, draft.parameters.map {
                arrayOf<Any>(it.enabled, it.location.name, it.name, it.value)
            })
            replaceRows(headerModel, draft.headers.map {
                arrayOf<Any>(it.enabled, it.name, it.value)
            })
            bodyArea.text = draft.body.orEmpty()
            detailsTabs.selectedIndex = 0
            setRequestMode(true)
        } finally {
            loading = false
        }
    }

    fun showRawText(text: String) {
        loading = true
        try {
            bodyArea.text = text
            setRequestMode(false)
        } finally {
            loading = false
        }
    }

    fun currentDraft(): RequestDraft? {
        val original = loadedDraft ?: return null
        if (!requestMode) {
            return original
        }
        return original.copy(
            method = methodCombo.editor.item?.toString().orEmpty(),
            url = urlField.text,
            parameters = (0 until parameterModel.rowCount).map { row ->
                RequestParameterDraft(
                    location = runCatching {
                        RequestParameterLocation.valueOf(cellText(parameterModel, row, 1).uppercase())
                    }.getOrDefault(RequestParameterLocation.QUERY),
                    name = cellText(parameterModel, row, 2),
                    value = cellText(parameterModel, row, 3),
                    enabled = cellBoolean(parameterModel, row, 0)
                )
            },
            headers = (0 until headerModel.rowCount).map { row ->
                RequestHeaderDraft(
                    name = cellText(headerModel, row, 1),
                    value = cellText(headerModel, row, 2),
                    enabled = cellBoolean(headerModel, row, 0)
                )
            },
            body = bodyArea.text.takeIf { it.isNotEmpty() }
        )
    }

    fun isDirty(): Boolean {
        val current = currentDraft() ?: return false
        return requestMode && current != loadedDraft
    }

    fun isRequestMode(): Boolean = requestMode

    fun addChangeListener(listener: () -> Unit) {
        changeListeners.add(listener)
    }

    private fun setRequestMode(enabled: Boolean) {
        requestMode = enabled
        requestLinePanel.isVisible = enabled
        detailsTabs.setEnabledAt(1, enabled)
        detailsTabs.setEnabledAt(2, enabled)
        if (!enabled && detailsTabs.selectedIndex != 0) {
            detailsTabs.selectedIndex = 0
        }
    }

    private fun createTablePanel(
        table: JBTable,
        model: DefaultTableModel,
        columnCount: Int
    ): JPanel {
        val panel = JPanel(BorderLayout(0, 4))
        val toolbar = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0))
        toolbar.add(JBLabel(if (columnCount == 4) "参数" else "请求头"))
        toolbar.add(JButton("添加").apply {
            addActionListener {
                val row = if (columnCount == 4) {
                    arrayOf<Any>(true, RequestParameterLocation.QUERY.name, "", "")
                } else {
                    arrayOf<Any>(true, "", "")
                }
                model.addRow(row)
            }
        })
        toolbar.add(JButton("删除").apply {
            addActionListener {
                table.selectedRows.sortedDescending().forEach(model::removeRow)
            }
        })
        panel.add(toolbar, BorderLayout.NORTH)
        panel.add(JBScrollPane(table), BorderLayout.CENTER)
        return panel
    }

    private fun installChangeListeners() {
        methodCombo.addActionListener { changed() }
        urlField.document.addDocumentListener(ChangeDocumentListener(::changed))
        bodyArea.document.addDocumentListener(ChangeDocumentListener(::changed))
        parameterModel.addTableModelListener { changed() }
        headerModel.addTableModelListener { changed() }
    }

    private fun changed() {
        if (!loading) {
            changeListeners.forEach { it() }
        }
    }

    private fun replaceRows(model: DefaultTableModel, rows: List<Array<out Any>>) {
        model.rowCount = 0
        rows.forEach(model::addRow)
    }

    private fun cellText(model: DefaultTableModel, row: Int, column: Int): String {
        return model.getValueAt(row, column)?.toString().orEmpty()
    }

    private fun cellBoolean(model: DefaultTableModel, row: Int, column: Int): Boolean {
        return model.getValueAt(row, column) as? Boolean ?: true
    }

    private class TypedTableModel(
        columns: Array<String>,
        private val booleanColumns: Set<Int>
    ) : DefaultTableModel(columns, 0) {
        override fun getColumnClass(columnIndex: Int): Class<*> {
            return if (columnIndex in booleanColumns) java.lang.Boolean::class.java else String::class.java
        }
    }

    private class ChangeDocumentListener(private val listener: () -> Unit) : DocumentListener {
        override fun insertUpdate(event: DocumentEvent) = listener()
        override fun removeUpdate(event: DocumentEvent) = listener()
        override fun changedUpdate(event: DocumentEvent) = listener()
    }

    private companion object {
        val HTTP_METHODS = arrayOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "ANY")
    }
}
