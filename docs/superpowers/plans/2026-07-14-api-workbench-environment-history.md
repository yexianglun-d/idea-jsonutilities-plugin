# API Workbench Environment And History Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为当前 `.http` 请求增加 IDEA 环境文件变量替换、最近 20 条请求历史和基于源文件最新内容的加载重发。

**Architecture:** 环境文件读取与变量替换拆成两个无 IntelliJ UI 依赖的纯 Kotlin 组件；项目级 `PersistentStateComponent` 只持久化请求来源和执行元数据。工具窗口在发送前重新读取环境文件、生成临时请求快照并后台执行，成功后写入历史；重发先重新解析源文件，不复用旧请求或敏感值。

**Tech Stack:** Kotlin 2.1.0、JDK 21 `HttpClient`、IntelliJ Platform 2025.1 APIs、Swing/JB UI、现有 Gson 2.10.1、Kotlin Test。

## Global Constraints

- 只读取 `http-client.env.json` 与 `http-client.private.env.json`，不创建插件私有环境配置。
- private 变量覆盖 public 变量；更靠近当前 `.http` 文件的同类配置覆盖父目录配置。
- private 值、替换后的请求、请求头、请求体、响应头和响应正文不得持久化到历史。
- 历史只保存当前项目内来源，最多 20 条；4xx/5xx 记入历史，网络失败不记入。
- 缺失变量必须在联网前一次性报告并阻止发送。
- 首版不支持脚本变量、集合迭代、动态变量、系统环境变量和 `.http` 内联变量。
- 不新增第三方依赖，不恢复用户主动删除的根目录构建文件。
- 不提交 `.gradle/`、`.idea/`、`.intellijPlatform/` 和 `build/`。

---

### Task 1: Environment Discovery And Variable Resolution

**Files:**
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpEnvironmentService.kt`
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpVariableResolver.kt`
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpEnvironmentServiceTest.kt`
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpVariableResolverTest.kt`

**Interfaces:**
- Consumes: project root path, current `.http` source path, `HttpRequestSnapshot`.
- Produces: `HttpEnvironmentCatalog.names`, `HttpEnvironmentCatalog.variables(name)`, `HttpVariableResolver.resolve(request, variables)`.

- [ ] **Step 1: Write environment discovery tests**

Use temporary directories to create root and child environment files. Assert public inheritance, child override, private override, environment-name union, invalid JSON failure, and source path outside project rejection.

```kotlin
@Test
fun `private and nearer files override public parent variables`() {
    val catalog = HttpEnvironmentService.load(projectRoot, requestFile).getOrThrow()
    val dev = catalog.variables("dev").getOrThrow()

    assertEquals("child.example.com", dev["host"]?.asString)
    assertEquals("private-token", dev["token"]?.asString)
}
```

- [ ] **Step 2: Run environment tests and verify the initial failure**

Run in the temporary build worktree:

```bash
./gradlew test --tests '*HttpEnvironmentServiceTest' --no-daemon --no-configuration-cache
```

Expected: compilation fails because `HttpEnvironmentService` does not exist.

- [ ] **Step 3: Implement environment discovery and deep merge**

Create immutable catalog APIs and keep variable values in memory only:

```kotlin
data class HttpEnvironmentCatalog(
    private val valuesByEnvironment: Map<String, JsonObject>
) {
    val names: List<String> = valuesByEnvironment.keys.sorted()

    fun variables(name: String): Result<JsonObject> =
        valuesByEnvironment[name]
            ?.deepCopy()
            ?.let(Result.Companion::success)
            ?: Result.failure(IllegalArgumentException("环境不存在: $name"))

    companion object {
        fun empty(): HttpEnvironmentCatalog = HttpEnvironmentCatalog(emptyMap())
    }
}

object HttpEnvironmentService {
    fun load(projectRoot: Path, sourceFile: Path): Result<HttpEnvironmentCatalog>
}
```

