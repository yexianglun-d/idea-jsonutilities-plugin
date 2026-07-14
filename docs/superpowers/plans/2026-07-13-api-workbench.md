# API Workbench Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 JSON Utilities 从独立文本工具升级为面向 IDEA HTTP Client `.http` 端点的 API Workbench，同时保留无端点上下文时的独立处理模式。

**Architecture:** 先用纯 Kotlin 解析器把当前 `.http` 请求转换为 `HttpEndpointSnapshot`，再由项目级 `EndpointContextService` 保存当前请求/响应上下文并通知工具窗口。请求执行复用 JDK 21 `HttpClient` 并在后台任务中完成，`JsonToolWindowPanel` 只负责上下文展示、操作编排和结果出口；OpenAPI、Spring Controller 和完整 Postman Collection 管理不进入本次实现。

**Tech Stack:** Kotlin 2.1.0、IntelliJ Platform Gradle Plugin 2.5.0、IntelliJ Platform APIs、Swing/JB UI、现有 Gson/Jackson/JJWT/JSONPath 服务。

## Execution Status (2026-07-13)

- 已完成：HTTP Client 请求解析、项目端点上下文、响应导入、结果差异预览、安全写回、工具窗口上下文展示、Marketplace 描述收口和流程回归测试代码。
- 已完成静态验证：端点核心代码、工具窗口/工厂、入口动作的局部 Kotlin 编译，以及 `plugin.xml` XML 语法检查。
- 未完成环境验证：`./gradlew test buildPlugin`。根目录 Gradle 配置、Wrapper 和 README 等文件由用户主动删除，本轮不恢复，因此完整构建与 IDE smoke test 仍需恢复构建入口后执行。

## Execution Status (2026-07-14)

- 新增当前 `.http` 请求后台发送、响应状态码/响应头/耗时采集和响应正文回填。
- 保留手动导入响应入口；手动响应不会伪造 HTTP 元数据。
- 含未解析 `{{变量}}` 的请求会在联网前被拒绝，环境变量替换进入下一阶段。

## Global Constraints

- 第一版入口是 IntelliJ IDEA HTTP Client `.http` 当前请求。
- 第一版必须支持普通编辑器选区导入响应，不能依赖读取 HTTP Client 内部响应状态。
- 第一版只发送当前 `.http` 请求，不接入外部 AI，不上传额外用户数据。
- 第一版不实现完整 Postman Collection、脚本体系、OpenAPI/Swagger 解析、Spring Controller 扫描或 Mock Server。
- 请求和响应默认只预览，不直接覆盖原文；只有用户明确选择后才替换或写回。
- 无 HTTP 上下文时，现有独立文本工具保持可用。
- 不恢复用户主动删除的 `.gitignore`、Gradle Wrapper、构建脚本、README、许可证等根目录文件。
- 不修改插件 ID、package 命名和现有服务层公共方法签名。
- 当前工作区缺少构建入口；实现前需要由执行者确认可用的外部构建方式，否则只能进行静态检查和局部源码验证。

---

## File Map

### Endpoint model and parser

- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointModels.kt`
  - Define `PayloadKind`, `SourceRange`, `HttpEndpointSnapshot`, `HttpRequestSnapshot`, `EndpointPayloadSnapshot`.
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpFileParser.kt`
  - Parse the current `.http` request from raw document text and caret offset.
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpFileParserTest.kt`
  - Cover request selection, headers, body range, separators, comments, variables, and invalid input.

### Context lifecycle and IDE actions

- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointContextService.kt`
  - Project-level current context state and change notifications.
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteTarget.kt`
  - Define the document range and source snapshot used by context and write-back.
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/action/OpenEndpointWorkbenchAction.kt`
  - Open the workbench from a `.http` request or a selected editor payload.
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/action/ImportEndpointResponseAction.kt`
  - Import selected response text into the active endpoint context.
- Modify: `src/main/resources/META-INF/plugin.xml`
  - Register the two actions in the editor popup menu.

### Workbench UI and output destinations

- Modify: `src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowPanel.kt`
  - Add endpoint summary, request/response switching, dynamic parameters, result actions, and context refresh.
- Modify: `src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowFactory.kt`
  - Initialize the panel from project context state and register lifecycle cleanup.
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/ui/JsonResultDiffDialog.kt`
  - Show original payload and generated result in IDEA diff UI.
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteBack.kt`
  - Validate a writable document range and replace it only when the source snapshot is unchanged.

### Tests and release copy

- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointContextServiceTest.kt`
  - Verify context replacement, active payload selection, and clearing behavior.
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteBackTest.kt`
  - Verify stale range rejection and exact range replacement using a test document.
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/WorkbenchFlowTest.kt`
  - Verify parse, context creation, response import, and payload switching.
