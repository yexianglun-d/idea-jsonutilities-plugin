package thoven.achievement.net.jsonutil.endpoint

import com.intellij.openapi.editor.impl.DocumentImpl
import com.intellij.openapi.util.TextRange
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EndpointWriteBackTest {

    @Test
    fun `can write only when source range still matches snapshot`() {
        val source = "POST /users\n\n{\"name\":\"Alice\"}"
        val document = DocumentImpl(source)
        val bodyStart = source.indexOf("{\"name\"")
        val target = EndpointWriteTarget(
            document = document,
            range = TextRange(bodyStart, source.length),
            expectedText = "{\"name\":\"Alice\"}",
            label = "请求体"
        )

        assertTrue(EndpointWriteBack.canWrite(target))

        document.replaceString(bodyStart, source.length, "{\"name\":\"Bob\"}")

        assertFalse(EndpointWriteBack.canWrite(target))
    }

    @Test
    fun `can write rejects a range outside the document`() {
        val document = DocumentImpl("{}")
        val target = EndpointWriteTarget(
            document = document,
            range = TextRange(0, 3),
            expectedText = "{}",
            label = "响应体"
        )

        assertFalse(EndpointWriteBack.canWrite(target))
    }
}