Normalize both paths and reject a source outside the project. Build the directory chain from project root to the source parent. Merge every public file from root to child, then every private file from root to child. Recursively merge nested `JsonObject` values; other JSON types replace the previous value.

- [ ] **Step 4: Write variable resolver tests**

Cover URL, headers, body, nested paths, JSON primitive/object/array rendering, immutable input, and aggregated missing variables.

```kotlin
@Test
fun `resolve replaces request parts without mutating source snapshot`() {
    val resolved = HttpVariableResolver.resolve(request, variables).getOrThrow()

    assertEquals("https://api.example.com/users", resolved.target)
    assertEquals("Bearer secret", resolved.headers["Authorization"])
    assertEquals("{\"enabled\":true}", resolved.body?.text)
    assertEquals("https://{{client.host}}/users", request.target)
}
```

- [ ] **Step 5: Implement all-or-nothing variable resolution**

```kotlin
object HttpVariableResolver {
    fun resolve(
        request: HttpRequestSnapshot,
        variables: JsonObject
    ): Result<HttpRequestSnapshot>
}
```

Use `\{\{([^{}]+)}}` to collect expressions from target, header values, and body. Resolve simple dot-separated object paths. Render JSON strings as raw strings and every other `JsonElement` with compact Gson JSON. Collect distinct missing expressions before creating the copied snapshot and return `IllegalArgumentException("请求缺少环境变量: ...")` when any are missing.

- [ ] **Step 6: Run Task 1 tests**

```bash
./gradlew test --tests '*HttpEnvironmentServiceTest' --tests '*HttpVariableResolverTest' --no-daemon --no-configuration-cache
```

Expected: all Task 1 tests pass.

- [ ] **Step 7: Commit Task 1**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpEnvironmentService.kt src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpVariableResolver.kt src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpEnvironmentServiceTest.kt src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpVariableResolverTest.kt
git commit -m "feat: 支持 IDEA HTTP Client 环境变量"
```

### Task 2: Minimal Project Request History

**Files:**
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/RequestHistoryService.kt`
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/RecentRequestLoader.kt`
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/RequestHistoryServiceTest.kt`
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/RecentRequestLoaderTest.kt`

**Interfaces:**
- Consumes: source path, request start offset, environment name, response metadata, current project root.
- Produces: `RequestHistoryService.record`, `recent`, `clear`; `RecentRequestLoader.load` returning a fresh `HttpEndpointSnapshot`.

- [ ] **Step 1: Write history state tests**

Assert newest-first ordering, duplicate source/offset/environment replacement, 20-entry cap, state round-trip, and absence of request or response content fields.

```kotlin
@Test
fun `record merges duplicates and caps history at twenty`() {
    repeat(22) { index -> service.record(entry(index)) }
    service.record(entry(21).copy(statusCode = 204))

    assertEquals(20, service.recent().size)
    assertEquals(204, service.recent().first().statusCode)
}
```

- [ ] **Step 2: Implement project workspace persistence**

```kotlin
data class RecentRequestEntry(
    var sourceFilePath: String = "",
    var requestStartOffset: Int = 0,
    var environmentName: String? = null,
    var statusCode: Int = 0,
    var durationMillis: Long = 0,
    var executedAtEpochMillis: Long = 0
)

