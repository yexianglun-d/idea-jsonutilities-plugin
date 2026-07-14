package thoven.achievement.net.jsonutil.endpoint

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EndpointContextFormatterTest {

    @Test
    fun `response details include metadata and hide sensitive headers`() {
        val context = EndpointContext(
            endpoint = HttpEndpointSnapshot(
                request = HttpRequestSnapshot(
                    method = "GET",
                    target = "https://example.com/users",
                    headers = linkedMapOf(),
                    body = null,
                    requestRange = SourceRange(0, 10)
                )
            ),
            response = EndpointPayloadSnapshot(PayloadKind.RESPONSE, "{}", null),
            activePayload = PayloadKind.RESPONSE,
            responseMetadata = EndpointResponseMetadata(
                statusCode = 200,
                headers = mapOf(
                    "Content-Type" to listOf("application/json"),
                    "Set-Cookie" to listOf("session=secret")
                ),
                durationMillis = 18,
                receivedAtEpochMillis = 1_700_000_000_000
            )
        )

        val details = EndpointContextFormatter.responseDetails(context)

        assertTrue(details.contains("HTTP 200"))
        assertTrue(details.contains("耗时: 18 ms"))
        assertTrue(details.contains("Content-Type: application/json"))
        assertTrue(details.contains("Set-Cookie: （已隐藏）"))
        assertFalse(details.contains("session=secret"))
    }
}
