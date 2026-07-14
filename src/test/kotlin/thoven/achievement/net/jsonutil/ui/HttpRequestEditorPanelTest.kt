package thoven.achievement.net.jsonutil.ui

import com.intellij.ui.components.JBTextArea
import org.junit.jupiter.api.Test
import thoven.achievement.net.jsonutil.endpoint.RequestDraft
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterLocation
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpRequestEditorPanelTest {

    @Test
    fun `editor round trips draft and tracks body changes only in request mode`() {
        lateinit var panel: HttpRequestEditorPanel
        lateinit var bodyArea: JBTextArea
        val draft = RequestDraft(
            method = "POST",
            url = "http://localhost:8080/users/{id}",
            parameters = listOf(
                RequestParameterDraft(RequestParameterLocation.PATH, "id", "42"),
                RequestParameterDraft(RequestParameterLocation.QUERY, "verbose", "true")
            ),
            headers = listOf(RequestHeaderDraft("Content-Type", "application/json")),
            body = "{\"name\":\"demo\"}"
        )

        SwingUtilities.invokeAndWait {
            bodyArea = JBTextArea()
            panel = HttpRequestEditorPanel(bodyArea)
            panel.loadDraft(draft)
            assertEquals(draft, panel.currentDraft())
            assertFalse(panel.isDirty())

            bodyArea.text = "{\"name\":\"changed\"}"
            assertTrue(panel.isDirty())
            assertEquals("{\"name\":\"changed\"}", panel.currentDraft()?.body)

            panel.showRawText("response")
            assertFalse(panel.isRequestMode())
            assertFalse(panel.isDirty())
        }
    }
}
