package thoven.achievement.net.jsonutil.endpoint

import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecentRequestLoaderTest {

    private val projectRoot = Files.createTempDirectory("jsonutils-history-loader")

    @AfterTest
    fun cleanUp() {
        projectRoot.toFile().deleteRecursively()
    }

    @Test
    fun `load reparses current source content`() {
        val requestFile = projectRoot.resolve("users.http").apply {
            writeText("GET http://localhost/old")
        }
        val entry = historyEntry(requestFile.toString(), 0)
        requestFile.writeText("GET http://localhost/new")

        val endpoint = RecentRequestLoader.load(projectRoot, entry).getOrThrow()

        assertEquals("http://localhost/new", endpoint.request.target)
        assertEquals(requestFile.toRealPath().toString(), endpoint.sourceFilePath)
    }

    @Test
    fun `load rejects source outside project`() {
        val outsideDirectory = Files.createTempDirectory("jsonutils-history-outside")
        val outsideFile = outsideDirectory.resolve("outside.http").apply {
            writeText("GET http://localhost")
        }

        try {
            val result = RecentRequestLoader.load(projectRoot, historyEntry(outsideFile.toString(), 0))

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("项目目录之外"))
        } finally {
            outsideDirectory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load reports missing source file`() {
        val missingFile = projectRoot.resolve("missing.http")

        val result = RecentRequestLoader.load(projectRoot, historyEntry(missingFile.toString(), 0))

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("不存在"))
    }

    @Test
    fun `load rejects offset that no longer identifies request start`() {
        val requestFile = projectRoot.resolve("shifted.http").apply {
            writeText("# inserted comment\nGET http://localhost")
        }

        val result = RecentRequestLoader.load(projectRoot, historyEntry(requestFile.toString(), 0))

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("位置已变化"))
    }

    private fun historyEntry(path: String, offset: Int): RecentRequestEntry {
        return RecentRequestEntry(
            sourceFilePath = path,
            requestStartOffset = offset,
            environmentName = "dev",
            statusCode = 200,
            durationMillis = 20,
            executedAtEpochMillis = 1_700_000_000_000
        )
    }
}