- Modify: `src/main/resources/messages/JsonUtilsBundle.properties`
  - Add action and workbench labels used by new UI and popup actions.
- Modify: `src/main/resources/META-INF/plugin.xml`
  - Update Marketplace description to API Workbench positioning after behavior is implemented.

## Task 1: Build the Pure HTTP Client Request Parser

**Files:**
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointModels.kt`
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpFileParser.kt`
- Test: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpFileParserTest.kt`

**Interfaces:**
- Consumes: raw `.http` document text and a caret offset.
- Produces: `Result<HttpEndpointSnapshot>` with request metadata and source ranges.

Define the minimum model before writing parser code:

```kotlin
enum class PayloadKind {
    REQUEST,
    RESPONSE,
    STANDALONE
}

data class SourceRange(
    val start: Int,
    val end: Int
) {
    init {
        require(start >= 0)
        require(end >= start)
    }
}

data class EndpointPayloadSnapshot(
    val kind: PayloadKind,
    val text: String,
    val range: SourceRange?
)

data class HttpRequestSnapshot(
    val method: String,
    val target: String,
    val headers: LinkedHashMap<String, String>,
    val body: EndpointPayloadSnapshot?,
    val requestRange: SourceRange
)

data class HttpEndpointSnapshot(
    val request: HttpRequestSnapshot,
    val sourceFilePath: String?
)
```

- [ ] **Step 1: Write parser tests for a single request**

Add a fixture containing `POST`, a URL with query parameters, two headers, a blank line, and a JSON body. Assert method, target, header values, body text, request range, and body range.

```kotlin
@Test
fun `parse selects request at caret and preserves body range`() {
    val source = """
        POST http://localhost:8080/users?page=1
        Content-Type: application/json
        Authorization: Bearer {{token}}

        {"name":"Alice"}
    """.trimIndent()

    val result = HttpFileParser.parse(source, source.indexOf("name"))
    val request = result.getOrThrow().request

    assertEquals("POST", request.method)
    assertEquals("http://localhost:8080/users?page=1", request.target)
    assertEquals("application/json", request.headers["Content-Type"])
    assertEquals("Bearer {{token}}", request.headers["Authorization"])
    assertEquals("{\"name\":\"Alice\"}", request.body?.text)
    assertEquals(source.indexOf("{\"name\""), request.body?.range?.start)
}
```

- [ ] **Step 2: Run the focused parser test and verify the initial failure**

Run:

```bash
./gradlew test --tests '*HttpFileParserTest' --no-daemon
```

Expected: the command cannot run while the user-deleted Gradle entry files remain absent; if an external build entry is available, the test must fail because `HttpFileParser` is not implemented.

- [ ] **Step 3: Implement request block selection**

Split the source into request blocks at lines whose trimmed content is exactly `###` or starts with `### `. Store absolute offsets for each block. Select the block containing the caret; if the caret is outside all blocks, select the nearest block before the caret, otherwise return `Result.failure(IllegalArgumentException("未找到当前 HTTP 请求"))`.

- [ ] **Step 4: Implement request line and header parsing**

Accept HTTP methods `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `HEAD`, `OPTIONS`, and `TRACE`. Parse the first non-comment line with:

```kotlin
private val requestLine = Regex(
    "^(GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS|TRACE)\\s+(.+?)(?:\\s+HTTP/\\d(?:\\.\\d)?)?$",
    RegexOption.IGNORE_CASE
)
```

Parse headers until the first blank line. Split only at the first colon, trim key and value, and preserve insertion order. Ignore `#` and `//` comment lines before the request line and between headers.

- [ ] **Step 5: Implement body extraction and range tracking**

Treat all text after the header separator and before the request block end as body text. Trim only line-ending padding from the body range; do not alter JSON whitespace. If no body exists, set `body = null`. Preserve variable expressions such as `{{host}}`, `{{token}}`, and `{{$random.uuid}}` as text.

- [ ] **Step 6: Add separator, comment, variable, and invalid-input tests**

