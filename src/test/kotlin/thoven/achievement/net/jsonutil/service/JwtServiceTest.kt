package thoven.achievement.net.jsonutil.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JwtServiceTest {

    @Test
    fun `generate and verify should work with short secret`() {
        val payload = """{"sub":"user-1","roles":["admin"],"active":true}"""

        val token = JwtService.generateFromJson(payload, "short-secret", 5).getOrThrow()
        val verified = JwtService.verify(token, "short-secret").getOrThrow()

        assertEquals(3, token.split('.').size)
        assertTrue(verified.contains("JWT 验证成功"))
        assertTrue(verified.contains("\"sub\": \"user-1\""))
    }
}
