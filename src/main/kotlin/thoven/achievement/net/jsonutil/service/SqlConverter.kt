package thoven.achievement.net.jsonutil.service

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * JSON ⇌ SQL 转换服务
 */
object SqlConverter {

    private val gson = GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .disableHtmlEscaping()
        .create()

    /**
     * JSON 转 SQL INSERT 语句
     */
    fun jsonToInsert(json: String, tableName: String = "table_name"): Result<String> {
        return try {
            val jsonElement = JsonParser.parseString(json)

            val result = when {
                jsonElement.isJsonObject -> generateInsertFromObject(jsonElement.asJsonObject, tableName)
                jsonElement.isJsonArray -> generateInsertFromArray(jsonElement.asJsonArray, tableName)
                else -> return Result.failure(IllegalArgumentException("JSON 必须是对象或对象数组，才能生成 INSERT"))
            }

            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * JSON 转 CREATE TABLE 语句
     */
    fun jsonToCreateTable(json: String, tableName: String = "table_name"): Result<String> {
        return try {
            val jsonElement = JsonParser.parseString(json)

            if (!jsonElement.isJsonObject) {
                return Result.failure(IllegalArgumentException("JSON 必须是对象结构，才能生成 CREATE TABLE"))
            }

            val columns = jsonElement.asJsonObject.entrySet().map { (key, value) ->
                "    ${sanitizeColumnName(key)} ${inferSqlType(value)}"
            }

            val sql = buildString {
                appendLine("CREATE TABLE $tableName (")
                appendLine(columns.joinToString(",\n"))
                appendLine(");")
            }

            Result.success(sql)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * SQL INSERT 转 JSON
     */
    fun insertToJson(sql: String, indent: Int = 2): Result<String> {
        return try {
            val rows = parseInsertStatements(sql)
            if (rows.isEmpty()) {
                return Result.failure(IllegalArgumentException("没有解析到有效的 INSERT 语句"))
            }

            val json = when (rows.size) {
                1 -> gson.toJson(rows.first())
                else -> gson.toJson(rows)
            }

            Result.success(JsonFormatter.format(json, indent).getOrDefault(json))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 从单个对象生成 INSERT 语句
     */
    private fun generateInsertFromObject(jsonObject: JsonObject, tableName: String): String {
        val columns = mutableListOf<String>()
        val values = mutableListOf<String>()

        jsonObject.entrySet().forEach { (key, value) ->
            columns.add(sanitizeColumnName(key))
            values.add(formatValue(value))
        }

        return buildString {
            append("INSERT INTO $tableName ")
            append("(${columns.joinToString(", ")}) ")
            append("VALUES ")
            append("(${values.joinToString(", ")});")
        }
    }

    /**
     * 从数组生成多条 INSERT 语句
     */
    private fun generateInsertFromArray(jsonArray: JsonArray, tableName: String): String {
        if (jsonArray.size() == 0) {
            return "-- Empty array, no INSERT statements generated"
        }

        return jsonArray
            .filter { it.isJsonObject }
            .joinToString("\n") { generateInsertFromObject(it.asJsonObject, tableName) }
    }

    /**
     * 推断 SQL 数据类型
     */
    private fun inferSqlType(element: JsonElement): String {
        return when {
            element.isJsonNull -> "VARCHAR(255)"
            element.isJsonPrimitive -> {
                val primitive = element.asJsonPrimitive
                when {
                    primitive.isBoolean -> "BOOLEAN"
                    primitive.isNumber -> {
                        val value = primitive.asString
                        when {
                            value.contains(".") || value.contains("e", ignoreCase = true) -> "DECIMAL(18, 6)"
                            value.toLongOrNull() == null -> "DECIMAL(18, 6)"
                            value.toLong() > Int.MAX_VALUE || value.toLong() < Int.MIN_VALUE -> "BIGINT"
                            else -> "INT"
                        }
                    }

                    else -> if (primitive.asString.length > 255) "TEXT" else "VARCHAR(255)"
                }
            }

            element.isJsonObject -> "JSON"
            element.isJsonArray -> "JSON"
            else -> "VARCHAR(255)"
        }
    }

    /**
     * 格式化值为 SQL 格式
     */
    private fun formatValue(element: JsonElement): String {
        return when {
            element.isJsonNull -> "NULL"
            element.isJsonPrimitive -> {
                val primitive = element.asJsonPrimitive
                when {
                    primitive.isBoolean -> primitive.asBoolean.toString().uppercase()
                    primitive.isNumber -> primitive.asString
                    else -> "'${escapeString(primitive.asString)}'"
                }
            }

            element.isJsonObject || element.isJsonArray -> "'${escapeString(element.toString())}'"
            else -> "NULL"
        }
    }

    /**
     * 转义 SQL 字符串
     */
    private fun escapeString(str: String): String {
        return str.replace("'", "''")
            .replace("\\", "\\\\")
    }

    /**
     * 清理列名
     */
    private fun sanitizeColumnName(name: String): String {
        var result = name.replace(Regex("[^a-zA-Z0-9_]"), "_")

        if (result.isNotEmpty() && result[0].isDigit()) {
            result = "_$result"
        }

        if (isSqlKeyword(result)) {
            result = "`$result`"
        }

        return result
    }

    /**
     * 检查是否是 SQL 关键字
     */
    private fun isSqlKeyword(word: String): Boolean {
        val keywords = setOf(
            "select", "from", "where", "insert", "update", "delete", "create",
            "table", "index", "view", "user", "group", "order", "by", "limit",
            "join", "inner", "outer", "left", "right", "on", "as", "and", "or",
            "not", "null", "is", "in", "exists", "between", "like"
        )
        return keywords.contains(word.lowercase())
    }

    private fun parseInsertStatements(sql: String): List<Map<String, Any?>> {
        val statements = splitStatements(sql)
        return statements.flatMap { parseInsertStatement(it) }
    }

    /**
     * 解析单条 INSERT 语句转为 JSON 行对象。
     */
    private fun parseInsertStatement(sql: String): List<Map<String, Any?>> {
        val statement = sql.trim().removeSuffix(";").trim()
        if (!statement.startsWith("INSERT", ignoreCase = true)) {
            return emptyList()
        }

        val columnsStart = statement.indexOf('(')
        if (columnsStart < 0) {
            return emptyList()
        }

        val columnsEnd = findMatchingParenthesis(statement, columnsStart) ?: return emptyList()
        val columns = splitCommaSeparated(statement.substring(columnsStart + 1, columnsEnd))
            .map { it.trim().trim('`', '"') }

        var valuesIndex = columnsEnd + 1
        while (valuesIndex < statement.length && statement[valuesIndex].isWhitespace()) {
            valuesIndex++
        }

        val valuesKeyword = "VALUES"
        if (!statement.regionMatches(valuesIndex, valuesKeyword, 0, valuesKeyword.length, ignoreCase = true)) {
            return emptyList()
        }
        valuesIndex += valuesKeyword.length

        val rows = mutableListOf<Map<String, Any?>>()
        while (valuesIndex < statement.length) {
            while (valuesIndex < statement.length && (statement[valuesIndex].isWhitespace() || statement[valuesIndex] == ',')) {
                valuesIndex++
            }
            if (valuesIndex >= statement.length || statement[valuesIndex] != '(') {
                break
            }

            val tupleEnd = findMatchingParenthesis(statement, valuesIndex) ?: break
            val values = parseValues(statement.substring(valuesIndex + 1, tupleEnd))
            if (values.size == columns.size) {
                val row = linkedMapOf<String, Any?>()
                columns.forEachIndexed { index, column ->
                    row[column] = values[index]
                }
                rows.add(row)
            }
            valuesIndex = tupleEnd + 1
        }

        return rows
    }

    private fun splitStatements(sql: String): List<String> {
        val statements = mutableListOf<String>()
        val current = StringBuilder()
        var inString = false
        var inBacktick = false
        var index = 0

        while (index < sql.length) {
            val char = sql[index]

            when {
                inString -> {
                    current.append(char)
                    if (char == '\'' && !(index + 1 < sql.length && sql[index + 1] == '\'')) {
                        inString = false
                    } else if (char == '\'' && index + 1 < sql.length && sql[index + 1] == '\'') {
                        current.append(sql[index + 1])
                        index++
                    }
                }

                inBacktick -> {
                    current.append(char)
                    if (char == '`') {
                        inBacktick = false
                    }
                }

                char == '\'' -> {
                    inString = true
                    current.append(char)
                }

                char == '`' -> {
                    inBacktick = true
                    current.append(char)
                }

                char == ';' -> {
                    val statement = current.toString().trim()
                    if (statement.isNotEmpty()) {
                        statements.add(statement)
                    }
                    current.clear()
                }

                else -> current.append(char)
            }

            index++
        }

        val trailing = current.toString().trim()
        if (trailing.isNotEmpty()) {
            statements.add(trailing)
        }

        return statements
    }

    private fun findMatchingParenthesis(text: String, startIndex: Int): Int? {
        var depth = 0
        var inSingleQuote = false
        var inDoubleQuote = false
        var inBacktick = false
        var index = startIndex

        while (index < text.length) {
            val char = text[index]

            when {
                inSingleQuote -> {
                    if (char == '\'' && !(index + 1 < text.length && text[index + 1] == '\'')) {
                        inSingleQuote = false
                    } else if (char == '\'' && index + 1 < text.length && text[index + 1] == '\'') {
                        index++
                    }
                }

                inDoubleQuote -> {
                    if (char == '"' && text.getOrNull(index - 1) != '\\') {
                        inDoubleQuote = false
                    }
                }

                inBacktick -> {
                    if (char == '`') {
                        inBacktick = false
                    }
                }

                else -> {
                    when (char) {
                        '\'' -> inSingleQuote = true
                        '"' -> inDoubleQuote = true
                        '`' -> inBacktick = true
                        '(' -> depth++
                        ')' -> {
                            depth--
                            if (depth == 0) {
                                return index
                            }
                        }
                    }
                }
            }

            index++
        }

        return null
    }

    private fun splitCommaSeparated(text: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var inSingleQuote = false
        var inDoubleQuote = false
        var inBacktick = false
        var depth = 0
        var index = 0

        while (index < text.length) {
            val char = text[index]

            when {
                inSingleQuote -> {
                    current.append(char)
                    if (char == '\'' && !(index + 1 < text.length && text[index + 1] == '\'')) {
                        inSingleQuote = false
                    } else if (char == '\'' && index + 1 < text.length && text[index + 1] == '\'') {
                        current.append(text[index + 1])
                        index++
                    }
                }

                inDoubleQuote -> {
                    current.append(char)
                    if (char == '"' && text.getOrNull(index - 1) != '\\') {
                        inDoubleQuote = false
                    }
                }

                inBacktick -> {
                    current.append(char)
                    if (char == '`') {
                        inBacktick = false
                    }
                }

                else -> {
                    when (char) {
                        '\'' -> {
                            inSingleQuote = true
                            current.append(char)
                        }

                        '"' -> {
                            inDoubleQuote = true
                            current.append(char)
                        }

                        '`' -> {
                            inBacktick = true
                            current.append(char)
                        }

                        '(' -> {
                            depth++
                            current.append(char)
                        }

                        ')' -> {
                            depth--
                            current.append(char)
                        }

                        ',' -> {
                            if (depth == 0) {
                                parts.add(current.toString().trim())
                                current.clear()
                            } else {
                                current.append(char)
                            }
                        }

                        else -> current.append(char)
                    }
                }
            }

            index++
        }

        if (current.isNotEmpty()) {
            parts.add(current.toString().trim())
        }

        return parts
    }

    /**
     * 解析 VALUES 中的值
     */
    private fun parseValues(valuesStr: String): List<Any?> {
        val values = mutableListOf<Any?>()
        val current = StringBuilder()
        var inString = false
        var tokenWasQuoted = false
        var index = 0

        while (index < valuesStr.length) {
            val char = valuesStr[index]

            if (inString) {
                when {
                    char == '\'' && index + 1 < valuesStr.length && valuesStr[index + 1] == '\'' -> {
                        current.append('\'')
                        index++
                    }

                    char == '\'' -> inString = false
                    else -> current.append(char)
                }
                index++
                continue
            }

            when (char) {
                '\'' -> {
                    inString = true
                    tokenWasQuoted = true
                }

                ',' -> {
                    values.add(parseToken(current.toString(), tokenWasQuoted))
                    current.clear()
                    tokenWasQuoted = false
                }

                else -> current.append(char)
            }
            index++
        }

        if (current.isNotEmpty() || tokenWasQuoted) {
            values.add(parseToken(current.toString(), tokenWasQuoted))
        }

        return values
    }

    private fun parseToken(token: String, quoted: Boolean): Any? {
        return if (quoted) {
            val trimmed = token.trim()
            parseEmbeddedJson(trimmed) ?: trimmed
        } else {
            parseValue(token.trim())
        }
    }

    private fun parseEmbeddedJson(token: String): Any? {
        if (!((token.startsWith("{") && token.endsWith("}")) || (token.startsWith("[") && token.endsWith("]")))) {
            return null
        }

        val element = runCatching { JsonParser.parseString(token) }.getOrNull() ?: return null
        return jsonElementToValue(element)
    }

    /**
     * 解析单个值
     */
    private fun parseValue(str: String): Any? {
        return when {
            str.equals("NULL", ignoreCase = true) -> null
            str.equals("TRUE", ignoreCase = true) -> true
            str.equals("FALSE", ignoreCase = true) -> false
            str.toIntOrNull() != null -> str.toInt()
            str.toLongOrNull() != null -> str.toLong()
            str.toDoubleOrNull() != null -> str.toDouble()
            else -> str
        }
    }

    private fun jsonElementToValue(element: JsonElement): Any? {
        return when {
            element.isJsonNull -> null
            element.isJsonObject -> linkedMapOf<String, Any?>().apply {
                element.asJsonObject.entrySet().forEach { (key, value) ->
                    put(key, jsonElementToValue(value))
                }
            }

            element.isJsonArray -> mutableListOf<Any?>().apply {
                element.asJsonArray.forEach { add(jsonElementToValue(it)) }
            }

            else -> parseValue(element.asJsonPrimitive.asString)
        }
    }
}