@Service(Service.Level.PROJECT)
@State(
    name = "JsonUtilitiesRequestHistory",
    storages = [Storage(StoragePathMacros.WORKSPACE_FILE)]
)
class RequestHistoryService : PersistentStateComponent<RequestHistoryService.State> {
    fun record(entry: RecentRequestEntry)
    fun recent(): List<RecentRequestEntry>
    fun clear()
    companion object {
        fun getInstance(project: Project): RequestHistoryService = project.service()
    }
}
```

Use `(sourceFilePath, requestStartOffset, environmentName)` as the duplicate key. Return defensive copies from `recent()` and `getState()`.

- [ ] **Step 3: Write source reload tests**

Cover successful reload, path outside project, missing file, and an offset that no longer identifies the stored request start.

```kotlin
@Test
fun `load reparses current source instead of storing old request`() {
    Files.writeString(httpFile, "GET http://localhost/new")
    val endpoint = RecentRequestLoader.load(projectRoot, entry).getOrThrow()

    assertEquals("http://localhost/new", endpoint.request.target)
}
```

- [ ] **Step 4: Implement safe source reload**

```kotlin
object RecentRequestLoader {
    fun load(
        projectRoot: Path,
        entry: RecentRequestEntry
    ): Result<HttpEndpointSnapshot>
}
```

Normalize paths, require the source to be inside the project, require a regular file, read UTF-8 text, call `HttpFileParser.parse(text, entry.requestStartOffset, sourcePath)`, and require the parsed `requestRange.start` to equal the stored offset. Return a precise failure instead of using a cached snapshot.

- [ ] **Step 5: Run Task 2 tests**

```bash
./gradlew test --tests '*RequestHistoryServiceTest' --tests '*RecentRequestLoaderTest' --no-daemon --no-configuration-cache
```

Expected: all Task 2 tests pass.

- [ ] **Step 6: Commit Task 2**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/RequestHistoryService.kt src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/RecentRequestLoader.kt src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/RequestHistoryServiceTest.kt src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/RecentRequestLoaderTest.kt
git commit -m "feat: 增加项目最近请求历史"
```

### Task 3: Workbench Environment And Reload Integration

**Files:**
- Modify: `src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowPanel.kt`
- Modify: `src/main/resources/META-INF/plugin.xml`
- Modify: `docs/superpowers/specs/2026-07-13-api-workbench-design.md`
- Test: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/WorkbenchFlowTest.kt`

**Interfaces:**
- Consumes: `HttpEnvironmentService`, `HttpVariableResolver`, `RequestHistoryService`, `RecentRequestLoader`.
- Produces: environment selector, resolved send pipeline, recent request chooser, explicit load-and-resend action.

- [ ] **Step 1: Extend the flow test**

Add a pure integration test that parses an endpoint, resolves the selected environment, executes through the existing local HTTP test server pattern, records metadata, reloads the changed source file, and verifies the new target is used.

```kotlin
val catalog = HttpEnvironmentService.load(projectRoot, requestFile).getOrThrow()
val resolved = HttpVariableResolver.resolve(
    endpoint.request,
    catalog.variables("dev").getOrThrow()
).getOrThrow()
assertEquals("http://127.0.0.1:$port/users", resolved.target)
```

- [ ] **Step 2: Add environment and history controls**

Add fields to `JsonToolWindowPanel`:

```kotlin
private val environmentCombo = JComboBox<String>()
private val recentRequestsButton = JButton("最近请求")
private var currentEnvironmentCatalog = HttpEnvironmentCatalog.empty()
private var currentEnvironmentSourcePath: String? = null
```

Show the environment selector only for endpoint contexts with a source file. Keep “无环境” as the first item. Disable environment selection while a request is in flight. Add “最近请求” beside the existing send/response actions and disable it when history is empty.

- [ ] **Step 3: Resolve variables immediately before background execution**

Before setting `requestInFlight`, reload the catalog from disk and preserve the selected environment when still available:

```kotlin
val variablesResult = selectedEnvironmentName()
    ?.let(currentEnvironmentCatalog::variables)
    ?: Result.success(JsonObject())
