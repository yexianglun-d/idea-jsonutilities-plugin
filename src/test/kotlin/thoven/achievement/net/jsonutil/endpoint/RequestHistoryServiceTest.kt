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
    fun `controller duplicate key uses source identity and environment`() {
        val service = RequestHistoryService()
        val controllerEntry = RecentRequestEntry(
            sourceKind = EndpointSourceKind.SPRING_CONTROLLER.name,
            sourceFilePath = "/project/UserController.java",
            moduleName = "app",
            controllerClassName = "com.example.UserController",
            controllerMethodKey = "find(java.lang.String)",
            controllerMappingKey = "GET /users/{id}",
            environmentName = "dev",
            statusCode = 200
        )

        service.record(controllerEntry)
        service.record(controllerEntry.copy(sourceFilePath = "/project/moved/UserController.java", statusCode = 204))
        service.record(controllerEntry.copy(controllerMappingKey = "GET /members/{id}"))

        assertEquals(2, service.recent().size)
        assertEquals("GET /members/{id}", service.recent().first().controllerMappingKey)
        assertEquals(204, service.recent().last().statusCode)
    }

    @Test
    fun `legacy entry defaults to http file source`() {
        val legacy = RecentRequestEntry(sourceFilePath = "/project/users.http")

        assertEquals(EndpointSourceKind.HTTP_FILE.name, legacy.sourceKind)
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
