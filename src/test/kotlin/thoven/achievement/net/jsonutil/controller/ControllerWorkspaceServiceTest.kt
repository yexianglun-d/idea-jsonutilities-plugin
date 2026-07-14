package thoven.achievement.net.jsonutil.controller

import org.junit.jupiter.api.Test
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ControllerWorkspaceServiceTest {

    @Test
    fun `collections are deduplicated and removable without request content`() {
        val service = ControllerWorkspaceService()
        val first = reference("app", "com.example.UserController")

        assertTrue(service.addController(first))
        assertFalse(service.addController(first.copy(sourceFilePath = "/moved/UserController.java")))
        assertEquals(listOf(first), service.controllers())

        assertTrue(service.removeController(first.key))
        assertTrue(service.controllers().isEmpty())
    }

    @Test
    fun `workspace state keeps base url headers and controller references`() {
        val service = ControllerWorkspaceService()
        service.setBaseUrl("http://localhost:9090/api")
        service.replaceDefaultHeaders(
            listOf(
                RequestHeaderDraft("X-Tenant", "demo"),
                RequestHeaderDraft("Authorization", "Bearer {{token}}")
            )
        ).getOrThrow()
        service.addController(reference("users", "com.example.UserController"))

        val restored = ControllerWorkspaceService()
        restored.loadState(service.state)

        assertEquals("http://localhost:9090/api", restored.baseUrl())
        assertEquals(2, restored.defaultHeaders().size)
        assertEquals("com.example.UserController", restored.controllers().single().classQualifiedName)
    }

    @Test
    fun `literal sensitive headers are rejected before persistence`() {
        val service = ControllerWorkspaceService()

        val authorization = service.replaceDefaultHeaders(
            listOf(RequestHeaderDraft("Authorization", "Bearer real-token"))
        )
        val cookie = service.replaceDefaultHeaders(
            listOf(RequestHeaderDraft("Cookie", "session=plain-cookie"))
        )
        val apiKey = service.replaceDefaultHeaders(
            listOf(RequestHeaderDraft("X-API-Key", "plain-key"))
        )

        assertTrue(authorization.isFailure)
        assertTrue(cookie.isFailure)
        assertTrue(apiKey.isFailure)
        assertTrue(service.defaultHeaders().isEmpty())
    }

    @Test
    fun `private environment variable templates are accepted for sensitive headers`() {
        val service = ControllerWorkspaceService()

        service.replaceDefaultHeaders(
            listOf(
                RequestHeaderDraft("Authorization", "Bearer {{access_token}}"),
                RequestHeaderDraft("Cookie", "session={{session_cookie}}"),
                RequestHeaderDraft("Proxy-Authorization", "Basic {{proxy_auth}}"),
                RequestHeaderDraft("X-API-Key", "{{api_key}}")
            )
        ).getOrThrow()

        assertEquals(4, service.defaultHeaders().size)
    }

    @Test
    fun `loading legacy workspace state drops literal sensitive values`() {
        val service = ControllerWorkspaceService()

        service.loadState(
            ControllerWorkspaceService.State(
                defaultHeaders = mutableListOf(
                    HeaderTemplateState("Authorization", "Bearer legacy-secret"),
                    HeaderTemplateState("X-Tenant", "demo")
                )
            )
        )

        assertEquals(listOf("X-Tenant"), service.defaultHeaders().map { it.name })
    }

    private fun reference(module: String, className: String): ControllerCollectionRef {
        return ControllerCollectionRef(
            moduleName = module,
            classQualifiedName = className,
            sourceFilePath = "/project/$module/${className.substringAfterLast('.')}.java"
        )
    }
}
