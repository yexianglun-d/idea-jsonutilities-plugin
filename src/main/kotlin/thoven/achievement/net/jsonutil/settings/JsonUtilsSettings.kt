package thoven.achievement.net.jsonutil.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service

@Service(Service.Level.APP)
@State(name = "JsonUtilsSettings", storages = [Storage("json-utils-settings.xml")])
class JsonUtilsSettings : PersistentStateComponent<JsonUtilsSettings.State> {

    data class State(
        var indentSize: Int = DEFAULT_INDENT_SIZE
    )

    private var state = State()

    var indentSize: Int
        get() = state.indentSize.coerceIn(MIN_INDENT_SIZE, MAX_INDENT_SIZE)
        set(value) {
            state = state.copy(indentSize = value.coerceIn(MIN_INDENT_SIZE, MAX_INDENT_SIZE))
        }

    override fun getState(): State = state

    override fun loadState(state: State) {
        this.state = state.copy(indentSize = state.indentSize.coerceIn(MIN_INDENT_SIZE, MAX_INDENT_SIZE))
    }

    companion object {
        const val DEFAULT_INDENT_SIZE = 2
        const val MIN_INDENT_SIZE = 2
        const val MAX_INDENT_SIZE = 8

        fun getInstance(): JsonUtilsSettings = service()

        fun currentIndentSize(): Int {
            return runCatching { getInstance().indentSize }.getOrDefault(DEFAULT_INDENT_SIZE)
        }
    }
}
