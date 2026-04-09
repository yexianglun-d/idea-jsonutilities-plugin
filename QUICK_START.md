# 快速开始指南

## 🚀 5 分钟上手 JSON Utilities

### 安装插件

1. 构建插件：
   ```bash
   ./gradlew runIde
   ./gradlew buildPlugin
   ```

2. 在 IntelliJ IDEA 中安装：
   - `Settings/Preferences` → `Plugins` → ⚙️ → `Install Plugin from Disk...`
   - 选择 `build/distributions/json-util-1.0.zip`
   - 重启 IDE

### 第一次使用

#### 方式 1：右键菜单（最常用）

1. 在任意编辑器中选中这段混乱的 JSON：
   ```
   {"name":"John","age":30,"hobbies":["reading","coding"]}
   ```

2. 右键点击选中的文本

3. 选择 **JSON Utilities** → **格式化 JSON**

4. 立即看到美化的结果：
   ```json
   {
     "name": "John",
     "age": 30,
     "hobbies": [
       "reading",
       "coding"
     ]
   }
   ```

#### 方式 2：工具窗口

1. 打开右侧工具栏的 **JSON Utilities** 窗口

2. 在输入框粘贴 JSON

3. 点击工具栏按钮：
   - **格式化** - 美化 JSON
   - **压缩** - 压缩 JSON
   - **清理修复** - 自动修复错误
   - **解转义** - 解除转义
   - **转义** - 转义 JSON
   - **验证 JSON** - 检查格式
   - **JSON → YAML / Properties / Java**
   - **JSONPath 查询**
   - **JWT 解码 / 生成 / 验证**
   - **SQL ⇌ JSON / CREATE TABLE**

4. 直接在顶部填写类名、表名、JSONPath、JWT Secret、过期时间等参数

5. 查看输出结果和树形视图

#### 方式 3：智能提示

1. 选中 JSON 文本

2. 按 `Alt + Enter` (Windows/Linux) 或 `⌥ + ⏎` (Mac)

3. 选择建议的操作

### 常见场景示例

#### 场景 1：处理 API 日志中的转义 JSON

**你复制的内容：**
```
[2024-01-15 10:30:45] Response: "{\"status\":\"success\",\"data\":{\"id\":123}}"
```

**操作：**
1. 选中 `"{\"status\"...` 这部分
2. 右键 → JSON Utilities → 解转义 JSON
3. 右键 → JSON Utilities → 格式化 JSON

**结果：**
```json
{
  "status": "success",
  "data": {
    "id": 123
  }
}
```

#### 场景 2：修复配置文件中的 JSON

**错误的 JSON：**
```javascript
{
  'database': {
    'host': 'localhost',  // 数据库主机
    'port': 3306,
  }
}
```

**操作：**
1. 选中全部内容
2. 右键 → JSON Utilities → 格式化 JSON

**结果：**
自动修复单引号、移除注释和尾部逗号

#### 场景 3：解码 URL 参数中的 JSON

**URL 中的参数：**
```
?data=%7B%22userId%22%3A123%2C%22action%22%3A%22login%22%7D
```

**操作：**
1. 选中编码的部分
2. 右键 → JSON Utilities → 格式化 JSON

**结果：**
自动识别并解码

### 快捷键（可自定义）

| 操作 | 默认快捷键 | 说明 |
|------|-----------|------|
| 格式化 JSON | - | 可在设置中配置 |
| 智能提示 | `Alt+Enter` / `⌥+⏎` | 系统默认 |

### 格式化设置

1. `Settings/Preferences` → `JSON Utilities`
2. 调整 `JSON 缩进空格数`
3. 编辑器右键菜单、智能提示、工具窗口会共用该设置

### 配置快捷键

1. `Settings/Preferences` → `Keymap`
2. 搜索 "JSON Utilities"
3. 右键设置快捷键

### 提示和技巧

✅ **多次处理**：对于复杂的混乱 JSON，可以多次使用不同的功能
✅ **先验证**：不确定时，先在工具窗口中验证
✅ **树形视图**：使用树形视图快速理解 JSON 结构
✅ **批量操作**：在工具窗口中可以连续执行多个操作

### 支持的功能

- ✅ 格式化压缩的 JSON
- ✅ 压缩格式化的 JSON
- ✅ 解除转义字符
- ✅ 转义 JSON
- ✅ 修复单引号
- ✅ 移除尾部逗号
- ✅ 移除注释
- ✅ URL 解码
- ✅ Base64 解码
- ✅ 树形可视化
- ✅ JSON 验证

### 新功能速览 ⭐

#### JSON 转 Java 实体类
```
选中 JSON → 右键 → JSON Utilities → JSON 转 Java 实体类
→ 输入类名 → 自动生成 Java 代码
```

#### JSON 格式转换
```
JSON → YAML: 选中 JSON → 右键 → JSON 转 YAML
YAML → JSON: 选中 YAML → 右键 → YAML 转 JSON
JSON → Properties: 选中 JSON → 右键 → JSON 转 Properties
Properties → JSON: 选中 Properties → 右键 → Properties 转 JSON
```

#### JSONPath 查询
```
选中 JSON → 右键 → JSONPath 查询
→ 输入表达式（如 $.store.book[*].author）
→ 查看结果
```

### 下一步

- 📖 查看 [README.md](README.md) 了解完整功能和更多使用示例
- 🐛 遇到问题？提交 Issue

---

**现在就开始使用吧！** 🎉
