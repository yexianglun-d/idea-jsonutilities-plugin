package thoven.achievement.net.jsonutil.service

import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FormatConverterTest {

    @Test
    fun `properties to json should restore null arrays and numbers`() {
        val properties = """
            user.name=Alice
            user.tags[0]=dev
            user.tags[1]=ops
            user.deleted=null
            user.age=18
        """.trimIndent()

        val json = FormatConverter.propertiesToJson(properties).getOrThrow()
        val user = JsonParser.parseString(json).asJsonObject.getAsJsonObject("user")

        assertEquals("Alice", user.get("name").asString)
        assertEquals("ops", user.getAsJsonArray("tags")[1].asString)
        assertTrue(user.get("deleted").isJsonNull)
        assertEquals(18, user.get("age").asInt)
    }

    @Test
    fun `json to properties should flatten arrays and null values`() {
        val json = """
            {
              "user": {
                "name": "Alice",
                "tags": ["dev", "ops"],
                "deleted": null
              }
            }
        """.trimIndent()

        val properties = FormatConverter.jsonToProperties(json).getOrThrow()

        assertTrue(properties.contains("user.name=Alice"))
        assertTrue(properties.contains("user.tags[0]=dev"))
        assertTrue(properties.contains("user.deleted=null"))
    }
}