Cover:

- Two `###` requests with caret selecting the second request.
- A request with no body.
- Headers containing a colon in the value.
- Comments and environment variable references.
- Caret outside all request blocks.
- Unsupported method and malformed request line.

- [ ] **Step 7: Run parser verification**

Run the focused test command again. Expected: all parser tests pass when a build entry is available; otherwise record the missing build entry as an environment blocker without changing the deleted root files.

- [ ] **Step 8: Commit the parser unit**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/endpoint src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/HttpFileParserTest.kt
git commit -m "feat: 解析 HTTP Client 当前请求"
```

## Task 2: Add Project Endpoint Context State

**Files:**
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointContextService.kt`
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteTarget.kt`
- Test: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointContextServiceTest.kt`

**Interfaces:**
- Consumes: `HttpEndpointSnapshot`, optional response snapshot, and writable source target.
- Produces: current project context consumed by the tool window and actions.

Use a project service with an explicit listener contract. Do not store an `Editor` as the only source of truth; store immutable snapshots plus an optional write target.

```kotlin
data class EndpointContext(
    val endpoint: HttpEndpointSnapshot?,
    val response: EndpointPayloadSnapshot?,
    val activePayload: PayloadKind,
    val writeTargets: Map<PayloadKind, EndpointWriteTarget> = emptyMap()
)

interface EndpointContextListener {
    fun contextChanged(context: EndpointContext?)
}

data class EndpointWriteTarget(
    val document: Document,
    val range: TextRange,
    val expectedText: String,
    val label: String
)
```

- [ ] **Step 1: Write state behavior tests**

Test that `setContext` publishes the new context, `selectPayload(PayloadKind.REQUEST)` changes the active payload without changing the response snapshot, and `clear()` publishes null.

- [ ] **Step 2: Implement the project service**

Annotate `EndpointContextService` with `@Service(Service.Level.PROJECT)`. Provide:

```kotlin
fun current(): EndpointContext?
fun setContext(context: EndpointContext)
fun updateResponse(response: EndpointPayloadSnapshot, target: EndpointWriteTarget?)
fun selectPayload(kind: PayloadKind)
fun clear()
fun addListener(listener: EndpointContextListener, parentDisposable: Disposable)

fun activeWriteTarget(): EndpointWriteTarget?
```

Use a `CopyOnWriteArrayList` for listeners and remove listeners when the parent disposable is disposed. Publish a snapshot after every state change.

- [ ] **Step 3: Verify state tests**

Run the endpoint service tests. Expected: state transitions pass, and listeners receive exactly one notification per public mutation.

- [ ] **Step 4: Commit the context state**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointContextService.kt src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointContextServiceTest.kt
git commit -m "feat: 增加接口端点上下文状态"
```

## Task 3: Implement Safe Write-Back and Result Diff

**Files:**
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteBack.kt`
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/ui/JsonResultDiffDialog.kt`
- Test: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteBackTest.kt`

**Interfaces:**
- Consumes: a `Document`, `TextRange`, expected source text, and generated output.
- Produces: safe replacement or an actionable stale-source error.

Define the write target around a document range rather than a permanent editor reference:

```kotlin
object EndpointWriteBack {
    fun canWrite(target: EndpointWriteTarget): Boolean
    fun replace(project: Project, target: EndpointWriteTarget, replacement: String): Result<Unit>
}
```

- [ ] **Step 1: Write stale-range and exact-replacement tests**

Use an IntelliJ test `Document` containing a request body. Assert replacement succeeds when the text in `range` equals `expectedText`; then mutate the document and assert replacement fails with a message explaining that the source changed.

- [ ] **Step 2: Implement write-back validation**

Reject invalid ranges, disposed documents, and changed source text. Perform replacement inside `WriteCommandAction.runWriteCommandAction(project)` so IDEA undo works. Return `Result.failure` instead of silently doing nothing.

- [ ] **Step 3: Implement diff preview**

Use IntelliJ diff APIs with original and generated `DiffContent` objects. The dialog must expose the original content and generated content as read-only panes and provide a close action; it must not write files.

- [ ] **Step 4: Verify write-back and diff behavior**

Run focused write-back tests and manually inspect that stale context produces an error and that a successful replacement is undoable.

