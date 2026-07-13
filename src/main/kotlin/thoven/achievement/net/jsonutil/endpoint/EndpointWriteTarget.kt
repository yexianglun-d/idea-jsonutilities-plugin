package thoven.achievement.net.jsonutil.endpoint

import com.intellij.openapi.editor.Document
import com.intellij.openapi.util.TextRange

/**
 * 可写回的数据源范围。
 */
data class EndpointWriteTarget(
    val document: Document,
    val range: TextRange,
    val expectedText: String,
    val label: String
)
