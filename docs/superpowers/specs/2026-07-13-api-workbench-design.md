# API Workbench 产品设计

## 1. 产品定位

JSON Utilities 不再以“格式转换按钮集合”作为主要产品定位，而是升级为面向 IntelliJ IDEA 后端开发者的“接口数据工作台”。

产品围绕一个接口端点，帮助开发者完成：

1. 查看和理解请求、响应、Token 及数据结构。
2. 根据接口数据生成 Java 等开发产物。
3. 将接口数据落地为 SQL、YAML、Properties 等内容。
4. 在 IDEA 内完成复制、预览、替换和写回，减少跨工具复制粘贴。

产品不依赖外部 AI 服务，首版提供当前 `.http` 请求的轻量执行能力。它不复制 Postman 的完整产品形态，而是把后端开发者最常用的“发送请求、查看响应、继续处理 JSON”留在 IDEA 内完成。

## 2. 目标用户

第一目标用户是使用 IntelliJ IDEA 进行接口开发的后端开发者，优先覆盖 Java/Spring 项目。

典型场景包括：

- 调试 `.http` 文件中的接口请求和响应。
- 根据真实接口响应生成或调整 DTO/VO。
- 从响应中提取嵌套字段、Token Claims 或关键数据。
- 将接口样例转换为 SQL、YAML、Properties 或测试数据。
- 对比接口响应变化，定位字段和类型差异。

## 3. 核心用户流程

### 3.1 从 HTTP Client 请求进入

用户在 `.http` 文件的当前请求上通过右键菜单或快捷入口打开 API Workbench。

插件自动读取当前请求上下文：

- HTTP method
- URL
- Headers
- Query parameters
- Request body
- 环境变量引用
- 当前请求所在文件和文本范围

### 3.2 执行请求或导入响应

用户可以直接发送当前 `.http` 请求。插件在后台执行请求，并展示：

- HTTP 状态码。
- 响应 Headers。
- 请求耗时。
- 响应 Body。

包含未解析 `{{变量}}` 的请求必须在发送前阻止，避免把错误地址或密钥占位符发送到网络。

响应优先通过 HTTP Client 响应编辑器的右键入口导入；如果平台上下文无法直接提供当前响应，则支持从当前编辑器选区导入响应正文。

第一版必须保证“选区导入”可用，不能因为无法读取 HTTP Client 内部响应状态而阻塞核心功能。

### 3.3 处理端点数据

请求和响应都可以作为当前数据源，用户可以切换数据源后执行：

- 清理、格式化、压缩和验证。
- 树形查看、展开/折叠和 JSONPath 查询。
- JWT 解码、生成和验证。
- JSON 与 YAML、Properties、SQL 互转。
- JSON 转 Java DTO/实体类。

### 3.4 输出和回写

所有生成结果统一进入结果区，提供以下出口：

- 复制到剪贴板。
- 预览差异。
- 替换当前编辑器选区。
- 写回 `.http` 文件中当前可定位的请求选区。

默认不直接覆盖原始请求、响应或 Token。用户必须明确选择替换或写回。

## 4. 核心架构

### 4.1 统一端点上下文

新增与数据来源无关的 `EndpointContext` 概念，避免业务服务直接依赖 HTTP Client、OpenAPI 或 Spring PSI。

上下文至少包含：

- `request`: 请求方法、URL、Headers、Query、Body。
- `response`: 状态码、Headers、Body，可为空。
- `activePayload`: 当前正在处理的请求或响应数据。
- `sourceFile`: 来源文件和项目上下文。
- `sourceRange`: 当前数据在编辑器中的范围，可为空。
- `sourceType`: HTTP Client、普通编辑器选区或未来的 OpenAPI/Controller。

### 4.2 上下文适配器

第一版提供两个适配器：

- `HttpFileContextProvider`: 解析 `.http` 文件中的当前请求。
- `EditorSelectionContextProvider`: 从当前编辑器选区创建请求或响应数据上下文。

后续接入 OpenAPI/Swagger 或 Spring Controller 时，只新增适配器，不修改 JSON、JWT、SQL、Java 等处理服务。

### 4.3 工作台与服务层

现有服务层继续作为底层处理引擎：

- `JsonCleaner`、`JsonFormatter`、`JsonPathQuery` 负责数据查看和清理。
- `JsonToJavaConverter` 负责 Java 产物生成。
- `JwtService` 负责 Token 处理。
- `FormatConverter` 负责 YAML/Properties 转换。
- `SqlConverter` 负责 SQL 生成和解析。

