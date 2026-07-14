package thoven.achievement.net.jsonutil.controller

import com.google.gson.JsonParser
import com.intellij.openapi.application.ReadAction
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase5
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import thoven.achievement.net.jsonutil.endpoint.EndpointSourceKind
import thoven.achievement.net.jsonutil.endpoint.RecentRequestEntry
import thoven.achievement.net.jsonutil.endpoint.RecentRequestReloadService
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterLocation
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpringControllerScannerTest : LightJavaCodeInsightFixtureTestCase5() {

    override fun getRelativePath(): String = ""

    override fun getTestDataPath(): String = System.getProperty("java.io.tmpdir")

    @BeforeEach
    fun addFrameworkStubs() {
        addSpringAnnotations()
        addJacksonAnnotations()
    }

    @Test
    fun testScanFindsControllersAndExpandsPathsAndMethods() {
        fixture.addClass(
            """
            package com.example;
            public class PlainService {}
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping(path = {"/api", "/v2"})
            public class UserController {
                @GetMapping("/users/{id}")
                public String find(@PathVariable("id") String id) { return id; }

                @RequestMapping(path = "/search", method = {RequestMethod.GET, RequestMethod.POST})
                public String search() { return "ok"; }

                @RequestMapping("/any")
                public String any() { return "ok"; }
            }
            """.trimIndent()
        )

        val controllers = readAction { SpringControllerScanner.scan(fixture.project) }

        assertEquals(1, controllers.size)
        val controller = controllers.single()
        assertEquals("com.example.UserController", controller.reference.classQualifiedName)
        assertEquals(8, controller.endpoints.size)
        assertTrue(controller.endpoints.any { it.httpMethod == "GET" && it.path == "/api/users/{id}" })
        assertTrue(controller.endpoints.any { it.httpMethod == "POST" && it.path == "/v2/search" })
        assertTrue(controller.endpoints.any { it.httpMethod == "ANY" && it.path == "/api/any" })
    }

    @Test
    fun testRequestTemplateMapsParametersAndGeneratesDtoBody() {
        fixture.addClass(
            """
            package com.example;
            public enum Role { ADMIN, USER }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            public class Address {
                public String city;
            }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            import com.fasterxml.jackson.annotation.*;
            import java.util.List;

            public class CreateUserRequest {
                @JsonProperty("display_name") public String name;
                @JsonIgnore public String password;
                public int age;
                public Role role;
                public List<Address> addresses;
                public CreateUserRequest parent;
            }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/users")
            public class UserController {
                @PostMapping(path = "/{id}", consumes = "application/json", produces = "application/json")
                public void update(
                    @PathVariable("id") long id,
                    @RequestParam(value = "page", defaultValue = "20") int page,
                    @RequestHeader("X-Tenant") String tenant,
                    @RequestBody CreateUserRequest body
                ) {}
            }
            """.trimIndent()
        )

        val endpoint = readAction {
            SpringControllerScanner.scan(fixture.project).single().endpoints.single()
        }

        assertEquals("POST", endpoint.httpMethod)
        assertEquals("/users/{id}", endpoint.path)
        assertEquals(
            listOf(RequestParameterLocation.PATH, RequestParameterLocation.QUERY),
            endpoint.requestTemplate.parameters.map { it.location }
        )
        assertEquals("20", endpoint.requestTemplate.parameters.last().value)
        assertTrue(endpoint.requestTemplate.headers.any { it.name == "X-Tenant" })
        assertTrue(endpoint.requestTemplate.headers.any {
            it.name == "Content-Type" && it.value == "application/json"
        })
        assertTrue(endpoint.requestTemplate.headers.any {
            it.name == "Accept" && it.value == "application/json"
        })

        val body = JsonParser.parseString(endpoint.requestTemplate.body).asJsonObject
        assertTrue(body.has("display_name"))
        assertFalse(body.has("password"))
        assertEquals(1, body["age"].asInt)
        assertEquals("ADMIN", body["role"].asString)
        assertEquals("string", body["addresses"].asJsonArray[0].asJsonObject["city"].asString)
        assertTrue(body["parent"].isJsonNull)
        assertTrue(endpoint.requestTemplate.warnings.any { it.contains("循环引用") })
    }

    @Test
    fun testUnsupportedParametersProduceExplicitWarnings() {
        fixture.addClass(
            """
            package org.springframework.web.multipart;
            public interface MultipartFile {}
            """.trimIndent()
        )
        fixture.addClass(
            """
            package jakarta.servlet.http;
            public interface HttpServletRequest {}
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            public class FilterForm { public String name; }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            import jakarta.servlet.http.HttpServletRequest;
            import org.springframework.web.bind.annotation.*;
            import org.springframework.web.multipart.MultipartFile;

            @RestController
            public class UploadController {
                @PostMapping("/upload")
                public void upload(
                    @RequestPart("file") MultipartFile file,
                    @ModelAttribute FilterForm form,
                    HttpServletRequest request
                ) {}
            }
            """.trimIndent()
        )

        val endpoint = readAction {
            SpringControllerScanner.scan(fixture.project).single().endpoints.single()
        }

        assertTrue(endpoint.requestTemplate.warnings.any { it.contains("Multipart") })
        assertTrue(endpoint.requestTemplate.warnings.any { it.contains("ModelAttribute") })
        assertTrue(endpoint.requestTemplate.warnings.any { it.contains("Servlet") })
    }

    @Test
    fun testRequestBodySupportsJavaRecordsAndDepthLimit() {
        fixture.addClass(
            """
            package com.example;
            import com.fasterxml.jackson.annotation.JsonProperty;
            public record RecordRequest(@JsonProperty("display_name") String name, Child child) {}
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            public class Child { public LevelTwo levelTwo; }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            public class LevelTwo { public LevelThree levelThree; }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            public class LevelThree { public String value; }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.example;
            import org.springframework.web.bind.annotation.*;

            @RestController
            public class RecordController {
                @PostMapping("/records")
                public void create(@RequestBody RecordRequest body) {}
            }
            """.trimIndent()
        )

        val endpoint = readAction {
            SpringControllerScanner.scan(fixture.project).single().endpoints.single()
        }
        val body = JsonParser.parseString(endpoint.requestTemplate.body).asJsonObject

        assertEquals("string", body["display_name"].asString)
        assertTrue(body["child"].asJsonObject["levelTwo"].asJsonObject["levelThree"].isJsonNull)
        assertTrue(endpoint.requestTemplate.warnings.any { it.contains("超过 3 层") })
    }

    @Test
    fun testControllerHistoryReloadUsesLatestWorkspaceSettingsAndRejectsChangedMapping() {
        fixture.addClass(
            """
            package com.example;
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api")
            public class HistoryController {
                @GetMapping("/users")
                public String list() { return "ok"; }
            }
            """.trimIndent()
        )
        val descriptor = readAction {
            SpringControllerScanner.scan(fixture.project).single().endpoints.single()
        }
        val workspace = ControllerWorkspaceService.getInstance(fixture.project)
        workspace.setBaseUrl("http://localhost:9090")
        workspace.replaceDefaultHeaders(listOf(RequestHeaderDraft("X-Tenant", "{{tenant}}"))).getOrThrow()
        val entry = RecentRequestEntry(
            sourceKind = EndpointSourceKind.SPRING_CONTROLLER.name,
            sourceFilePath = descriptor.controller.sourceFilePath,
            moduleName = descriptor.controller.moduleName,
            controllerClassName = descriptor.controller.classQualifiedName,
            controllerMethodKey = descriptor.methodKey,
            controllerMappingKey = descriptor.mappingKey,
            requestMethod = "GET"
        )

        val loaded = RecentRequestReloadService.load(
            fixture.project,
            Path.of(System.getProperty("java.io.tmpdir")),
            entry
        ).getOrThrow()

        assertEquals("http://localhost:9090/api/users", loaded.request.target)
        assertEquals("{{tenant}}", loaded.request.headers["X-Tenant"])
        val invalid = RecentRequestReloadService.load(
            fixture.project,
            Path.of(System.getProperty("java.io.tmpdir")),
            entry.copy(controllerMappingKey = "GET /api/removed")
        )
        assertTrue(invalid.isFailure)
        assertTrue(invalid.exceptionOrNull()?.message.orEmpty().contains("已变化"))
    }

    private fun addSpringAnnotations() {
        fixture.addClass(annotation("RestController", "java.lang.annotation.ElementType.TYPE"))
        fixture.addClass(annotation("Controller", "java.lang.annotation.ElementType.TYPE", "org.springframework.stereotype"))
        fixture.addClass(
            """
            package org.springframework.web.bind.annotation;
            public enum RequestMethod { GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS, TRACE }
            """.trimIndent()
        )
        fixture.addClass(mappingAnnotation("RequestMapping", true))
        listOf("GetMapping", "PostMapping", "PutMapping", "PatchMapping", "DeleteMapping").forEach {
            fixture.addClass(mappingAnnotation(it, false))
        }
        listOf("PathVariable", "RequestParam", "RequestHeader", "RequestPart").forEach {
            fixture.addClass(parameterAnnotation(it, true))
        }
        fixture.addClass(parameterAnnotation("RequestBody", false))
        fixture.addClass(parameterAnnotation("ModelAttribute", true))
    }

    private fun addJacksonAnnotations() {
        fixture.addClass(
            """
            package com.fasterxml.jackson.annotation;
            public @interface JsonProperty { String value() default ""; }
            """.trimIndent()
        )
        fixture.addClass(
            """
            package com.fasterxml.jackson.annotation;
            public @interface JsonIgnore {}
            """.trimIndent()
        )
    }

    private fun annotation(
        name: String,
        target: String,
        packageName: String = "org.springframework.web.bind.annotation"
    ): String {
        return """
            package $packageName;
            @java.lang.annotation.Target($target)
            public @interface $name {}
        """.trimIndent()
    }

    private fun mappingAnnotation(name: String, includeMethod: Boolean): String {
        val method = if (includeMethod) {
            "RequestMethod[] method() default {};"
        } else {
            ""
        }
        return """
            package org.springframework.web.bind.annotation;
            public @interface $name {
                String[] value() default {};
                String[] path() default {};
                String[] consumes() default {};
                String[] produces() default {};
                $method
            }
        """.trimIndent()
    }

    private fun parameterAnnotation(name: String, named: Boolean): String {
        val attributes = if (named) {
            "String value() default \"\"; String name() default \"\"; String defaultValue() default \"\";"
        } else {
            "boolean required() default true;"
        }
        return """
            package org.springframework.web.bind.annotation;
            public @interface $name { $attributes }
        """.trimIndent()
    }

    private fun <T> readAction(action: () -> T): T {
        return ReadAction.compute<T, RuntimeException>(action)
    }
}
