package thoven.achievement.net.jsonutil.endpoint

/**
 * 解析 IntelliJ HTTP Client 的基础请求格式。
 *
 * 解析器只读取文本，不解析环境变量，也不会执行请求。
 */
object HttpFileParser {

    private val requestLine = Regex(
        "^(GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS|TRACE)\\s+(.+?)(?:\\s+HTTP/\\d(?:\\.\\d)?)?$",
        RegexOption.IGNORE_CASE
    )

    private data class Line(
        val start: Int,
        val contentEnd: Int,
        val nextStart: Int,
        val text: String
    )

    private data class RequestBlock(
        val start: Int,
        val end: Int
    )

    fun parse(
        text: String,
        caretOffset: Int,
        sourceFilePath: String? = null
    ): Result<HttpEndpointSnapshot> {
        if (text.isBlank()) {
            return Result.failure(IllegalArgumentException("HTTP Client 文件为空"))
        }

        val blocks = findRequestBlocks(text)
        if (blocks.isEmpty()) {
            return Result.failure(IllegalArgumentException("未找到 HTTP 请求分隔块"))
        }

        val caret = caretOffset.coerceIn(0, text.length)
        val block = selectBlock(blocks, caret)
            ?: return Result.failure(IllegalArgumentException("未找到当前 HTTP 请求"))

        return parseBlock(text, block, sourceFilePath)
    }

    private fun findRequestBlocks(text: String): List<RequestBlock> {
        val separators = lines(text)
            .filter { isSeparator(it.text) }
            .map { it.start }

        if (separators.isEmpty()) {
            return listOf(RequestBlock(0, text.length))
        }

        val blocks = mutableListOf<RequestBlock>()
        var blockStart = 0
        separators.forEach { separatorStart ->
            if (separatorStart > blockStart) {
                blocks.add(RequestBlock(blockStart, separatorStart))
            }

            val separatorLine = lineAt(text, separatorStart)
            blockStart = separatorLine?.nextStart ?: text.length
        }

        if (blockStart < text.length) {
            blocks.add(RequestBlock(blockStart, text.length))
        }

        return blocks
    }

    private fun selectBlock(blocks: List<RequestBlock>, caretOffset: Int): RequestBlock? {
        blocks.firstOrNull { caretOffset >= it.start && caretOffset < it.end }?.let { return it }

        return blocks.lastOrNull { it.start <= caretOffset }
    }

    private fun parseBlock(
        text: String,
        block: RequestBlock,
        sourceFilePath: String?
    ): Result<HttpEndpointSnapshot> {
        val blockLines = lines(text, block.start, block.end)
        val requestLineIndex = blockLines.indexOfFirst { line ->
            line.text.trim().isNotEmpty() && !isComment(line.text)
        }

        if (requestLineIndex < 0) {
            return Result.failure(IllegalArgumentException("当前 HTTP 请求为空"))
        }

        val requestLine = blockLines[requestLineIndex]
        val match = requestLineRegexMatch(requestLine.text.trim())
            ?: return Result.failure(IllegalArgumentException("HTTP 请求行格式无效: ${requestLine.text.trim()}"))

        val headers = linkedMapOf<String, String>()
        var bodyStart: Int? = null
        var lineIndex = requestLineIndex + 1

        while (lineIndex < blockLines.size) {
            val line = blockLines[lineIndex]
            val trimmed = line.text.trim()

            if (trimmed.isEmpty()) {
                bodyStart = line.nextStart.coerceAtMost(block.end)
                break
            }

            if (isComment(line.text)) {
                lineIndex++
                continue
            }

            val separator = line.text.indexOf(':')
            if (separator > 0) {
                val name = line.text.substring(0, separator).trim()
                val value = line.text.substring(separator + 1).trim()
                headers[name] = value
                lineIndex++
                continue
            }

            bodyStart = line.start
            break
        }

        val body = bodyStart?.let { start ->
            val range = trimLineEndingPadding(text, start, block.end)
            if (range.start >= range.end) {
                null
            } else {
                EndpointPayloadSnapshot(
                    kind = PayloadKind.REQUEST,
                    text = text.substring(range.start, range.end),
                    range = range
                )
            }
        }

        val requestEnd = body?.range?.end
            ?: blockLines.lastOrNull()?.contentEnd?.coerceAtLeast(requestLine.contentEnd)
            ?: requestLine.contentEnd

        val request = HttpRequestSnapshot(
            method = match.groupValues[1].uppercase(),
            target = match.groupValues[2].trim(),
            headers = headers,
            body = body,
            requestRange = SourceRange(requestLine.start, requestEnd)
        )

        return Result.success(HttpEndpointSnapshot(request, sourceFilePath))
    }

    private fun requestLineRegexMatch(line: String): MatchResult? {
        return requestLine.matchEntire(line)
    }

    private fun trimLineEndingPadding(text: String, start: Int, end: Int): SourceRange {
        var trimmedEnd = end
        while (trimmedEnd > start && (text[trimmedEnd - 1] == '\n' || text[trimmedEnd - 1] == '\r')) {
            trimmedEnd--
        }
        return SourceRange(start, trimmedEnd)
    }

    private fun isSeparator(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed == "###" || trimmed.startsWith("### ")
    }

    private fun isComment(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("#") || trimmed.startsWith("//")
    }

    private fun lines(text: String, rangeStart: Int = 0, rangeEnd: Int = text.length): List<Line> {
        if (rangeStart >= rangeEnd) {
            return emptyList()
        }

        val result = mutableListOf<Line>()
        var start = rangeStart

        while (start < rangeEnd) {
            val newline = text.indexOf('\n', start).takeIf { it >= 0 && it < rangeEnd }
            val contentEnd = newline ?: rangeEnd
            val nextStart = if (newline == null) rangeEnd else newline + 1
            val rawLine = text.substring(start, contentEnd)
            val lineText = rawLine.removeSuffix("\r")
            val adjustedContentEnd = start + lineText.length

            result.add(Line(start, adjustedContentEnd, nextStart, lineText))
            start = nextStart
        }

        return result
    }

    private fun lineAt(text: String, start: Int): Line? {
        return lines(text).firstOrNull { it.start == start }
    }
}
