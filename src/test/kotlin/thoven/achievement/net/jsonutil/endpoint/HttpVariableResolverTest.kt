package thoven.achievement.net.jsonutil.endpoint

import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HttpVariableResolverTest {

    @Test
    fun `resolve replaces url headers and body without mutating source`() {
        val request = HttpRequestSnapshot(
            method = "POST",
            target = "https://{{client.host}}/users/{{id}}",
            headers = linkedMapOf(
                "Authorization" to "Bearer {{token}}",
                "X-Enabled" to "{{enabled}}"
            ),
            body = EndpointPayloadSnapshot(
                kind = PayloadKind.REQUEST,
                text = """{"enabled":{{enabled}},"empty":{{empty}},"config":{{config}},"items":{{items}}}""",
                range = SourceRange(100, 180)
            ),
            requestRange = SourceRange(0, 180)
        )
        val variables = JsonParser.parseString(
            """
            {
              "client": {"host": "api.example.com"},
              "id": 42,
              "token": "secret",
              "enabled": true,
              "empty": null,
              "config": {"mode": "fast"},
              "items": [1, 2]
            }
            """.trimIndent()
        ).asJsonObject

        val resolved = HttpVariableResolver.resolve(request, variables).getOrThrow()

        assertEquals("https://api.example.com/users/42", resolved.target)
        assertEquals("Bearer secret", resolved.headers["Authorization"])
        assertEquals("true", resolved.headers["X-Enabled"])
        assertEquals(
            """{"enabled":true,"empty":null,"config":{"mode":"fast"},"items":[1,2]}""",
            resolved.body?.text
        )
        assertEquals("https://{{client.host}}/users/{{id}}", request.target)
        assertEquals("Bearer {{token}}", request.headers["Authorization"])
        assertEquals(SourceRange(100, 180), resolved.body?.range)
    }

    @Test
    fun `resolve reports every missing variable once`() {
        val request = HttpRequestSnapshot(
            method = "POST",
            target = "https://{{host}}/users",
            headers = linkedMapOf("Authorization" to "Bearer {{token}}"),
            body = EndpointPayloadSnapshot(
                kind = PayloadKind.REQUEST,
                text = """{"host":"{{host}}","generated":"{{${'$'}random.uuid}}"}""",
                range = null
            ),
            requestRange = SourceRange(0, 10)
        )

        val result = HttpVariableResolver.resolve(request, JsonParser.parseString("{}").asJsonObject)
        val message = result.exceptionOrNull()?.message.orEmpty()

        assertTrue(result.isFailure)
        assertTrue(message.contains("host"))
        assertTrue(message.contains("token"))
        assertTrue(message.contains("${'$'}random.uuid"))
        assertEquals(1, Regex("\\bhost\\b").findAll(message).count())
    }
}
