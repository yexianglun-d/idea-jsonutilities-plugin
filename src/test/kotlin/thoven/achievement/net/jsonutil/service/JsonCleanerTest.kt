package thoven.achievement.net.jsonutil.service

import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals

class JsonCleanerTest {

    @Test
    fun `clean should preserve comment markers inside strings`() {
        val dirtyJson = """
            log prefix {
              'url': 'https://example.com/api//keep',
              'note': '/* keep this */',
              'items': [1, 2,],
              // remove this comment
              'active': true,
            } log suffix
        """.trimIndent()

        val cleaned = JsonCleaner.clean(dirtyJson).getOrThrow()
        val json = JsonParser.parseString(cleaned).asJsonObject

        assertEquals("https://example.com/api//keep", json.get("url").asString)
        assertEquals("/* keep this */", json.get("note").asString)
        assertEquals(2, json.getAsJsonArray("items").size())
        assertEquals(true, json.get("active").asBoolean)
    }
}
