package thoven.achievement.net.jsonutil.endpoint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HttpFileParserTest {

    @Test
    fun `parse selects request at caret and preserves body range`() {
        val source = """
            POST http://localhost:8080/users?page=1
            Content-Type: application/json
            Authorization: Bearer {{token}}

            {"name":"Alice"}
        """.trimIndent()

        val request = HttpFileParser.parse(source, source.indexOf("name")).getOrThrow().request

        assertEquals("POST", request.method)
        assertEquals("http://localhost:8080/users?page=1", request.target)
        assertEquals("application/json", request.headers["Content-Type"])
        assertEquals("Bearer {{token}}", request.headers["Authorization"])
        assertEquals("{\"name\":\"Alice\"}", request.body?.text)
        assertEquals(source.indexOf("{\"name\""), request.body?.range?.start)
        assertEquals(source.lastIndexOf("}") + 1, request.body?.range?.end)
    }

    @Test
    fun `parse creates typed http file source`() {
        val sourceFile = "/project/users.http"

        val endpoint = HttpFileParser.parse("GET http://localhost/users", 0, sourceFile).getOrThrow()

        assertEquals(EndpointSourceKind.HTTP_FILE, endpoint.source?.kind)
        assertEquals(sourceFile, endpoint.source?.sourceFilePath)
        assertEquals(0, endpoint.source?.requestStartOffset)
    }

    @Test
    fun `parse selects the request containing the caret after separator`() {
        val source = """
            GET http://localhost:8080/health

            ### create user
            POST http://localhost:8080/users
            Content-Type: application/json

            {"name":"Bob"}
        """.trimIndent()

        val snapshot = HttpFileParser.parse(source, source.indexOf("Bob")).getOrThrow()

        assertEquals("POST", snapshot.request.method)
        assertEquals("http://localhost:8080/users", snapshot.request.target)
    }

    @Test
    fun `parse preserves header values containing colons and variables`() {
        val source = """
            # request comment
            GET {{host}}/users?sort=id
            X-Trace: trace:with:colons
            X-Token: {{${'$'}random.uuid}}
        """.trimIndent()

        val request = HttpFileParser.parse(source, source.indexOf("users")).getOrThrow().request

        assertEquals("GET", request.method)
        assertEquals("{{host}}/users?sort=id", request.target)
        assertEquals("trace:with:colons", request.headers["X-Trace"])
        assertEquals("{{${'$'}random.uuid}}", request.headers["X-Token"])
        assertTrue(request.body == null)
    }

    @Test
    fun `parse rejects malformed request`() {
        val error = assertFailsWith<IllegalArgumentException> {
            HttpFileParser.parse("not an http request", 0).getOrThrow()
        }

        assertTrue(error.message.orEmpty().contains("HTTP 请求"))
    }
}
