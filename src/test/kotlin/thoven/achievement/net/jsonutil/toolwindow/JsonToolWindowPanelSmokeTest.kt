package thoven.achievement.net.jsonutil.toolwindow

import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase5
import org.junit.jupiter.api.Test
import kotlin.test.assertNotNull

class JsonToolWindowPanelSmokeTest : LightJavaCodeInsightFixtureTestCase5() {

    override fun getRelativePath(): String = ""

    override fun getTestDataPath(): String = System.getProperty("java.io.tmpdir")

    @Test
    fun testToolWindowPanelCanBeCreatedWithJavaPluginEnabled() {
        val panel = JsonToolWindowPanel(fixture.project)
        try {
            assertNotNull(panel)
        } finally {
            Disposer.dispose(panel)
        }
    }
}