`JsonToolWindowPanel` 负责端点上下文展示、操作编排和结果出口，不在 UI 层重复实现转换逻辑。

## 5. 工作台交互

### 5.1 顶部端点摘要

显示当前端点的 method、URL、来源文件和响应状态。没有端点上下文时显示“独立文本模式”。

### 5.2 数据源切换

请求和响应分别作为可选数据源。没有响应时，响应入口显示为空状态和导入选区操作。

### 5.3 操作分组

将现有平铺按钮重新组织为四组：

- **查看分析**：格式化、清理、压缩、验证、树形、JSONPath。
- **生成代码**：Java DTO/实体类。
- **数据落地**：SQL、YAML、Properties。
- **认证处理**：JWT 解码、生成、验证。

只有当前操作需要的参数才显示，例如类名仅在 Java 生成时显示，表名仅在 SQL 操作时显示，Secret 仅在 JWT 操作时显示。

### 5.4 结果出口

结果区同时支持文本结果、结构视图和差异预览。MVP 中的差异预览用于比较原始选区与当前生成结果；端点多个版本之间的结构对比放到后续阶段。错误信息不得覆盖原始输入，也不得静默替换成功结果。

## 6. MVP 范围

第一版必须包含：

- `.http` 当前请求解析。
- 在后台发送当前 HTTP 请求并展示状态码、响应头、耗时和正文。
- 读取 `http-client.env.json` 与 `http-client.private.env.json`，选择环境后替换请求变量。
- 保存最近 20 条无敏感内容的请求元数据，并从源文件最新内容加载重发。
- 当前请求和当前响应的上下文切换。
- 响应编辑器或普通编辑器选区导入。
- 现有 JSON、JSONPath、JWT、Java、SQL、YAML、Properties 能力接入工作台。
- 复制、预览、替换选区和写回当前 `.http` 请求选区。
- 无端点上下文时继续支持独立文本处理。
- 动态参数显示和安全的默认输出策略。

## 7. 非目标

第一版明确不做：

- Postman Collection 的完整导入、管理与团队协作。
- Pre-request/Test Script、云同步、Mock Server 和监控。
- 外部 AI API 或远程数据上传。
- 完整 OpenAPI/Swagger 解析。
- Spring Controller、DTO 的项目级扫描。
- 完整的 Mock Server。
- 修改插件 ID、包名或已有服务层的公共接口。

## 8. 后续迭代

### 8.1 第二阶段：接口产物

- 请求收藏、命名与分组。
- 常用动态变量与 `.http` 内联变量。
- 更可靠的 Java DTO 生成，包括字段注解、集合类型和命名冲突处理。
- JSON Schema 生成和校验。
- 根据响应生成 Mock JSON。
- 生成并写入 `.http` 请求/响应示例区域。

### 8.2 第三阶段：接口定义来源

- OpenAPI/Swagger 导入。
- 批量生成端点上下文、请求样例和响应样例。
- Spring Controller/DTO 关联。

### 8.3 第四阶段：端点对比与维护

- 同一端点多个响应版本对比。
- 字段新增、删除、类型变化和兼容性提示。
- 端点上下文历史和收藏。

## 9. 验收标准

1. 在 `.http` 请求上打开 API Workbench 后，可以看到当前请求方法、URL 和请求数据。
2. 可以从响应编辑器或编辑器选区导入响应，并在请求/响应之间切换。
3. 请求和响应都可以调用现有 JSON、JWT、Java、SQL 和配置处理能力。
4. 生成结果默认只预览，不直接覆盖原文。
5. 用户可以复制结果、替换选区或写回 `.http` 文件。
6. 没有 HTTP 上下文时，旧的独立文本工具仍然可用。
7. 当前 `.http` 请求可以后台发送，响应状态、响应头、耗时和正文可以在工作台查看。
8. 可以选择 IDEA HTTP Client 环境，缺失变量会在联网前一次性提示。
9. 最近请求只保存来源与执行元数据，重发时重新解析源文件。
10. 插件 ID、包名和现有编辑器右键入口保持兼容。

## 10. 发布定位

展示名称可以调整为 `JSON Utilities - API Workbench`，但保留现有插件 ID 和 package 命名。

Marketplace 主描述应从“支持很多格式”调整为：

> 在 IntelliJ IDEA 中围绕 HTTP Client 接口端点查看请求/响应，快速完成 JSON 分析、Java DTO 生成、JWT 处理、SQL 和配置数据落地。
