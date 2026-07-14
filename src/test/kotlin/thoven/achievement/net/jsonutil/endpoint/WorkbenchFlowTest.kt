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

    @Test
    fun `controller request resolves environment and records typed source identity`() {
        val projectRoot = Files.createTempDirectory("jsonutils-controller-flow")
        try {
            val sourceFile = projectRoot.resolve("src/main/java/com/example/UserController.java")
            Files.createDirectories(sourceFile.parent)
            sourceFile.writeText("class UserController {}")
            projectRoot.resolve("http-client.private.env.json").writeText(
                """{"dev":{"baseUrl":"http://localhost:8080","token":"private-token"}}"""
            )
            val source = EndpointSourceSnapshot(
                kind = EndpointSourceKind.SPRING_CONTROLLER,
                sourceFilePath = sourceFile.toRealPath().toString(),
                moduleName = "app",
                controllerClassName = "com.example.UserController",
                controllerMethodKey = "find(java.lang.String)",
                controllerMappingKey = "GET /users/{id}"
            )
            val endpoint = RequestDraft(
                method = "GET",
                url = "{{baseUrl}}/users/{id}",
                parameters = listOf(
                    RequestParameterDraft(RequestParameterLocation.PATH, "id", "1")
                ),
                headers = listOf(RequestHeaderDraft("Authorization", "Bearer {{token}}")),
                source = source
            ).toEndpoint().getOrThrow()

            val prepared = EndpointRequestWorkflow.prepare(
                projectRoot = projectRoot,
                endpoint = endpoint,
                environmentName = "dev",
                visibleBodyText = null
            ).getOrThrow()
            val historyEntry = EndpointRequestWorkflow.historyEntry(
                projectRoot = projectRoot,
                endpoint = endpoint,
                environmentName = "dev",
                metadata = EndpointResponseMetadata(200, emptyMap(), 12, 1_700_000_000_000)
            ).getOrThrow()

            assertEquals("http://localhost:8080/users/1", prepared.request.target)
            assertEquals(EndpointSourceKind.SPRING_CONTROLLER.name, historyEntry.sourceKind)
            assertEquals("app", historyEntry.moduleName)
            assertEquals("com.example.UserController", historyEntry.controllerClassName)
            assertEquals("find(java.lang.String)", historyEntry.controllerMethodKey)
            assertEquals("GET /users/{id}", historyEntry.controllerMappingKey)
            assertFalse(historyEntry.toString().contains("private-token"))
            assertFalse(historyEntry.toString().contains("localhost:8080"))
        } finally {
            projectRoot.toFile().deleteRecursively()
        }
    }
}
