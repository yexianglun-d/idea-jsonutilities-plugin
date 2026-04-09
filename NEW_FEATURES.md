# 🎉 JSON Utilities - 新功能使用指南

## ⭐ 新增功能概览

本次更新补齐了高级功能入口，并让工具窗口、JWT 验证、格式化设置、错误提示和转换结果更贴近真实开发场景。

---

## 1️⃣ JSON 转 Java 实体类

### 功能描述
自动将 JSON 转换为标准的 Java 实体类，包含完整的 Getter/Setter 方法，并把嵌套对象生成到同一个可编译的外层类中。

### 使用方法
1. 选中 JSON 文本
2. 右键 → `JSON Utilities` → `JSON 转 Java 实体类`
3. 输入类名（如 `User`）
4. 自动生成 Java 代码

### 示例

**输入 JSON:**
```json
{
  "name": "张三",
  "age": 28,
  "address": {
    "city": "北京",
    "street": "朝阳区"
  },
  "hobbies": ["阅读", "编程"]
}
```

**生成的 Java 代码（节选）:**
```java
import java.util.List;
import java.io.Serializable;

public class User implements Serializable {
    private static final long serialVersionUID = 1L;

    private String name;
    private Integer age;
    private Address address;
    private List<String> hobbies;

    // Getter 和 Setter 方法...
    public static class Address implements Serializable {
        private String city;
        private String street;
        // Getter 和 Setter 方法...
    }
}
```

### 特性
- ✅ 自动识别数据类型（String, Integer, Double, Boolean, List）
- ✅ 支持嵌套对象，自动生成内部类
- ✅ 支持数组和集合
- ✅ 实现 Serializable 接口
- ✅ Java 关键字自动处理

---

## 2️⃣ JSON ⇌ YAML 格式转换

### 功能描述
在 JSON 和 YAML 格式之间无缝转换，适用于配置文件处理。

### 使用方法

#### JSON 转 YAML
1. 选中 JSON 文本
2. 右键 → `JSON Utilities` → `JSON 转 YAML`

#### YAML 转 JSON
1. 选中 YAML 文本
2. 右键 → `JSON Utilities` → `YAML 转 JSON`

### 示例

**JSON:**
```json
{
  "server": {
    "host": "localhost",
    "port": 8080
  },
  "database": {
    "url": "jdbc:mysql://localhost:3306/db",
    "username": "root",
    "password": "123456"
  }
}
```

**转换为 YAML:**
```yaml
server:
  host: localhost
  port: 8080
database:
  url: jdbc:mysql://localhost:3306/db
  username: root
  password: '123456'
```

### 应用场景
- Spring Boot 配置文件转换（application.json ⇌ application.yml）
- Docker Compose 配置
- Kubernetes 配置文件
- CI/CD 配置文件

---

## 3️⃣ JSON ⇌ Properties 格式转换

### 功能描述
在 JSON 和 Properties 格式之间转换，方便处理 Java 配置文件。

### 使用方法

#### JSON 转 Properties
1. 选中 JSON 文本
2. 右键 → `JSON Utilities` → `JSON 转 Properties`

#### Properties 转 JSON
1. 选中 Properties 文本
2. 右键 → `JSON Utilities` → `Properties 转 JSON`

### 示例

**JSON:**
```json
{
  "app": {
    "name": "MyApplication",
    "version": "1.0.0"
  },
  "server": {
    "port": 8080,
    "timeout": 30
  }
}
```

**转换为 Properties:**
```properties
#Generated from JSON
app.name=MyApplication
app.version=1.0.0
server.port=8080
server.timeout=30
```

### 特性
- ✅ 自动扁平化嵌套 JSON
- ✅ 支持数组（使用 `[index]` 表示）
- ✅ 反向转换自动重建结构
- ✅ 类型推断（数字、布尔值）

### 应用场景
- Spring 配置文件转换
- 旧项目迁移
- 配置文件格式统一

---

## 4️⃣ JSONPath 查询功能

### 功能描述
使用强大的 JSONPath 表达式快速定位和提取 JSON 数据。

### 使用方法
1. 选中 JSON 文本
2. 右键 → `JSON Utilities` → `JSONPath 查询`
3. 在对话框中输入 JSONPath 表达式
4. 查看提取的结果

### JSONPath 语法速查

