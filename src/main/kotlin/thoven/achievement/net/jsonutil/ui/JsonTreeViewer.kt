package thoven.achievement.net.jsonutil.ui

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.treeStructure.Tree
import java.awt.BorderLayout
import javax.swing.JPanel
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

/**
 * JSON 树形视图组件
 */
class JsonTreeViewer : JPanel(BorderLayout()) {

    private val tree: Tree
    private val treeModel: DefaultTreeModel
    private val rootNode: DefaultMutableTreeNode

    init {
        rootNode = DefaultMutableTreeNode("JSON")
        treeModel = DefaultTreeModel(rootNode)
        tree = Tree(treeModel)
        tree.isRootVisible = true
        tree.showsRootHandles = true

        add(JBScrollPane(tree), BorderLayout.CENTER)
    }

    /**
     * 显示 JSON 内容
     */
    fun displayJson(json: String) {
        try {
            val jsonElement = JsonParser.parseString(json)
            rootNode.removeAllChildren()
            rootNode.userObject = formatLabel("root", jsonElement)
            populateChildren(rootNode, jsonElement)

            treeModel.reload()
            expandAll()
        } catch (e: Exception) {
            rootNode.removeAllChildren()
            rootNode.userObject = "错误: ${e.message}"
            treeModel.reload()
        }
    }

    /**
     * 清空树形视图
     */
    fun clear() {
        rootNode.removeAllChildren()
        rootNode.userObject = "JSON"
        treeModel.reload()
    }

    fun expandAll() {
        var row = 0
        while (row < tree.rowCount) {
            tree.expandRow(row)
            row++
        }
    }

    fun collapseAll() {
        for (row in tree.rowCount - 1 downTo 1) {
            tree.collapseRow(row)
        }
        if (tree.rowCount > 0) {
            tree.expandRow(0)
        }
    }

    /**
     * 递归构建树节点
     */
    private fun populateChildren(parentNode: DefaultMutableTreeNode, element: JsonElement) {
        when {
            element.isJsonObject -> {
                element.asJsonObject.entrySet().forEach { (key, value) ->
                    val childNode = DefaultMutableTreeNode(formatLabel(key, value))
                    parentNode.add(childNode)
                    populateChildren(childNode, value)
                }
            }

            element.isJsonArray -> {
                element.asJsonArray.forEachIndexed { index, item ->
                    val childNode = DefaultMutableTreeNode(formatLabel("[$index]", item))
                    parentNode.add(childNode)
                    populateChildren(childNode, item)
                }
            }
        }
    }

    private fun formatLabel(key: String, element: JsonElement): String {
        return when {
            element.isJsonObject -> "$key (object)"
            element.isJsonArray -> "$key (array, size=${element.asJsonArray.size()})"
            element.isJsonPrimitive -> {
                val primitive = element.asJsonPrimitive
                when {
                    primitive.isString -> "$key (string): \"${primitive.asString}\""
                    primitive.isNumber -> "$key (number): ${primitive.asString}"
                    primitive.isBoolean -> "$key (boolean): ${primitive.asBoolean}"
                    else -> "$key: ${primitive}"
                }
            }

            element.isJsonNull -> "$key (null): null"
            else -> key
        }
    }
}