- [ ] **Step 5: Commit safe output handling**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteBack.kt src/main/kotlin/thoven/achievement/net/jsonutil/ui/JsonResultDiffDialog.kt src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/EndpointWriteBackTest.kt
git commit -m "feat: 增加接口结果安全回写和差异预览"
```

## Task 4: Add HTTP Client and Response Import Actions

**Files:**
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/action/OpenEndpointWorkbenchAction.kt`
- Create: `src/main/kotlin/thoven/achievement/net/jsonutil/action/ImportEndpointResponseAction.kt`
- Modify: `src/main/resources/META-INF/plugin.xml`
- Modify: `src/main/resources/messages/JsonUtilsBundle.properties`

**Interfaces:**
- Consumes: current `Editor`, `Document`, `VirtualFile`, caret offset, or selected response text.
- Produces: an `EndpointContext` in `EndpointContextService` and an opened `JSON Utilities` tool window.

- [ ] **Step 1: Write action availability rules down in tests or a pure helper**

The `.http` action is visible only when the current file extension is `http` or `rest` and `HttpFileParser.parse` succeeds. The response import action is visible only when selected text is non-blank. The import action labels the selected text as `RESPONSE`.

- [ ] **Step 2: Implement `OpenEndpointWorkbenchAction`**

Read the current document, parse using `HttpFileParser.parse(document.text, editor.caretModel.offset)`, create an `EndpointContext` with `activePayload = REQUEST`, attach a write target for the request body range when present, update `EndpointContextService`, and show the `JSON Utilities` tool window.

When parsing fails but the editor has a non-blank selection, create a standalone context through the selection adapter rather than displaying an unhandled exception.

- [ ] **Step 3: Implement `ImportEndpointResponseAction`**

Read selected text, preserve the current request context if one exists, update the response snapshot and write target, select `RESPONSE`, and show the tool window. If no context exists, create a standalone context with a response payload and a null request.

- [ ] **Step 4: Register actions**

Add actions to the existing editor popup group in `plugin.xml` with stable IDs:

```xml
<action id="JsonUtils.OpenEndpointWorkbench"
        class="thoven.achievement.net.jsonutil.action.OpenEndpointWorkbenchAction"
        text="在 API Workbench 中打开"
        description="在 API Workbench 中打开当前 HTTP Client 请求"/>
<action id="JsonUtils.ImportEndpointResponse"
        class="thoven.achievement.net.jsonutil.action.ImportEndpointResponseAction"
        text="导入响应到 API Workbench"
        description="将选中的响应内容导入当前 API 端点"/>
```

- [ ] **Step 5: Add resource bundle labels**

Add the action text, descriptions, source labels, empty-state text, and write-back errors to `JsonUtilsBundle.properties`. New UI code must use these keys instead of adding more hard-coded strings.

- [ ] **Step 6: Verify action behavior**

Use `runIde` when a build entry is available. Manually verify `.http` request opening, selected response import, standalone selection fallback, and action visibility in a non-HTTP file.