| 表达式 | 说明 | 示例 |
|--------|------|------|
| `$` | 根节点 | `$` |
| `.` | 子节点 | `$.store.book` |
| `..` | 递归搜索 | `$..author` |
| `*` | 通配符 | `$.store.book[*]` |
| `[n]` | 数组索引 | `$.store.book[0]` |
| `[start:end]` | 数组切片 | `$.store.book[0:2]` |
| `[?(@.price < 10)]` | 过滤表达式 | 价格小于10 |
| `[?(@.category == 'fiction')]` | 条件匹配 | 分类为 fiction |

### 常用示例

#### 示例 JSON
```json
{
  "store": {
    "book": [
      {
        "category": "fiction",
        "author": "张三",
        "title": "小说A",
        "price": 8.95
      },
      {
        "category": "fiction",
        "author": "李四",
        "title": "小说B",
        "price": 12.99
      },
      {
        "category": "reference",
        "author": "王五",
        "title": "参考书C",
        "price": 29.99
      }
    ]
  }
}
```

#### 查询示例

1. **获取所有作者:**
   ```
   $.store.book[*].author
   ```
   结果: `["张三", "李四", "王五"]`

2. **获取第一本书:**
   ```
   $.store.book[0]
   ```
   结果: 完整的第一本书对象

3. **获取价格小于10的书:**
   ```
   $.store.book[?(@.price < 10)]
   ```
   结果: 价格 < 10 的所有书

4. **获取所有 fiction 类别的书名:**
   ```
   $.store.book[?(@.category == 'fiction')].title
   ```
   结果: `["小说A", "小说B"]`

5. **获取前两本书:**
   ```
   $.store.book[0:2]
   ```
   结果: 数组的前两个元素

### 应用场景
- API 响应数据提取
- 复杂 JSON 数据分析
- 日志数据查询
- 数据验证和测试

---

## 📊 性能说明

- **JSON 转 Java:** 处理速度快，支持大型 JSON（建议 < 100KB）
- **格式转换:** 即时转换，无延迟
- **JSONPath 查询:** 毫秒级响应，支持复杂查询

---

## 💡 使用技巧

### 技巧 1: 快速生成实体类
复制 API 响应的 JSON，直接转换为 Java 实体类，省去手动编写的时间。

### 技巧 2: 配置文件迁移
使用格式转换功能，快速在 JSON、YAML、Properties 之间切换。

### 技巧 3: 数据调试
使用 JSONPath 查询功能，快速定位复杂 JSON 中的特定数据。

### 技巧 4: 批量操作
在工具窗口中可以连续执行多个操作，并直接填写类名、表名、JSONPath、JWT Secret、过期时间等参数。

---

## 🐛 常见问题

### Q1: JSON 转 Java 生成的类名冲突怎么办？
A: 插件会自动处理 Java 关键字，并在需要时添加下划线前缀。

### Q2: Properties 转 JSON 时数组顺序错乱？
A: Properties 文件本身不保证顺序，建议使用数字索引 `[0]`, `[1]` 明确指定。

### Q3: JSONPath 查询没有结果？
A: 检查路径是否正确，使用插件提供的示例作为参考。

### Q4: YAML 转换后格式不符合预期？
A: 检查原始 YAML 是否符合标准格式，插件会自动优化输出。

---

## 🚀 快速参考

### 右键菜单位置
```
编辑器右键菜单
└── JSON Utilities
    ├── 格式化 JSON
    ├── 压缩 JSON
    ├── ─────────────
    ├── 解转义 JSON
    ├── 转义 JSON
    ├── ─────────────
    ├── JSON 转 Java 实体类 ⭐
    ├── ─────────────
    ├── JSON 转 YAML ⭐
    ├── YAML 转 JSON ⭐
    ├── ─────────────
    ├── JSON 转 Properties ⭐
    ├── Properties 转 JSON ⭐
    ├── ─────────────
    ├── JSONPath 查询 ⭐
    ├── ─────────────
    ├── JWT 解码 / 生成 / 验证 ⭐
    └── SQL ⇌ JSON / CREATE TABLE ⭐
```

---

## 📚 更多资源

- **完整文档:** 查看 [README.md](README.md)
- **快速开始:** 查看 [QUICK_START.md](QUICK_START.md)
- **问题反馈:** 提交 GitHub Issue

---

**享受新功能带来的便利！** 🎉
