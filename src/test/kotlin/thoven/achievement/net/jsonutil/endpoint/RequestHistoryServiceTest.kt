package thoven.achievement.net.jsonutil.endpoint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RequestHistoryServiceTest {

    @Test
    fun `record merges duplicates and caps history at twenty`() {
        val service = RequestHistoryService()
        repeat(22) { index -> service.record(entry(index)) }

        service.record(entry(21).copy(statusCode = 204, durationMillis = 8))

        val recent = service.recent()
        assertEquals(20, recent.size)
        assertEquals("/project/21.http", recent.first().sourceFilePath)
        assertEquals(204, recent.first().statusCode)
        assertEquals(8, recent.first().durationMillis)
        assertTrue(recent.none { it.sourceFilePath == "/project/0.http" })
        assertTrue(recent.none { it.sourceFilePath == "/project/1.http" })
    }

    @Test
    fun `state round trip and recent return defensive copies`() {
        val service = RequestHistoryService()
        service.record(entry(1))
        val persistedState = service.state
        val restored = RequestHistoryService()

        restored.loadState(persistedState)
        val returned = restored.recent().single()
        returned.statusCode = 500
        persistedState.entries.single().statusCode = 401

        assertEquals(201, restored.recent().single().statusCode)
    }

    @Test
    fun `duplicate key includes environment name`() {
        val service = RequestHistoryService()
        service.record(entry(1).copy(environmentName = "dev"))
        service.record(entry(1).copy(environmentName = "prod"))

        assertEquals(listOf("prod", "dev"), service.recent().map { it.environmentName })
    }

    @Test
    fun `clear removes all history`() {
        val service = RequestHistoryService()
        service.record(entry(1))

        service.clear()

        assertTrue(service.recent().isEmpty())
    }

    private fun entry(index: Int): RecentRequestEntry {
        return RecentRequestEntry(
            sourceFilePath = "/project/$index.http",
            requestStartOffset = index,
            environmentName = "dev",
            statusCode = 201,
            durationMillis = index.toLong(),
            executedAtEpochMillis = 1_700_000_000_000 + index
        )
    }
}
