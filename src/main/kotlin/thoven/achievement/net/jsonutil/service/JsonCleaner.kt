package thoven.achievement.net.jsonutil.service

import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * JSON 清理和修复服务
 * 用于处理混乱的 JSON 字符串
 */
object JsonCleaner {

    private const val MAX_DECODE_PASSES = 5

    /**
     * 清理并修复 JSON 字符串
     */
    fun clean(input: String): Result<String> {
        return try {
            var json = removeBOM(input.trim())
            json = decodeEncodedPayload(json)
            json = removeGarbage(json)
            json = removeComments(json)
            json = fixSingleQuotes(json)
            json = removeTrailingCommas(json)

            Result.success(json.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 解除 JSON 字符串的转义
     */
    fun unescapeJson(json: String): String {
        var result = json.trim()

        repeat(MAX_DECODE_PASSES) {
            val decoded = decodeQuotedPayload(result) ?: return result
            if (decoded == result) {
                return result
            }
            result = decoded.trim()
        }

        return result
    }

    /**
     * 转义 JSON 字符串（用于日志等场景）
     */
    fun escapeJson(json: String): String {
        return json
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
            .replace("\b", "\\b")
            .replace("\u000C", "\\f")
            .let { "\"$it\"" }
    }

    /**
     * 移除 BOM 标记
     */
    private fun removeBOM(json: String): String {
        return if (json.isNotEmpty() && json[0] == '\uFEFF') {
            json.substring(1)
        } else {
            json
        }
    }

    /**
     * 多次尝试解码被包裹或编码过的 JSON。
     */
    private fun decodeEncodedPayload(input: String): String {
        var result = input

        repeat(MAX_DECODE_PASSES) {
            val previous = result
            result = decodeQuotedPayload(result) ?: result
            result = tryUrlDecode(result)
            result = tryBase64Decode(result)

            if (result == previous) {
                return result
            }
        }

        return result
    }

    /**
     * 尝试解码被引号包裹的 JSON 字符串。
     */
    private fun decodeQuotedPayload(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.length < 2) {
            return null
        }

        return when {
            trimmed.startsWith("\"") && trimmed.endsWith("\"") -> {
                runCatching { JsonParser.parseString(trimmed).asString }.getOrNull()
            }

            trimmed.startsWith("'") && trimmed.endsWith("'") -> {
                parseSingleQuotedString(trimmed, 0)
                    ?.takeIf { it.nextIndex == trimmed.length }
                    ?.value
            }

            else -> null
        }
    }

    /**
     * 尝试 URL 解码。
     */
    private fun tryUrlDecode(json: String): String {
        if (!json.contains('%')) {
            return json
        }

        val decoded = runCatching {
            URLDecoder.decode(json, StandardCharsets.UTF_8.name())
        }.getOrElse { return json }

        return if (looksLikeJsonPayload(decoded)) decoded else json
    }

    /**
     * 尝试 Base64 解码。
     */
    private fun tryBase64Decode(json: String): String {
        val candidate = json.trim()
        if (candidate.startsWith("{") || candidate.startsWith("[") || candidate.isEmpty()) {
            return json
        }

        if (!candidate.matches(Regex("^[A-Za-z0-9+/=_-]+$"))) {
            return json
        }

        val decoders = listOf(Base64.getDecoder(), Base64.getUrlDecoder())

        for (decoder in decoders) {
            val decoded = runCatching {
                String(decoder.decode(candidate), StandardCharsets.UTF_8)
            }.getOrNull() ?: continue

            if (looksLikeJsonPayload(decoded)) {
                return decoded
            }
        }

        return json
    }

    /**
     * 移除前后的垃圾字符，仅保留最外层平衡的 JSON 片段。
     */
    private fun removeGarbage(json: String): String {
        val trimmed = json.trim()
        val startIndex = trimmed.indexOfFirst { it == '{' || it == '[' }
        if (startIndex < 0) {
            return trimmed
        }

        return extractBalancedJson(trimmed, startIndex) ?: trimmed.substring(startIndex)
    }

    private fun extractBalancedJson(text: String, startIndex: Int): String? {
        val stack = ArrayDeque<Char>()
        var inString = false
        var stringDelimiter = '"'
        var escaping = false

        for (index in startIndex until text.length) {
            val char = text[index]

            if (inString) {
                if (escaping) {
                    escaping = false
                } else {
                    when (char) {
                        '\\' -> escaping = true
                        stringDelimiter -> inString = false
                    }
                }
                continue
            }

            when (char) {
                '"', '\'' -> {
                    inString = true
                    stringDelimiter = char
                }

                '{' -> stack.addLast('}')
                '[' -> stack.addLast(']')
                '}', ']' -> {
                    if (stack.isEmpty() || stack.removeLast() != char) {
                        return null
                    }

                    if (stack.isEmpty()) {
                        return text.substring(startIndex, index + 1)
                    }
                }
            }
        }

        return null
    }

    /**
     * 移除注释（// 和 /* ... */），但会保留字符串中的同名内容。
     */
    private fun removeComments(json: String): String {
        val result = StringBuilder()
        var index = 0
        var inString = false
        var stringDelimiter = '"'
        var escaping = false

        while (index < json.length) {
            val char = json[index]

            if (inString) {
                result.append(char)

                if (escaping) {
                    escaping = false
                } else {
                    when (char) {
                        '\\' -> escaping = true
                        stringDelimiter -> inString = false
                    }
                }

                index++
                continue
            }

            when {
                char == '"' || char == '\'' -> {
                    inString = true
                    stringDelimiter = char
                    result.append(char)
                    index++
                }

                char == '/' && index + 1 < json.length && json[index + 1] == '/' -> {
                    index += 2
                    while (index < json.length && json[index] != '\n' && json[index] != '\r') {
                        index++
                    }
                }

                char == '/' && index + 1 < json.length && json[index + 1] == '*' -> {
                    index += 2
                    while (index + 1 < json.length && !(json[index] == '*' && json[index + 1] == '/')) {
                        index++
                    }
                    index = if (index + 1 < json.length) index + 2 else json.length
                }

                else -> {
                    result.append(char)
                    index++
                }
            }
        }

        return result.toString()
    }

    /**
     * 修复单引号字符串，将其转换为合法的 JSON 双引号字符串。
     */
    private fun fixSingleQuotes(json: String): String {
        val result = StringBuilder()
        var index = 0

        while (index < json.length) {
            when (json[index]) {
                '"' -> {
                    val endIndex = appendDoubleQuotedString(json, index, result)
                    index = if (endIndex > index) endIndex else index + 1
                }

                '\'' -> {
                    val parsed = parseSingleQuotedString(json, index)
                    if (parsed == null) {
                        result.append(json[index])
                        index++
                    } else {
                        result.append(JsonPrimitive(parsed.value).toString())
                        index = parsed.nextIndex
                    }
                }

                else -> {
                    result.append(json[index])
                    index++
                }
            }
        }

        return result.toString()
    }

    private fun appendDoubleQuotedString(text: String, startIndex: Int, builder: StringBuilder): Int {
        var index = startIndex
        var escaping = false

        while (index < text.length) {
            val char = text[index]
            builder.append(char)

            if (escaping) {
                escaping = false
            } else {
                when (char) {
                    '\\' -> escaping = true
                    '"' -> return index + 1
                }
            }

            index++
        }

        return text.length
    }

    private data class ParsedSingleQuotedString(
        val value: String,
        val nextIndex: Int
    )

    private fun parseSingleQuotedString(text: String, startIndex: Int): ParsedSingleQuotedString? {
        if (startIndex >= text.length || text[startIndex] != '\'') {
            return null
        }

        val result = StringBuilder()
        var index = startIndex + 1

        while (index < text.length) {
            val char = text[index]

            if (char == '\\') {
                if (index + 1 >= text.length) {
                    result.append(char)
                    index++
                    continue
                }

                val escaped = text[index + 1]
                when (escaped) {
                    '\\' -> result.append('\\')
                    '\'' -> result.append('\'')
                    '"' -> result.append('"')
                    '/' -> result.append('/')
                    'n' -> result.append('\n')
                    'r' -> result.append('\r')
                    't' -> result.append('\t')
                    'b' -> result.append('\b')
                    'f' -> result.append('\u000C')
                    'u' -> {
                        val unicodeStart = index + 2
                        val unicodeEnd = unicodeStart + 4
                        if (unicodeEnd <= text.length) {
                            val hex = text.substring(unicodeStart, unicodeEnd)
                            val unicode = hex.toIntOrNull(16)
                            if (unicode != null) {
                                result.append(unicode.toChar())
                                index += 6
                                continue
                            }
                        }

                        result.append("\\u")
                    }

                    else -> result.append(escaped)
                }

                index += 2
                continue
            }

            if (char == '\'') {
                return ParsedSingleQuotedString(result.toString(), index + 1)
            }

            result.append(char)
            index++
        }

        return null
    }

    /**
     * 移除尾部逗号，但不会影响字符串内容。
     */
    private fun removeTrailingCommas(json: String): String {
        val result = StringBuilder()
        var index = 0
        var inString = false
        var stringDelimiter = '"'
        var escaping = false

        while (index < json.length) {
            val char = json[index]

            if (inString) {
                result.append(char)

                if (escaping) {
                    escaping = false
                } else {
                    when (char) {
                        '\\' -> escaping = true
                        stringDelimiter -> inString = false
                    }
                }

                index++
                continue
            }

            when {
                char == '"' || char == '\'' -> {
                    inString = true
                    stringDelimiter = char
                    result.append(char)
                    index++
                }

                char == ',' -> {
                    var lookAhead = index + 1
                    while (lookAhead < json.length && json[lookAhead].isWhitespace()) {
                        lookAhead++
                    }

                    if (lookAhead < json.length && (json[lookAhead] == '}' || json[lookAhead] == ']')) {
                        index++
                    } else {
                        result.append(char)
                        index++
                    }
                }

                else -> {
                    result.append(char)
                    index++
                }
            }
        }

        return result.toString()
    }

    private fun looksLikeJsonPayload(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.startsWith("{") ||
            trimmed.startsWith("[") ||
            (trimmed.startsWith("\"") && trimmed.endsWith("\"")) ||
            (trimmed.startsWith("'") && trimmed.endsWith("'"))
    }
}
