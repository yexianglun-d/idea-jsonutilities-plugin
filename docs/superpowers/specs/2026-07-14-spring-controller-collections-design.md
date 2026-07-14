# Spring Boot Controller 集合与轻量请求编辑器设计

## 目标

版本 `1.0.6` 在 IDEA 2025.1+ 中扫描项目生产 Java 源码的标准 Spring Controller。用户按类名、全限定名或映射路径搜索并添加整个 Controller，再从方法列表生成可编辑请求草稿。

## 数据边界

- Controller 集合只保存模块、Controller 全限定名和源码路径。
- 项目 workspace 保存 Base URL、公共 Header 模板和集合引用。
- 请求正文、参数实际值、响应正文和会话草稿不持久化。
- `Authorization`、`Cookie`、`Proxy-Authorization`、`X-API-Key` 不允许保存明文值，敏感值必须引用 private HTTP 环境变量。

## 扫描范围

- 支持 `@RestController`、`@Controller`、`@RequestMapping` 及标准 GET/POST/PUT/PATCH/DELETE 映射。
- 合并类级和方法级路径，多 path 和多 method 展开为独立端点；无 method 映射显示为 `ANY`，发送前必须选择具体 Method。
- 参数支持 PathVariable、RequestParam、RequestHeader 和 RequestBody。
- DTO 示例支持基础类型、枚举、数组、集合、Map、Record、普通字段、嵌套 DTO、JsonProperty 和 JsonIgnore。
- 最多递归三层；循环引用使用 `null` 并显示警告。
- Multipart、RequestPart、ModelAttribute、Servlet 参数和无法解析的表达式只提示手工完善，不猜测结构。

## 请求与历史

Controller 与 `.http` 统一转换为 `RequestDraft`，经编辑器修改后再转换为 `HttpRequestSnapshot`，复用既有变量解析和 JDK HTTP Client 执行链路。Controller 历史只保存源码身份与执行元数据，重发时重新解析最新 PSI、Base URL 和 Header 模板；源码身份失效时阻止发送。

## 首版限制

`1.0.6` 不支持 Kotlin Controller、自定义组合注解、继承接口映射、Multipart 请求自动构造、返回 DTO 文档和响应 Schema。
