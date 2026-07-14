package thoven.achievement.net.jsonutil.endpoint

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HttpRequestExecutorTest {

    @Test
    fun `execute sends request and captures response metadata`() {
        val receivedMethod = AtomicReference<String>()
        val receivedHeader = AtomicReference<String>()
        val receivedBody = AtomicReference<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/users") { exchange ->
            receivedMethod.set(exchange.requestMethod)
            receivedHeader.set(exchange.requestHeaders.getFirst("X-Test-Request"))
            receivedBody.set(exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).use { it.readText() })

            val responseBody = "{\"ok\":true}".toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=UTF-8")
            exchange.responseHeaders.add("X-Test-Response", "captured")
            exchange.sendResponseHeaders(201, responseBody.size.toLong())
            exchange.responseBody.use { it.write(responseBody) }
        }
        server.start()

        try {
            val body = EndpointPayloadSnapshot(
                kind = PayloadKind.REQUEST,
                text = "{\"name\":\"Alice\"}",
                range = null
            )
            val request = HttpRequestSnapshot(
                method = "POST",
                target = "http://127.0.0.1:${server.address.port}/users",
                headers = linkedMapOf(
                    "Content-Type" to "application/json",
                    "X-Test-Request" to "sent"
                ),
                body = body,
                requestRange = SourceRange(0, 0)
            )

            val executed = HttpRequestExecutor.execute(request).getOrThrow()

            assertEquals("POST", receivedMethod.get())
            assertEquals("sent", receivedHeader.get())
            assertEquals(body.text, receivedBody.get())
            assertEquals(201, executed.metadata.statusCode)
            assertEquals("{\"ok\":true}", executed.body)
            assertTrue(executed.metadata.durationMillis >= 0)
            assertEquals(
                listOf("captured"),
                executed.metadata.headers.entries
                    .first { it.key.equals("X-Test-Response", ignoreCase = true) }
                    .value
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `execute rejects unresolved variables before sending`() {
        val request = HttpRequestSnapshot(
            method = "GET",
            target = "http://{{host}}/users",
            headers = linkedMapOf("Authorization" to "Bearer {{token}}"),
            body = null,
            requestRange = SourceRange(0, 0)
        )

        val result = HttpRequestExecutor.execute(request)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("未解析变量"))
    }
}
