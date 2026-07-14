package thoven.achievement.net.jsonutil.endpoint

import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test
    fun `prepare request resolves environment and creates content free history entry`() {
        val projectRoot = Files.createTempDirectory("jsonutils-workbench-flow")
        try {
            val requestFile = projectRoot.resolve("users.http")
            requestFile.writeText(
                """
                POST http://{{host}}/users
                Authorization: Bearer {{token}}
                Content-Type: application/json

                {"original":"{{token}}"}
                """.trimIndent()
            )
            projectRoot.resolve("http-client.env.json").writeText(
                """{"dev":{"host":"localhost:8080","token":"public-token"}}"""
            )
            projectRoot.resolve("http-client.private.env.json").writeText(
                """{"dev":{"token":"private-secret"}}"""
            )
            val endpoint = HttpFileParser.parse(
                requestFile.toFile().readText(),
                caretOffset = 0,
                sourceFilePath = requestFile.toRealPath().toString()
            ).getOrThrow()

            val prepared = EndpointRequestWorkflow.prepare(
                projectRoot = projectRoot,
                endpoint = endpoint,
                environmentName = "dev",
                visibleBodyText = """{"visible":"{{token}}"}"""
            ).getOrThrow()

            assertEquals(listOf("dev"), prepared.catalog.names)
            assertEquals("http://localhost:8080/users", prepared.request.target)
            assertEquals("Bearer private-secret", prepared.request.headers["Authorization"])
            assertEquals("""{"visible":"private-secret"}""", prepared.request.body?.text)

            val metadata = EndpointResponseMetadata(
                statusCode = 201,
                headers = mapOf("Set-Cookie" to listOf("session=secret")),
                durationMillis = 25,
                receivedAtEpochMillis = 1_700_000_000_000
            )
            val historyEntry = EndpointRequestWorkflow.historyEntry(
                projectRoot = projectRoot,
                endpoint = endpoint,
                environmentName = "dev",
                metadata = metadata
            ).getOrThrow()

            assertEquals(201, historyEntry.statusCode)
            assertEquals(endpoint.request.requestRange.start, historyEntry.requestStartOffset)
            assertFalse(historyEntry.toString().contains("private-secret"))
            assertFalse(historyEntry.toString().contains("session=secret"))
        } finally {
            projectRoot.toFile().deleteRecursively()
        }
    }
}
