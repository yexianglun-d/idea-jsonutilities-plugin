package thoven.achievement.net.jsonutil.endpoint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class EndpointContextServiceTest {

    @Test
    fun `select payload changes active source without losing response`() {
        val state = EndpointContextState()
        val endpoint = HttpEndpointSnapshot(
            request = HttpRequestSnapshot(
                method = "GET",
                target = "/users",
                headers = linkedMapOf(),
                body = null,
                requestRange = SourceRange(0, 5)
            )
        )
        val response = EndpointPayloadSnapshot(PayloadKind.RESPONSE, "{\"ok\":true}", null)
        val context = EndpointContext(
            endpoint = endpoint,
            response = response,
            activePayload = PayloadKind.REQUEST
        )

        state.setContext(context)
        state.selectPayload(PayloadKind.RESPONSE)

        assertEquals(PayloadKind.RESPONSE, state.current()?.activePayload)
        assertSame(response, state.current()?.response)
    }

    @Test
    fun `update response keeps request context and switches to response`() {
        val state = EndpointContextState()
        val endpoint = HttpEndpointSnapshot(
            request = HttpRequestSnapshot(
                method = "POST",
                target = "/users",
                headers = linkedMapOf(),
                body = null,
                requestRange = SourceRange(0, 6)
            )
        )
        state.setContext(EndpointContext(endpoint, null, PayloadKind.REQUEST))

        val response = EndpointPayloadSnapshot(PayloadKind.RESPONSE, "{}", null)
        state.updateResponse(response, null)

        assertSame(endpoint, state.current()?.endpoint)
        assertSame(response, state.current()?.response)
        assertEquals(PayloadKind.RESPONSE, state.current()?.activePayload)
    }

    @Test
    fun `clear publishes an empty state`() {
        val state = EndpointContextState()
        state.setContext(EndpointContext(null, null, PayloadKind.STANDALONE))
        state.clear()

        assertNull(state.current())
    }
}
