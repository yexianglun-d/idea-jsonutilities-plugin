plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.1.0"
    id("org.jetbrains.intellij.platform") version "2.5.0"
}

group = "com.tiezhuzhao.jsonutil"
version = "1.0.6"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

// Configure Gradle IntelliJ Plugin
// Read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
dependencies {
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("com.jayway.jsonpath:json-path:2.9.0")
    implementation("org.yaml:snakeyaml:2.2")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:2.16.1")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.16.1")
    implementation("io.jsonwebtoken:jjwt-api:0.12.5")
    implementation("io.jsonwebtoken:jjwt-impl:0.12.5")
    implementation("io.jsonwebtoken:jjwt-gson:0.12.5")
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    
    intellijPlatform {
        create("IC", "2025.1")
        bundledPlugin("com.intellij.java")
        testFramework(org.jetbrains.intellij.platform.gradle.TestFrameworkType.Platform)
        testFramework(org.jetbrains.intellij.platform.gradle.TestFrameworkType.Plugin.Java)

        // Add necessary plugin dependencies for compilation here, example:
        // bundledPlugin("com.intellij.java")
    }
}

intellijPlatform {
    instrumentCode = false

    pluginConfiguration {
        ideaVersion {
            sinceBuild = "251"
        }

        changeNotes = """
      <h3>1.0.6</h3>
      <ul>
        <li><b>Spring Controller Collections:</b> scan production Java sources and add an entire Controller as a source-linked request collection.</li>
        <li><b>Editable Request Drafts:</b> edit Method, URL, Path/Query parameters, Headers, and JSON Body before sending.</li>
        <li><b>DTO Samples:</b> generate request JSON for records, enums, collections, maps, nested DTOs, and Jackson field annotations.</li>
        <li><b>Source-Safe History:</b> reload the latest Controller PSI, Base URL, and Header templates before resending.</li>
        <li><b>Controller 集合：</b>扫描生产 Java 源码，将整个 Spring Controller 加入源码关联请求集合。</li>
        <li><b>轻量请求编辑器：</b>发送前可编辑 Method、URL、Path/Query 参数、Header 和 JSON Body。</li>
        <li><b>安全工作区：</b>不持久化请求草稿或响应，敏感 Header 明文会被拒绝保存。</li>
      </ul>
    """.trimIndent()
    }
}

tasks {
    // Set the JVM compatibility versions
    withType<JavaCompile> {
        sourceCompatibility = "21"
        targetCompatibility = "21"
    }
    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        kotlinOptions.jvmTarget = "21"
    }
    test {
        useJUnitPlatform()
    }
}
