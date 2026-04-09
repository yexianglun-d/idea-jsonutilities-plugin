package thoven.achievement.net.jsonutil.service

import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SqlConverterTest {

    @Test
    fun `insert to json should support multi row null and embedded json`() {
        val sql = """
            INSERT INTO users (id, name, profile, note) VALUES
            (1, 'Alice', '{"level":1,"tags":["a","b"]}', NULL),
            (2, 'Bob, Jr.', '{"level":2}', 'ready');
        """.trimIndent()

        val json = SqlConverter.insertToJson(sql).getOrThrow()
        val rows = JsonParser.parseString(json).asJsonArray

        assertEquals(2, rows.size())
        assertEquals("Bob, Jr.", rows[1].asJsonObject.get("name").asString)
        assertTrue(rows[0].asJsonObject.get("note").isJsonNull)
        assertEquals(1, rows[0].asJsonObject.getAsJsonObject("profile").get("level").asInt)
        assertEquals("b", rows[0].asJsonObject.getAsJsonObject("profile").getAsJsonArray("tags")[1].asString)
    }

    @Test
    fun `json to insert should write null literal instead of quoted null`() {
        val json = """{"id":1,"name":"Alice","deleted":null}"""

        val sql = SqlConverter.jsonToInsert(json, "users").getOrThrow()

        assertTrue(sql.contains("NULL"))
        assertFalse(sql.contains("'null'"))
    }
}
