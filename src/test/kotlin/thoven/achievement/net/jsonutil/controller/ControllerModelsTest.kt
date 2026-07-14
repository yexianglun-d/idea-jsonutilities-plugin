package thoven.achievement.net.jsonutil.controller

import org.junit.jupiter.api.Test
import thoven.achievement.net.jsonutil.endpoint.EndpointSourceKind
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterLocation
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ControllerModelsTest {

    @Test
    fun `controller endpoint becomes editable executable draft`() {
        val descriptor = descriptor(method = "POST")

        val draft = descriptor.toDraft(
            baseUrl = "http://localhost:8080/",
            defaultHeaders = listOf(
                RequestHeaderDraft("Content-Type", "application/problem+json"),
                RequestHeaderDraft("X-Tenant", "{{tenant}}")
            )
        )
        val endpoint = draft.toEndpoint().getOrThrow()

        assertEquals("http://localhost:8080/users/42?verbose=true", endpoint.request.target)
        assertEquals("application/problem+json", endpoint.request.headers["Content-Type"])
        assertEquals("{{tenant}}", endpoint.request.headers["X-Tenant"])
        assertEquals(EndpointSourceKind.SPRING_CONTROLLER, endpoint.source?.kind)
        assertEquals("com.example.UserController", endpoint.source?.controllerClassName)
    }

    @Test
    fun `request mapping without method must be selected before send`() {
        val result = descriptor(method = "ANY").toDraft("http://localhost:8080", emptyList()).toEndpoint()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("HTTP Method"))
    }

    private fun descriptor(method: String): SpringEndpointDescriptor {
        val controller = ControllerCollectionRef(
            moduleName = "app",
            classQualifiedName = "com.example.UserController",
            sourceFilePath = "/project/src/main/java/com/example/UserController.java"
        )
        return SpringEndpointDescriptor(
            methodName = "find",
            methodKey = "find(java.lang.String)",
            mappingKey = "$method /users/{id}",
            httpMethod = method,
            path = "/users/{id}",
            requestTemplate = SpringRequestTemplate(
                parameters = listOf(
                    RequestParameterDraft(RequestParameterLocation.PATH, "id", "42"),
                    RequestParameterDraft(RequestParameterLocation.QUERY, "verbose", "true")
                ),
                headers = listOf(RequestHeaderDraft("Content-Type", "application/json")),
                body = "{\"name\":\"string\"}"
            ),
            controller = controller
        )
    }
}
