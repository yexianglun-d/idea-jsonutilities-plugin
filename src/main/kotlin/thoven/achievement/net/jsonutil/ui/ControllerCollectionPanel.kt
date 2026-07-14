package thoven.achievement.net.jsonutil.ui

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.psi.PsiManager
import com.intellij.psi.PsiTreeChangeAdapter
import com.intellij.psi.PsiTreeChangeEvent
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.util.ui.JBUI
import thoven.achievement.net.jsonutil.controller.ControllerCollectionRef
import thoven.achievement.net.jsonutil.controller.ControllerWorkspaceService
import thoven.achievement.net.jsonutil.controller.SpringControllerDescriptor
import thoven.achievement.net.jsonutil.controller.SpringControllerScanner
import thoven.achievement.net.jsonutil.controller.SpringEndpointDescriptor
import thoven.achievement.net.jsonutil.endpoint.RequestDraft
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JPanel
import javax.swing.SwingUtilities

/**
 * 管理源码关联 Controller 集合。集合仅保存 PSI 身份，请求草稿只保留在当前 IDE 会话内。
 */
class ControllerCollectionPanel(
    private val project: Project,
    private val parentDisposable: Disposable,
    private val draftSupplier: () -> RequestDraft?,
    private val onDraftSelected: (RequestDraft, SpringEndpointDescriptor) -> Unit,
    private val onStatus: (String, Boolean) -> Unit
) : JPanel(BorderLayout(0, 6)) {

    private val workspace = ControllerWorkspaceService.getInstance(project)
    private val baseUrlField = JBTextField(workspace.baseUrl())
    private val controllerCombo = JComboBox<String>()
    private val endpointCombo = JComboBox<String>()
    private val addButton = JButton("项目接口")
    private val refreshButton = JButton("从源码刷新")
    private val removeButton = JButton("移除")
    private val headerButton = JButton("公共 Header")
    private val scannedControllers = linkedMapOf<String, SpringControllerDescriptor>()
    private val controllerLabels = linkedMapOf<String, ControllerCollectionRef>()
    private val endpointLabels = linkedMapOf<String, SpringEndpointDescriptor>()
    private val draftCache = mutableMapOf<String, RequestDraft>()
    private val dirtyDrafts = mutableSetOf<String>()
    private var activeEndpoint: SpringEndpointDescriptor? = null
    private var updatingControls = false
    private var sourceStale = false
    private var scanning = false

    init {
        border = BorderFactory.createTitledBorder("Spring Boot 项目接口")
        add(createToolbar(), BorderLayout.NORTH)
        add(createSelectors(), BorderLayout.CENTER)
        installListeners(parentDisposable)
        rebuildControllerCombo(null)
        DumbService.getInstance(project).runWhenSmart {
            SwingUtilities.invokeLater { scanControllers(ScanMode.INITIAL) }
        }
    }

    fun markCurrentDraftDirty() {
        activeEndpoint?.let { dirtyDrafts.add(endpointKey(it)) }
    }

    fun hasActiveEndpoint(): Boolean = activeEndpoint != null

    fun isControllerSource(draft: RequestDraft?): Boolean {
        val source = draft?.source ?: return false
        return activeEndpoint?.let { endpoint ->
            source.controllerClassName == endpoint.controller.classQualifiedName &&
                source.controllerMethodKey == endpoint.methodKey &&
                source.controllerMappingKey == endpoint.mappingKey
        } == true
    }

    fun activeRequestDraft(): RequestDraft? {
        saveCurrentDraft()
        val endpoint = activeEndpoint ?: return null
        return draftCache[endpointKey(endpoint)]
            ?: endpoint.toDraft(workspace.baseUrl(), workspace.defaultHeaders())
    }

    fun restoreActiveDraft(): RequestDraft? {
        val endpoint = activeEndpoint ?: return null
        return draftCache[endpointKey(endpoint)]
            ?: endpoint.toDraft(workspace.baseUrl(), workspace.defaultHeaders())
    }

    private fun createToolbar(): JPanel {
        val panel = JPanel(BorderLayout(8, 0))
        val baseUrl = JPanel(BorderLayout(4, 0))
        baseUrl.add(JBLabel("Base URL"), BorderLayout.WEST)
        baseUrl.add(baseUrlField, BorderLayout.CENTER)
        panel.add(baseUrl, BorderLayout.CENTER)

        val actions = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0))
        actions.add(headerButton)
        actions.add(addButton)
        actions.add(refreshButton)
        actions.add(removeButton)
        panel.add(actions, BorderLayout.EAST)
        return panel
    }

    private fun createSelectors(): JPanel {
        val panel = JPanel(GridLayout(1, 2, 8, 0))
        panel.border = JBUI.Borders.emptyTop(2)
        panel.add(fieldPanel("Controller 集合", controllerCombo))
        panel.add(fieldPanel("请求方法", endpointCombo))
        return panel
    }

    private fun fieldPanel(label: String, comboBox: JComboBox<String>): JPanel {
        val panel = JPanel(BorderLayout(4, 0))
        panel.add(JBLabel(label), BorderLayout.WEST)
        panel.add(comboBox, BorderLayout.CENTER)
        return panel
    }

    private fun installListeners(parentDisposable: Disposable) {
        addButton.addActionListener { scanControllers(ScanMode.ADD) }
        refreshButton.addActionListener {
            saveCurrentDraft()
            if (dirtyDrafts.isNotEmpty()) {
                val answer = Messages.showYesNoDialog(
                    project,
                    "从源码刷新会清空当前会话中已修改的 Controller 请求草稿，是否继续？",
                    "刷新 Controller",
                    Messages.getQuestionIcon()
                )
                if (answer != Messages.YES) {
                    return@addActionListener
                }
            }
            draftCache.clear()
            dirtyDrafts.clear()
            scanControllers(ScanMode.REFRESH)
        }
        removeButton.addActionListener { removeSelectedController() }
        headerButton.addActionListener { editDefaultHeaders() }
        baseUrlField.addActionListener { saveBaseUrlAndReload() }
        baseUrlField.addFocusListener(object : FocusAdapter() {
            override fun focusLost(event: FocusEvent) {
                saveBaseUrlAndReload()
            }
        })
        controllerCombo.addActionListener {
            if (!updatingControls) {
                saveCurrentDraft()
                rebuildEndpointCombo(selectedControllerReference())
            }
        }
        endpointCombo.addActionListener {
            if (!updatingControls) {
                saveCurrentDraft()
                loadSelectedEndpoint()
            }
        }

        PsiManager.getInstance(project).addPsiTreeChangeListener(
            object : PsiTreeChangeAdapter() {
                override fun childrenChanged(event: PsiTreeChangeEvent) = markSourcesStale(event)
                override fun childAdded(event: PsiTreeChangeEvent) = markSourcesStale(event)
                override fun childRemoved(event: PsiTreeChangeEvent) = markSourcesStale(event)
                override fun childReplaced(event: PsiTreeChangeEvent) = markSourcesStale(event)
                override fun propertyChanged(event: PsiTreeChangeEvent) = markSourcesStale(event)
            },
            parentDisposable
        )
    }

    private fun scanControllers(mode: ScanMode) {
        if (scanning) {
            return
        }
        if (DumbService.getInstance(project).isDumb) {
            onStatus("项目索引尚未完成，暂不执行 Controller 扫描", true)
            return
        }

        scanning = true
        setScanActionsEnabled(false)
        onStatus("正在扫描生产 Java 源码中的 Spring Controller...", false)
        ReadAction.nonBlocking<Result<List<SpringControllerDescriptor>>> {
            runCatching { SpringControllerScanner.scan(project) }
        }
            .expireWith(parentDisposable)
            .finishOnUiThread(ModalityState.any()) { result ->
                scanning = false
                setScanActionsEnabled(true)
                if (result.isFailure) {
                    onStatus("Controller 扫描失败：${result.exceptionOrNull()?.message}", true)
                    return@finishOnUiThread
                }
                applyScanResult(result.getOrThrow(), mode)
            }
            .submit(AppExecutorUtil.getAppExecutorService())
    }

    private fun applyScanResult(controllers: List<SpringControllerDescriptor>, mode: ScanMode) {
        val selectedKey = selectedControllerReference()?.key
        scannedControllers.clear()
        controllers.forEach { scannedControllers[it.reference.key] = it }
        sourceStale = false
        refreshButton.text = "从源码刷新"
        rebuildControllerCombo(selectedKey)

        when (mode) {
            ScanMode.ADD -> showControllerChooser(controllers)
            ScanMode.REFRESH -> onStatus("已从源码刷新 ${controllers.size} 个 Controller", false)
            ScanMode.INITIAL -> if (workspace.controllers().isNotEmpty()) {
                onStatus("已载入 ${workspace.controllers().size} 个 Controller 集合", false)
            }
        }
    }

    private fun showControllerChooser(controllers: List<SpringControllerDescriptor>) {
        if (controllers.isEmpty()) {
            onStatus("当前项目没有找到标准 Java Spring Controller", true)
            return
        }
        val choices = linkedMapOf<String, SpringControllerDescriptor>()
        controllers.forEach { controller ->
            val paths = controller.endpoints.map { it.path }.distinct().take(4).joinToString(", ")
            val label = "${controller.displayName} [${controller.reference.moduleName}] · " +
                "${controller.reference.classQualifiedName} · $paths"
            choices[label] = controller
        }
        JBPopupFactory.getInstance()
            .createPopupChooserBuilder(choices.keys.toList())
            .setTitle("搜索并添加 Controller")
            .setNamerForFiltering { label -> label }
            .setFilterAlwaysVisible(true)
            .setItemChosenCallback { label: String ->
                choices[label]?.let(::addController)
            }
            .createPopup()
            .showUnderneathOf(addButton)
    }

    private fun addController(controller: SpringControllerDescriptor) {
        val added = workspace.addController(controller.reference)
        rebuildControllerCombo(controller.reference.key)
        if (added) {
            onStatus("已添加 Controller：${controller.reference.classQualifiedName}", false)
        } else {
            onStatus("Controller 已在集合中：${controller.reference.classQualifiedName}", false)
        }
    }

    private fun removeSelectedController() {
        val reference = selectedControllerReference() ?: return
        saveCurrentDraft()
        workspace.removeController(reference.key)
        draftCache.keys.removeIf { it.startsWith("${reference.key}|") }
        dirtyDrafts.removeIf { it.startsWith("${reference.key}|") }
        activeEndpoint = null
        rebuildControllerCombo(null)
        onStatus("已从集合移除 ${reference.classQualifiedName}，源码未改动", false)
    }

    private fun editDefaultHeaders() {
        while (true) {
            val dialog = HeaderTemplatesDialog(project, workspace.defaultHeaders())
            if (!dialog.showAndGet()) {
                return
            }
            val parsed = dialog.parsedHeaders()
            val result = parsed.fold(
                onSuccess = workspace::replaceDefaultHeaders,
                onFailure = { Result.failure(it) }
            )
            if (result.isSuccess) {
                if (dirtyDrafts.isEmpty()) {
                    loadSelectedEndpoint()
                }
                onStatus("已保存 Controller 公共 Header 模板", false)
                return
            }
            Messages.showErrorDialog(project, result.exceptionOrNull()?.message, "公共 Header 无法保存")
        }
    }

    private fun saveBaseUrlAndReload() {
        val oldValue = workspace.baseUrl()
        workspace.setBaseUrl(baseUrlField.text)
        baseUrlField.text = workspace.baseUrl()
        if (workspace.baseUrl() != oldValue && activeEndpoint?.let(::endpointKey) !in dirtyDrafts) {
            loadSelectedEndpoint()
        }
    }

    private fun rebuildControllerCombo(preferredKey: String?) {
        val references = workspace.controllers()
        controllerLabels.clear()
        references.forEach { reference ->
            controllerLabels[controllerLabel(reference)] = reference
        }
        updatingControls = true
        try {
            controllerCombo.removeAllItems()
            controllerLabels.keys.forEach(controllerCombo::addItem)
            val selectedLabel = controllerLabels.entries
                .firstOrNull { it.value.key == preferredKey }
                ?.key
                ?: controllerLabels.keys.firstOrNull()
            controllerCombo.selectedItem = selectedLabel
        } finally {
            updatingControls = false
        }
        rebuildEndpointCombo(selectedControllerReference())
        removeButton.isEnabled = references.isNotEmpty()
    }

    private fun rebuildEndpointCombo(reference: ControllerCollectionRef?) {
        activeEndpoint = null
        endpointLabels.clear()
        val controller = reference?.let { scannedControllers[it.key] }
        controller?.endpoints.orEmpty().forEach { endpoint ->
            var label = endpoint.displayName
            if (label in endpointLabels) {
                label = "$label · ${endpoint.methodKey}"
            }
            endpointLabels[label] = endpoint
        }
        updatingControls = true
        try {
            endpointCombo.removeAllItems()
            endpointLabels.keys.forEach(endpointCombo::addItem)
            endpointCombo.selectedIndex = if (endpointLabels.isEmpty()) -1 else 0
        } finally {
            updatingControls = false
        }
        endpointCombo.isEnabled = endpointLabels.isNotEmpty()
        if (reference != null && controller == null && scannedControllers.isNotEmpty()) {
            onStatus("Controller 已失效或源码已移动，请刷新后重新选择：${reference.classQualifiedName}", true)
        }
        loadSelectedEndpoint()
    }

    private fun loadSelectedEndpoint() {
        val label = endpointCombo.selectedItem as? String
        val endpoint = label?.let(endpointLabels::get)
        activeEndpoint = endpoint
        if (endpoint == null) {
            return
        }
        val draft = draftCache[endpointKey(endpoint)]
            ?: endpoint.toDraft(workspace.baseUrl(), workspace.defaultHeaders())
        onDraftSelected(draft, endpoint)
        val warnings = draft.warnings
        if (warnings.isEmpty()) {
            onStatus("已从源码生成请求：${endpoint.displayName}", false)
        } else {
            onStatus("已生成请求，${warnings.size} 项需手工完善：${warnings.first()}", true)
        }
    }

    private fun saveCurrentDraft() {
        val endpoint = activeEndpoint ?: return
        val draft = draftSupplier() ?: return
        if (!isControllerSource(draft)) {
            return
        }
        draftCache[endpointKey(endpoint)] = draft
    }

    private fun selectedControllerReference(): ControllerCollectionRef? {
        return controllerLabels[controllerCombo.selectedItem as? String]
    }

    private fun controllerLabel(reference: ControllerCollectionRef): String {
        val name = reference.classQualifiedName.substringAfterLast('.')
        return "$name [${reference.moduleName}] · ${reference.classQualifiedName}"
    }

    private fun endpointKey(endpoint: SpringEndpointDescriptor): String {
        return "${endpoint.controller.key}|${endpoint.methodKey}|${endpoint.mappingKey}"
    }

    private fun markSourcesStale(event: PsiTreeChangeEvent) {
        val fileName = event.file?.name.orEmpty()
        if (workspace.controllers().isEmpty() || !fileName.endsWith(".java", ignoreCase = true)) {
            return
        }
        sourceStale = true
        refreshButton.text = "从源码刷新 *"
        onStatus("Controller 源码已变化，集合等待刷新", false)
    }

    private fun setScanActionsEnabled(enabled: Boolean) {
        addButton.isEnabled = enabled
        refreshButton.isEnabled = enabled
    }

    private enum class ScanMode {
        INITIAL,
        ADD,
        REFRESH
    }
}