if (variablesResult.isFailure) {
    showError("请求发送失败", variablesResult.exceptionOrNull()?.message)
    return
}
val resolution = HttpVariableResolver.resolve(
    executionEndpoint.request,
    variablesResult.getOrThrow()
)
if (resolution.isFailure) {
    showError("请求发送失败", resolution.exceptionOrNull()?.message)
    return
}
val resolvedRequest = resolution.getOrThrow()
```

Only pass `resolvedRequest` to `HttpRequestExecutor`. Status text and persisted history must continue using the raw endpoint context, never the substituted target or headers.

- [ ] **Step 4: Record successful HTTP responses**

After `ExecutedHttpResponse` is available, verify `sourceFilePath` is inside `project.basePath`, then record:

```kotlin
RequestHistoryService.getInstance(project).record(
    RecentRequestEntry(
        sourceFilePath = sourcePath,
        requestStartOffset = endpoint.request.requestRange.start,
        environmentName = selectedEnvironment,
        statusCode = executed.metadata.statusCode,
        durationMillis = executed.metadata.durationMillis,
        executedAtEpochMillis = executed.metadata.receivedAtEpochMillis
    )
)
```

Do not record failed network executions.

- [ ] **Step 5: Implement explicit load-and-resend**

Use `Messages.showChooseDialog` to show labels composed only from file name, line/offset, environment, status, duration, and execution time. On selection, call `RecentRequestLoader.load`, set a new `EndpointContext`, restore the selected environment, and call `executeCurrentRequest()` only after the context has rendered. If reload fails, show the exact failure and do not send.

- [ ] **Step 6: Update Marketplace and product documentation**

Add bilingual feature text for IDEA environment files and local recent requests. State that history excludes request/response content and that advanced HTTP Client scripts are not supported.

- [ ] **Step 7: Run integration and endpoint tests**

```bash
./gradlew test --tests '*WorkbenchFlowTest' --tests '*HttpEnvironmentServiceTest' --tests '*HttpVariableResolverTest' --tests '*RequestHistoryServiceTest' --tests '*RecentRequestLoaderTest' --tests '*HttpRequestExecutorTest' --no-daemon --no-configuration-cache
```

Expected: all environment, history, reload, execution, and flow tests pass.

- [ ] **Step 8: Commit Task 3**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowPanel.kt src/main/resources/META-INF/plugin.xml docs/superpowers/specs/2026-07-13-api-workbench-design.md src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/WorkbenchFlowTest.kt
git commit -m "feat: 接入环境选择与最近请求重发"
```

### Task 4: Full Verification And Local Package

**Files:**
- Verify: all staged and committed feature files.
- Output only: `build/distributions/json-util-1.0.5.zip`.

**Interfaces:**
- Consumes: Tasks 1-3 completed commits.
- Produces: verified plugin ZIP and GitHub `main` update.

- [ ] **Step 1: Check repository boundaries**

```bash
git diff --check
git status --short
```

Expected: user-deleted root files and generated directories remain uncommitted; no unexpected source changes exist.

- [ ] **Step 2: Create a temporary build worktree**

```bash
BUILD_WORKTREE=$(mktemp -d /tmp/jsonutils-environment-history.XXXXXX)
git worktree add --detach "$BUILD_WORKTREE" HEAD
```

Use `apply_patch` in the temporary worktree to change only `version = "1.0.5"` and release notes in `build.gradle.kts`.

- [ ] **Step 3: Run full verification**

```bash
./gradlew test buildPlugin --no-daemon --no-configuration-cache
```

Expected: all tests pass and `buildPlugin` reports `BUILD SUCCESSFUL`.

- [ ] **Step 4: Copy and inspect the package**

```bash
cp "$BUILD_WORKTREE/build/distributions/json-util-1.0.5.zip" build/distributions/
shasum -a 256 build/distributions/json-util-1.0.5.zip
```

Extract the inner JAR and verify `META-INF/plugin.xml` contains `<version>1.0.5</version>` plus the environment/history description.

- [ ] **Step 5: Push GitHub main**

```bash
auth=$(printf 'x-access-token:%s' "$(gh auth token)" | base64 | tr -d '\n')
/Users/deng/.cache/codex-runtimes/codex-primary-runtime/dependencies/bin/fallback/git \
  -c http.extraheader="AUTHORIZATION: basic $auth" \
  push github HEAD:main
```

Expected: GitHub `main` advances to the final local commit. Do not push user-deleted root files or generated directories.
