package thoven.achievement.net.jsonutil.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JsonToJavaConverterTest {

    @Test
    fun `convert should generate compilable nested classes without duplicates`() {
        val json = """
            {
              "name": "Alice",
              "address": {
                "city": "Hangzhou"
              },
              "children": [
                { "id": 1, "nickname": "A" }
              ]
            }
        """.trimIndent()

        val javaCode = JsonToJavaConverter.convert(json, "UserProfile").getOrThrow()

        assertTrue(javaCode.contains("import java.util.List;"))
        assertTrue(javaCode.contains("public class UserProfile implements Serializable"))
        assertTrue(javaCode.contains("private List<ChildrenItem> children;"))
        assertTrue(javaCode.contains("public static class Address"))
        assertEquals(1, Regex("public static class ChildrenItem").findAll(javaCode).count())
    }
}
