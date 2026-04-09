package thoven.achievement.net.jsonutil.settings

import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.util.ui.FormBuilder
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.SpinnerNumberModel

class JsonUtilsConfigurable : SearchableConfigurable {

    private var panel: JPanel? = null
    private var indentSpinner: JSpinner? = null

    override fun getId(): String = "preferences.jsonutils"

    override fun getDisplayName(): String = "JSON Utilities"

    override fun createComponent(): JComponent {
        if (panel == null) {
            indentSpinner = JSpinner(
                SpinnerNumberModel(
                    JsonUtilsSettings.currentIndentSize(),
                    JsonUtilsSettings.MIN_INDENT_SIZE,
                    JsonUtilsSettings.MAX_INDENT_SIZE,
                    1
                )
            )

            panel = FormBuilder.createFormBuilder()
                .addLabeledComponent("JSON 缩进空格数:", indentSpinner!!)
                .addComponentFillVertically(JPanel(), 0)
                .panel
        }

        return panel!!
    }

    override fun isModified(): Boolean {
        val currentValue = (indentSpinner?.value as? Int) ?: JsonUtilsSettings.currentIndentSize()
        return currentValue != JsonUtilsSettings.currentIndentSize()
    }

    override fun apply() {
        JsonUtilsSettings.getInstance().indentSize =
            (indentSpinner?.value as? Int) ?: JsonUtilsSettings.DEFAULT_INDENT_SIZE
    }

    override fun reset() {
        indentSpinner?.value = JsonUtilsSettings.currentIndentSize()
    }

    override fun disposeUIResources() {
        panel = null
        indentSpinner = null
    }
}
