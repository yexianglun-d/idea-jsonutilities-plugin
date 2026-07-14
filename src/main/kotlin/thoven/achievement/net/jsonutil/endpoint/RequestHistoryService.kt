package thoven.achievement.net.jsonutil.endpoint

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project

data class RecentRequestEntry(
    var sourceKind: String = EndpointSourceKind.HTTP_FILE.name,
    var sourceFilePath: String = "",
    var requestStartOffset: Int = 0,
    var moduleName: String? = null,
    var controllerClassName: String? = null,
    var controllerMethodKey: String? = null,
    var controllerMappingKey: String? = null,
    var requestMethod: String? = null,
    var environmentName: String? = null,
    var statusCode: Int = 0,
    var durationMillis: Long = 0,
    var executedAtEpochMillis: Long = 0
)

@Service(Service.Level.PROJECT)
@State(
    name = "JsonUtilitiesRequestHistory",
    storages = [Storage(StoragePathMacros.WORKSPACE_FILE)]
)
class RequestHistoryService : PersistentStateComponent<RequestHistoryService.State> {

    data class State(
        var entries: MutableList<RecentRequestEntry> = mutableListOf()
    )

    private var currentState = State()

    @Synchronized
    override fun getState(): State {
        return State(currentState.entries.mapTo(mutableListOf()) { it.copy() })
    }

    @Synchronized
    override fun loadState(state: State) {
        currentState = State(
            state.entries.take(MAX_HISTORY_SIZE).mapTo(mutableListOf()) { it.copy() }
        )
    }

    @Synchronized
    fun record(entry: RecentRequestEntry) {
        val entries = currentState.entries
        entries.removeAll { existing -> existing.sameRequestAs(entry) }
        entries.add(0, entry.copy())
        if (entries.size > MAX_HISTORY_SIZE) {
            entries.subList(MAX_HISTORY_SIZE, entries.size).clear()
        }
    }

    @Synchronized
    fun recent(): List<RecentRequestEntry> = currentState.entries.map { it.copy() }

    @Synchronized
    fun clear() {
        currentState = State()
    }

    private fun RecentRequestEntry.sameRequestAs(other: RecentRequestEntry): Boolean {
        if (sourceKind != other.sourceKind || environmentName != other.environmentName) {
            return false
        }
        return if (sourceKind == EndpointSourceKind.SPRING_CONTROLLER.name) {
            moduleName == other.moduleName &&
                controllerClassName == other.controllerClassName &&
                controllerMethodKey == other.controllerMethodKey &&
                controllerMappingKey == other.controllerMappingKey
        } else {
            sourceFilePath == other.sourceFilePath &&
                requestStartOffset == other.requestStartOffset
        }
    }

    companion object {
        private const val MAX_HISTORY_SIZE = 20

        fun getInstance(project: Project): RequestHistoryService = project.service()
    }
}
