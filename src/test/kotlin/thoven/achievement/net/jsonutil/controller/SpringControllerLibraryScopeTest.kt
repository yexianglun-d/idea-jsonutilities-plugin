package thoven.achievement.net.jsonutil.controller

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase5
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SpringControllerLibraryScopeTest : LightJavaCodeInsightFixtureTestCase5() {

    override fun getRelativePath(): String = ""

    override fun getTestDataPath(): String = System.getProperty("java.io.tmpdir")

    @Test
    fun testScannerFindsControllersWhenSpringAnnotationsComeFromLibraryDependency() {
        addSpringAnnotationLibrary()
        fixture.addClass(
            """
            package com.example;
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api/dashboard")
            public class DashboardController {
                @GetMapping("/summary")
                public String summary(@RequestParam(required = false) String year) {
                    return year;
                }
            }
            """.trimIndent()
        )

        val facade = JavaPsiFacade.getInstance(fixture.project)
        val annotationName = "org.springframework.web.bind.annotation.RestController"
        val projectAnnotation = readAction {
            facade.findClass(annotationName, GlobalSearchScope.projectScope(fixture.project))
        }
        val libraryAnnotation = readAction {
            facade.findClass(annotationName, GlobalSearchScope.allScope(fixture.project))
        }

        assertNull(projectAnnotation)
        assertNotNull(libraryAnnotation)
        val controllers = readAction { SpringControllerScanner.scan(fixture.project) }
        assertEquals(1, controllers.size)
        assertEquals("/api/dashboard/summary", controllers.single().endpoints.single().path)
    }

    private fun addSpringAnnotationLibrary() {
        val root = Files.createTempDirectory("json-utils-spring-library")
        val packageDir = root.resolve("org/springframework/web/bind/annotation")
        Files.createDirectories(packageDir)
        val sources = listOf(
            writeSource(
                packageDir,
                "RestController.java",
            """
            package org.springframework.web.bind.annotation;
            public @interface RestController {}
            """.trimIndent()
            ),
            writeSource(
                packageDir,
                "RequestMapping.java",
            """
            package org.springframework.web.bind.annotation;
            public @interface RequestMapping {
                String[] value() default {};
                String[] path() default {};
                String[] consumes() default {};
                String[] produces() default {};
                RequestMethod[] method() default {};
            }
            """.trimIndent()
            ),
            writeSource(
                packageDir,
                "GetMapping.java",
            """
            package org.springframework.web.bind.annotation;
            public @interface GetMapping {
                String[] value() default {};
                String[] path() default {};
                String[] consumes() default {};
                String[] produces() default {};
            }
            """.trimIndent()
            ),
            writeSource(
                packageDir,
                "RequestParam.java",
            """
            package org.springframework.web.bind.annotation;
            public @interface RequestParam {
                String value() default "";
                String name() default "";
                String defaultValue() default "";
                boolean required() default true;
            }
            """.trimIndent()
            ),
            writeSource(
                packageDir,
                "RequestMethod.java",
            """
            package org.springframework.web.bind.annotation;
            public enum RequestMethod { GET, POST, PUT, PATCH, DELETE }
            """.trimIndent()
            )
        )

        val classesRoot = Files.createTempDirectory("json-utils-spring-classes")
        val compilerArguments = buildList {
            add("-d")
            add(classesRoot.toString())
            addAll(sources.map { it.toString() })
        }
        val javacName = if (SystemInfo.isWindows) "javac.exe" else "javac"
        val javac = Path.of(System.getProperty("java.home"), "bin", javacName)
        val compilationResult = ProcessBuilder(listOf(javac.toString()) + compilerArguments)
            .redirectErrorStream(true)
            .start()
            .apply { inputStream.transferTo(System.out) }
            .waitFor()
        assertEquals(0, compilationResult)

        val virtualRoot = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(classesRoot)
        assertNotNull(virtualRoot)
        PsiTestUtil.newLibrary("spring-web-test")
            .classesRoot(virtualRoot)
            .addTo(fixture.module)
    }

    private fun writeSource(directory: Path, fileName: String, content: String): Path {
        return directory.resolve(fileName).also { Files.writeString(it, content) }
    }

    private fun <T> readAction(action: () -> T): T {
        return ReadAction.compute<T, RuntimeException>(action)
    }
}
