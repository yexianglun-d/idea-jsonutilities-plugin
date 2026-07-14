package thoven.achievement.net.jsonutil.endpoint

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HttpEnvironmentServiceTest {

    private val projectRoot = Files.createTempDirectory("jsonutils-env-test")

    @AfterTest
    fun cleanUp() {
        projectRoot.toFile().deleteRecursively()
    }

    @Test
    fun `load merges parent child public and private environments`() {
        val requestDirectory = projectRoot.resolve("service/http")
        requestDirectory.createDirectories()
        val requestFile = requestDirectory.resolve("users.http").apply { writeText("GET {{host}}") }

        projectRoot.resolve("http-client.env.json").writeText(
            """
            {
              "dev": {
                "host": "root.example.com",
                "token": "public-token",
                "client": {
                  "host": {"url": "https://root.example.com"},
                  "port": 8080
                }
              },
              "prod": {"host": "prod.example.com"}
            }
            """.trimIndent()
        )
        projectRoot.resolve("service/http-client.env.json").writeText(
            """
            {
              "dev": {
                "host": "service.example.com",
                "client": {"port": 9090}
              }
            }
            """.trimIndent()
        )
        projectRoot.resolve("http-client.private.env.json").writeText(
            """{"dev":{"token":"root-private-token"}}"""
        )
        requestDirectory.resolve("http-client.private.env.json").writeText(
            """{"dev":{"token":"nearest-private-token"}}"""
        )

        val catalog = HttpEnvironmentService.load(projectRoot, requestFile).getOrThrow()
        val dev = catalog.variables("dev").getOrThrow()

        assertEquals(listOf("dev", "prod"), catalog.names)
        assertEquals("service.example.com", dev["host"].asString)
        assertEquals("nearest-private-token", dev["token"].asString)
        assertEquals("https://root.example.com", dev["client"].asJsonObject["host"].asJsonObject["url"].asString)
        assertEquals(9090, dev["client"].asJsonObject["port"].asInt)
    }

    @Test
    fun `load reports invalid environment json with file path`() {
        val requestFile = projectRoot.resolve("users.http").apply { writeText("GET http://localhost") }
        val environmentFile = projectRoot.resolve("http-client.env.json").apply {
            writeText("{invalid-json")
        }

        val result = HttpEnvironmentService.load(projectRoot, requestFile)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains(environmentFile.fileName.toString()))
    }

    @Test
    fun `load rejects source outside project`() {
        val outsideDirectory = Files.createTempDirectory("jsonutils-env-outside")
        val outsideFile = outsideDirectory.resolve("outside.http").apply { writeText("GET http://localhost") }

        try {
            val result = HttpEnvironmentService.load(projectRoot, outsideFile)

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("项目目录之外"))
        } finally {
            outsideDirectory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `catalog reports missing environment`() {
        val requestFile = projectRoot.resolve("users.http").apply { writeText("GET http://localhost") }
        projectRoot.resolve("http-client.env.json").writeText("""{"dev":{"host":"localhost"}}""")
        val catalog = HttpEnvironmentService.load(projectRoot, requestFile).getOrThrow()

        val result = catalog.variables("missing")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("环境不存在: missing"))
    }
}
