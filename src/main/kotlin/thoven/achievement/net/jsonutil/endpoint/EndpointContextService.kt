package thoven.achievement.net.jsonutil.endpoint

import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.project.Project
import java.util.concurrent.CopyOnWriteArrayList

data class EndpointContext(
    val endpoint: HttpEndpointSnapshot?,
    val response: EndpointPayloadSnapshot?,
    val activePayload: PayloadKind,
    val responseMetadata: EndpointResponseMetadata? = null,
    val writeTargets: Map<PayloadKind, EndpointWriteTarget> = emptyMap()
) {
    fun activeWriteTarget(): EndpointWriteTarget? = writeTargets[activePayload]
}

interface EndpointContextListener {
    fun contextChanged(context: EndpointContext?)
}

/**
 * 不依赖 IDEA Service 的上下文状态，便于单元测试和后续扩展其他数据来源。
 */
internal class EndpointContextState {

    private val listeners = CopyOnWriteArrayList<EndpointContextListener>()
    private var context: EndpointContext? = null

    fun current(): EndpointContext? = context

    fun setContext(value: EndpointContext) {
        context = value
        notifyListeners()
    }

    fun updateResponse(
        response: EndpointPayloadSnapshot,
        target: EndpointWriteTarget?,
        metadata: EndpointResponseMetadata? = null
    ) {
        val currentContext = context
        val targets = currentContext?.writeTargets.orEmpty().toMutableMap()
        if (target == null) {
            targets.remove(PayloadKind.RESPONSE)
        } else {
            targets[PayloadKind.RESPONSE] = target
        }

        context = EndpointContext(
            endpoint = currentContext?.endpoint,
            response = response,
            activePayload = PayloadKind.RESPONSE,
            responseMetadata = metadata,
            writeTargets = targets
        )
        notifyListeners()
    }

    fun selectPayload(kind: PayloadKind) {
        val currentContext = context ?: return
        val available = when (kind) {
            PayloadKind.REQUEST -> currentContext.endpoint != null
            PayloadKind.RESPONSE -> currentContext.response != null
            PayloadKind.STANDALONE -> true
        }
        if (!available) {
            return
        }

        if (currentContext.activePayload != kind) {
            context = currentContext.copy(activePayload = kind)
            notifyListeners()
        }
    }

    fun updateWriteTarget(
        kind: PayloadKind,
        target: EndpointWriteTarget?,
        updatedText: String? = null
    ) {
        val currentContext = context ?: return
        val targets = currentContext.writeTargets.toMutableMap()
        if (target == null) {
            targets.remove(kind)
        } else {
            targets[kind] = target
        }

        val text = updatedText ?: target?.expectedText
        val updatedEndpoint = if (kind == PayloadKind.REQUEST && text != null) {
            currentContext.endpoint?.let { endpoint ->
                endpoint.copy(
                    request = endpoint.request.copy(
                        body = endpoint.request.body?.copy(text = text)
                    )
                )
            }
        } else {
            currentContext.endpoint
        }
        val updatedResponse = if (
            (kind == PayloadKind.RESPONSE || kind == PayloadKind.STANDALONE) && text != null
        ) {
            currentContext.response?.copy(text = text)
        } else {
            currentContext.response
        }

        context = currentContext.copy(
            endpoint = updatedEndpoint,
            response = updatedResponse,
            writeTargets = targets
        )
        notifyListeners()
    }

    fun clear() {
        if (context != null) {
            context = null
            notifyListeners()
        }
    }

    fun addListener(listener: EndpointContextListener): () -> Unit {
        listeners.addIfAbsent(listener)
        listener.contextChanged(context)
        return { listeners.remove(listener) }
    }

    private fun notifyListeners() {
        listeners.forEach { it.contextChanged(context) }
    }
}

@Service(Service.Level.PROJECT)
class EndpointContextService {

    private val state = EndpointContextState()

    fun current(): EndpointContext? = state.current()

    fun setContext(context: EndpointContext) {
        state.setContext(context)
    }

    fun updateResponse(
        response: EndpointPayloadSnapshot,
        target: EndpointWriteTarget?,
        metadata: EndpointResponseMetadata? = null
    ) {
        state.updateResponse(response, target, metadata)
    }

    fun selectPayload(kind: PayloadKind) {
        state.selectPayload(kind)
    }

    fun updateWriteTarget(
        kind: PayloadKind,
        target: EndpointWriteTarget?,
        updatedText: String? = null
    ) {
        state.updateWriteTarget(kind, target, updatedText)
    }

    fun activeWriteTarget(): EndpointWriteTarget? = state.current()?.activeWriteTarget()

    fun clear() {
        state.clear()
    }

    fun addListener(listener: EndpointContextListener, parentDisposable: Disposable) {
        val remove = state.addListener(listener)
        Disposer.register(parentDisposable, object : Disposable {
            override fun dispose() {
                remove()
            }
        })
    }

    companion object {
        fun getInstance(project: Project): EndpointContextService = project.service()
    }
}