- [ ] **Step 7: Commit the IDE entry points**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/action/OpenEndpointWorkbenchAction.kt src/main/kotlin/thoven/achievement/net/jsonutil/action/ImportEndpointResponseAction.kt src/main/resources/META-INF/plugin.xml src/main/resources/messages/JsonUtilsBundle.properties
git commit -m "feat: 增加 API Workbench IDEA 入口"
```

## Task 5: Integrate Endpoint Context into the Tool Window

**Files:**
- Modify: `src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowFactory.kt`
- Modify: `src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowPanel.kt`

**Interfaces:**
- Consumes: `EndpointContextService` snapshots.
- Produces: endpoint summary, request/response switching, dynamic operation parameters, and safe result actions.

- [ ] **Step 1: Add context subscription to the factory/panel lifecycle**

The factory creates `JsonToolWindowPanel(project)`. The panel subscribes to `EndpointContextService` with its own disposable lifecycle and immediately renders the service's current context. Closing or disposing the tool window must remove the listener.

- [ ] **Step 2: Add endpoint summary and payload selector**

Add a top summary panel with method, URL, source file, and response status. Add request and response tabs; selecting a tab calls `EndpointContextService.selectPayload` and loads the selected payload into `inputArea`. A missing response displays an empty state with the import response action.

- [ ] **Step 3: Preserve standalone mode**

When the service context is null or contains no request, show the existing input/output workflow with a compact “独立文本模式” label. Existing action handlers must continue to operate on `inputArea`.

- [ ] **Step 4: Make parameter cards operation-aware**

Replace the always-visible parameter grid with a card layout driven by the selected operation:

```kotlin
enum class WorkbenchOperation {
    INSPECT,
    JAVA,
    SQL,
    FORMAT_CONVERSION,
    JWT
}
```

Show only Java class name for `JAVA`, table name for `SQL`, JSONPath for `INSPECT`, and Secret/expiration for `JWT`. Keep the indent hint visible in settings/help rather than as an operation parameter.

- [ ] **Step 5: Add result actions**

Add buttons for copy result, preview diff, replace current selection, write back request body, promote output to input, and clear. Disable replace/write-back when no writable target is available. Copy through `CopyPasteManager` and `StringSelection`.

- [ ] **Step 6: Route all result mutations through safe output handling**

`handleResult` should update output and tree only. It must not write to the source document. The new result buttons call `JsonResultDiffDialog` or `EndpointWriteBack.replace` after user intent is explicit.

- [ ] **Step 7: Update tree and error behavior**

Keep the tree view for valid JSON output, preserve the previous successful result when an operation fails, and show errors in a dedicated status/error area. Do not overwrite `outputArea` with an error string.

- [ ] **Step 8: Verify the integrated tool window**

Manual smoke flow:

1. Open a `.http` request.
2. Open API Workbench.
3. Switch request/response source.
4. Run JSONPath and Java generation.
5. Preview and copy SQL output.
6. Write back a request body and undo it in IDEA.
7. Open the tool window without an endpoint and use standalone formatting.

- [ ] **Step 9: Commit the workbench integration**

```bash
git add src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowFactory.kt src/main/kotlin/thoven/achievement/net/jsonutil/toolwindow/JsonToolWindowPanel.kt
git commit -m "feat: 将 JSON 工具窗口升级为 API Workbench"
```

## Task 6: Align Marketplace Copy and Add Regression Coverage

**Files:**
- Modify: `src/main/resources/META-INF/plugin.xml`
- Modify: `src/main/resources/messages/JsonUtilsBundle.properties`
- Create: `src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/WorkbenchFlowTest.kt`

**Interfaces:**
- Consumes: completed endpoint context and workbench behavior.
- Produces: truthful plugin description and a regression-level pure workflow test.

- [ ] **Step 1: Add pure workflow regression tests**

Cover the sequence `parse .http request -> create context -> import response -> select response`. Assert that the request metadata remains unchanged while the active payload changes to response.

- [ ] **Step 2: Update plugin description**

Change the English-first Marketplace description to lead with API Workbench, HTTP Client endpoint context, Java DTO generation, JSON analysis, JWT, SQL, YAML, and Properties. Do not claim OpenAPI, Spring scanning, Mock Server, or automatic request execution.

- [ ] **Step 3: Run static checks**

Run:

```bash
git diff --check
rg -n "TODO|TBD|OpenAPI|Swagger|Mock Server|Spring Controller" src/main/resources/META-INF/plugin.xml docs/superpowers/specs/2026-07-13-api-workbench-design.md
```

Expected: no placeholder markers; any excluded future capability appears only in the design document, not as a current Marketplace claim.

- [ ] **Step 4: Build and package when the build entry exists**

Run:

```bash
./gradlew test buildPlugin --no-daemon
```

If the user continues to keep Gradle files outside this repository, record that build/package verification is unavailable and do not report the plugin as release-verified.

- [ ] **Step 5: Commit release copy and regressions**

```bash
git add src/main/resources/META-INF/plugin.xml src/main/resources/messages/JsonUtilsBundle.properties src/test/kotlin/thoven/achievement/net/jsonutil/endpoint/WorkbenchFlowTest.kt
git commit -m "docs: 更新 API Workbench 发布说明和回归覆盖"
```

## Verification Checklist

- [ ] Parser tests cover multiple `.http` requests and exact source ranges.
- [ ] Context tests cover request/response switching and standalone fallback.
- [ ] Write-back tests reject stale source content.
- [ ] New actions are visible only in supported contexts.
- [ ] Existing editor actions and standalone tool window remain available.
- [ ] Result copy, diff preview, selection replacement, and `.http` write-back work independently.
- [ ] JWT Secret is not written into output or persisted by the endpoint context.
- [ ] Marketplace description matches only delivered behavior.
- [ ] `./gradlew test buildPlugin --no-daemon` passes when the project build entry is available.
