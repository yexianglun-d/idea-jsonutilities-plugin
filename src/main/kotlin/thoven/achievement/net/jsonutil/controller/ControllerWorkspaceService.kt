package thoven.achievement.net.jsonutil.controller

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft

data class ControllerReferenceState(
    var moduleName: String = "",
    var classQualifiedName: String = "",
    var sourceFilePath: String = ""
)

data class HeaderTemplateState(
    var name: String = "",
    var value: String = "",
    var enabled: Boolean = true
)

@Service(Service.Level.PROJECT)
@State(
    name = "JsonUtilitiesControllerWorkspace",
    storages = [Storage(StoragePathMacros.WORKSPACE_FILE)]
)
class ControllerWorkspaceService : PersistentStateComponent<ControllerWorkspaceService.State> {

    data class State(
        var baseUrl: String = DEFAULT_BASE_URL,
        var defaultHeaders: MutableList<HeaderTemplateState> = mutableListOf(),
        var controllers: MutableList<ControllerReferenceState> = mutableListOf()
    )

    private var currentState = State()

    @Synchronized
    override fun getState(): State = currentState.deepCopy()

    @Synchronized
    override fun loadState(state: State) {
        val uniqueControllers = linkedMapOf<String, ControllerReferenceState>()
        state.controllers.forEach { reference ->
            if (reference.moduleName.isNotBlank() && reference.classQualifiedName.isNotBlank()) {
                uniqueControllers.putIfAbsent(
                    "${reference.moduleName}:${reference.classQualifiedName}",
                    reference.copy()
                )
            }
        }
        currentState = State(
            baseUrl = state.baseUrl.trim().ifBlank { DEFAULT_BASE_URL },
            defaultHeaders = state.defaultHeaders.filter { header ->
                runCatching {
                    validateHeader(RequestHeaderDraft(header.name, header.value, header.enabled))
                }.isSuccess
            }.mapTo(mutableListOf()) { it.copy() },
            controllers = uniqueControllers.values.toMutableList()
        )
    }

    @Synchronized
    fun baseUrl(): String = currentState.baseUrl

    @Synchronized
    fun setBaseUrl(value: String) {
        currentState.baseUrl = value.trim().ifBlank { DEFAULT_BASE_URL }
    }

    @Synchronized
    fun defaultHeaders(): List<RequestHeaderDraft> {
        return currentState.defaultHeaders.map { RequestHeaderDraft(it.name, it.value, it.enabled) }
    }

    @Synchronized
    fun replaceDefaultHeaders(headers: List<RequestHeaderDraft>): Result<Unit> {
        return runCatching {
            headers.forEach { header -> validateHeader(header) }
            currentState.defaultHeaders = headers.mapTo(mutableListOf()) {
                HeaderTemplateState(it.name.trim(), it.value, it.enabled)
            }
        }
    }

    @Synchronized
    fun controllers(): List<ControllerCollectionRef> {
        return currentState.controllers.map {
            ControllerCollectionRef(it.moduleName, it.classQualifiedName, it.sourceFilePath)
        }
    }

    @Synchronized
    fun addController(reference: ControllerCollectionRef): Boolean {
        if (currentState.controllers.any {
                it.moduleName == reference.moduleName && it.classQualifiedName == reference.classQualifiedName
            }
        ) {
            return false
        }
        currentState.controllers.add(
            ControllerReferenceState(
                reference.moduleName,
                reference.classQualifiedName,
                reference.sourceFilePath
            )
        )
        return true
    }

    @Synchronized
    fun removeController(key: String): Boolean {
        return currentState.controllers.removeAll { "${it.moduleName}:${it.classQualifiedName}" == key }
    }

    private fun validateHeader(header: RequestHeaderDraft) {
        require(header.name.isNotBlank()) { "公共 Header 名称不能为空" }
        if (!header.enabled || header.value.isBlank() || !isSensitiveHeader(header.name)) {
            return
        }
        require(isSafeVariableTemplate(header.name, header.value)) {
            "敏感 Header ${header.name} 不允许保存明文，请改用 http-client.private.env.json 变量"
        }
    }

    private fun isSensitiveHeader(name: String): Boolean {
        return name.trim().lowercase() in SENSITIVE_HEADERS
    }

    private fun isSafeVariableTemplate(name: String, value: String): Boolean {
        val trimmed = value.trim()
        return when (name.trim().lowercase()) {
            "authorization", "proxy-authorization" -> AUTH_TEMPLATE.matches(trimmed)
            "cookie" -> trimmed.split(';').all { cookiePart ->
                val cookieValue = cookiePart.substringAfter('=', cookiePart).trim()
                VARIABLE_TEMPLATE.matches(cookieValue)
            }
            else -> VARIABLE_TEMPLATE.matches(trimmed)
        }
    }

    private fun State.deepCopy(): State {
        return State(
            baseUrl = baseUrl,
            defaultHeaders = defaultHeaders.mapTo(mutableListOf()) { it.copy() },
            controllers = controllers.mapTo(mutableListOf()) { it.copy() }
        )
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://localhost:8080"
        private val SENSITIVE_HEADERS = setOf(
            "authorization",
            "cookie",
            "proxy-authorization",
            "x-api-key"
        )
        private val VARIABLE_TEMPLATE = Regex("\\{\\{[^{}]+}}")
        private val AUTH_TEMPLATE = Regex(
            "(?i)(?:Bearer|Basic|Digest)?\\s*\\{\\{[^{}]+}}"
        )

        fun getInstance(project: Project): ControllerWorkspaceService = project.service()
    }
}
