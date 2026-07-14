package thoven.achievement.net.jsonutil.endpoint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RequestDraftTest {

    @Test
    fun `draft builds endpoint with encoded path query headers and body`() {
        val source = EndpointSourceSnapshot(
            kind = EndpointSourceKind.SPRING_CONTROLLER,
            sourceFilePath = "/project/src/main/java/com/example/UserController.java",
            moduleName = "app",
            controllerClassName = "com.example.UserController",
            controllerMethodKey = "find(java.lang.String)",
            controllerMappingKey = "GET /users/{id}"
        )
        val draft = RequestDraft(
            method = "GET",
            url = "{{baseUrl}}/users/{id}",
            parameters = listOf(
                RequestParameterDraft(RequestParameterLocation.PATH, "id", "A B"),
                RequestParameterDraft(RequestParameterLocation.QUERY, "keyword", "{{keyword}}"),
                RequestParameterDraft(RequestParameterLocation.QUERY, "ignored", "value", enabled = false)
            ),
            headers = listOf(
                RequestHeaderDraft("Accept", "application/json"),
                RequestHeaderDraft("X-Ignored", "secret", enabled = false)
            ),
            body = """{"name":"demo"}""",
            source = source
        )

        val endpoint = draft.toEndpoint().getOrThrow()

        assertEquals("GET", endpoint.request.method)
        assertEquals("{{baseUrl}}/users/A%20B?keyword={{keyword}}", endpoint.request.target)
        assertEquals(linkedMapOf("Accept" to "application/json"), endpoint.request.headers)
        assertEquals("""{"name":"demo"}""", endpoint.request.body?.text)
        assertEquals(source, endpoint.source)
    }

    @Test
    fun `draft rejects ambiguous request method and duplicate headers`() {
        val ambiguous = RequestDraft(method = "ANY", url = "http://localhost:8080/users")
        val duplicateHeaders = RequestDraft(
            method = "GET",
            url = "http://localhost:8080/users",
            headers = listOf(
                RequestHeaderDraft("Accept", "application/json"),
                RequestHeaderDraft("accept", "text/plain")
            )
        )

        val methodError = assertFailsWith<IllegalArgumentException> {
            ambiguous.toEndpoint().getOrThrow()
        }
        val headerError = assertFailsWith<IllegalArgumentException> {
            duplicateHeaders.toEndpoint().getOrThrow()
        }

        assertTrue(methodError.message.orEmpty().contains("HTTP Method"))
        assertTrue(headerError.message.orEmpty().contains("重复请求头"))
    }

    @Test
    fun `endpoint converts to editable draft without losing source`() {
        val source = EndpointSourceSnapshot.httpFile("/project/users.http", 10)
        val endpoint = HttpEndpointSnapshot(
            request = HttpRequestSnapshot(
                method = "POST",
                target = "http://localhost:8080/users?page=1&keyword=a%20b",
                headers = linkedMapOf("Content-Type" to "application/json"),
                body = EndpointPayloadSnapshot(PayloadKind.REQUEST, "{}", null),
                requestRange = SourceRange(10, 80)
            ),
            sourceFilePath = source.sourceFilePath,
            source = source
        )

        val draft = RequestDraft.fromEndpoint(endpoint)

        assertEquals("http://localhost:8080/users", draft.url)
        assertEquals(
            listOf(
                RequestParameterDraft(RequestParameterLocation.QUERY, "page", "1"),
                RequestParameterDraft(RequestParameterLocation.QUERY, "keyword", "a b")
            ),
            draft.parameters
        )
        assertEquals(source, draft.source)
        assertEquals("{}", draft.body)
    }
}
