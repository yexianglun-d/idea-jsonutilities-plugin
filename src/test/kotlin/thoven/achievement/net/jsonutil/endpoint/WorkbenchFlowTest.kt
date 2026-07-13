package thoven.achievement.net.jsonutil.endpoint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class WorkbenchFlowTest {

    @Test
    fun `parse endpoint import response and switch active payload`() {
        val source = """
            POST http://localhost:8080/users
            Content-Type: application/json

            {"name":"Alice"}
        """.trimIndent()
        val endpoint = HttpFileParser.parse(source, source.indexOf("name")).getOrThrow()
        val state = EndpointContextState()

        state.setContext(
            EndpointContext(
                endpoint = endpoint,
                response = null,
                activePayload = PayloadKind.REQUEST
            )
        )
        assertEquals("{\"name\":\"Alice\"}", state.current()?.endpoint?.request?.body?.text)

        state.updateResponse(
            EndpointPayloadSnapshot(PayloadKind.RESPONSE, "{\"id\":1}", null),
            target = null
        )
        assertEquals(PayloadKind.RESPONSE, state.current()?.activePayload)
        assertEquals("{\"id\":1}", state.current()?.response?.text)

        state.selectPayload(PayloadKind.REQUEST)
        assertEquals(PayloadKind.REQUEST, state.current()?.activePayload)
        assertNotNull(state.current()?.endpoint?.request?.body)

        state.selectPayload(PayloadKind.RESPONSE)
        assertEquals("{\"id\":1}", state.current()?.response?.text)
    }
}
