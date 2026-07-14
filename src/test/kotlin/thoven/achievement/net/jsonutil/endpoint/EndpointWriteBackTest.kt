package thoven.achievement.net.jsonutil.endpoint

import com.intellij.openapi.editor.Document
import com.intellij.openapi.util.TextRange
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EndpointWriteBackTest {

    @Test
    fun `can write only when source range still matches snapshot`() {
        val source = "POST /users\n\n{\"name\":\"Alice\"}"
        var currentText = source
        val document = testDocument { currentText }
        val bodyStart = source.indexOf("{\"name\"")
        val target = EndpointWriteTarget(
            document = document,
            range = TextRange(bodyStart, source.length),
            expectedText = "{\"name\":\"Alice\"}",
            label = "请求体"
        )

        assertTrue(EndpointWriteBack.canWrite(target))

        currentText = source.replace("Alice", "Bob")

        assertFalse(EndpointWriteBack.canWrite(target))
    }

    @Test
    fun `can write rejects a range outside the document`() {
        val document = testDocument { "{}" }
        val target = EndpointWriteTarget(
            document = document,
            range = TextRange(0, 3),
            expectedText = "{}",
            label = "响应体"
        )

        assertFalse(EndpointWriteBack.canWrite(target))
    }

    private fun testDocument(textProvider: () -> String): Document {
        return Proxy.newProxyInstance(
            Document::class.java.classLoader,
            arrayOf(Document::class.java)
        ) { _, method, arguments ->
            when (method.name) {
                "getTextLength" -> textProvider().length
                "getText" -> {
                    val range = arguments?.singleOrNull() as? TextRange
                        ?: throw UnsupportedOperationException("测试仅支持按范围读取文档")
                    textProvider().substring(range.startOffset, range.endOffset)
                }
                else -> throw UnsupportedOperationException("测试未实现 Document.${method.name}")
            }
        } as Document
    }
}
