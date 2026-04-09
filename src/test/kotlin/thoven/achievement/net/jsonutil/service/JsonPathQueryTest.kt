package thoven.achievement.net.jsonutil.service

import kotlin.test.Test
import kotlin.test.assertTrue

class JsonPathQueryTest {

    @Test
    fun `query should format object result with configured indent`() {
        val json = """
            {
              "store": {
                "book": [
                  { "title": "JSON 指南", "price": 10.5 }
                ]
              }
            }
        """.trimIndent()

        val result = JsonPathQuery.query(json, "$.store.book[0]", 4).getOrThrow()

        assertTrue(result.contains("\"title\": \"JSON 指南\""))
        assertTrue(result.contains("\n    \"title\":"))
    }

    @Test
    fun `query should report not found path clearly`() {
        val json = """{"store":{"book":[]}}"""

        val result = JsonPathQuery.query(json, "$.store.magazine[0]")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("没有找到匹配") == true)
    }
}
