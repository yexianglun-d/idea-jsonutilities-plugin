package thoven.achievement.net.jsonutil.endpoint

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * 从历史记录的源位置重新解析当前文件，避免执行持久化的旧请求快照。
 */
object RecentRequestLoader {

    fun load(
        projectRoot: Path,
        entry: RecentRequestEntry
    ): Result<HttpEndpointSnapshot> {
        return runCatching {
            val normalizedRoot = projectRoot.toAbsolutePath().normalize()
            val requestedPath = Path.of(entry.sourceFilePath).toAbsolutePath().normalize()
            require(requestedPath.startsWith(normalizedRoot)) {
                "历史请求文件位于项目目录之外"
            }
            require(Files.isRegularFile(requestedPath)) {
                "历史请求文件不存在: ${requestedPath.fileName}"
            }

            val sourceFile = requestedPath.toRealPath()
            val realProjectRoot = projectRoot.toRealPath()
            require(sourceFile.startsWith(realProjectRoot)) {
                "历史请求文件位于项目目录之外"
            }
            val sourceText = Files.readString(sourceFile, StandardCharsets.UTF_8)
            val endpoint = HttpFileParser.parse(
                text = sourceText,
                caretOffset = entry.requestStartOffset,
                sourceFilePath = sourceFile.toString()
            ).getOrThrow()
            require(endpoint.request.requestRange.start == entry.requestStartOffset) {
                "历史请求位置已变化，请从编辑器重新打开该请求"
            }
            endpoint
        }
    }
}
