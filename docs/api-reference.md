# Agent HTTP API 参考

本文档详细说明 `automation-agent` 在目标 GUI JVM 内暴露的 localhost HTTP 控制接口、Selector 规则、快照结构、错误码及调用示例。

## 1. 基本约定

- 监听地址：`127.0.0.1`
- 端口：
  - 动态附加时默认由 `AgentAttacher` 传入 `port=0;portFile=<path>`，Agent 绑定随机端口并写入端口文件；
  - 若驱动配置 `atdl4j.automation.agent-port > 0`，传入 `port=<n>` 使用固定端口，不写端口文件（适合 JWS 沙箱）；
  - 独立使用（如 `-javaagent`）时默认端口 `18650`，可用 `port=<n>` 指定。
- 协议：HTTP/1.1，JSON 请求/响应（截图返回 `image/png`）
- 认证：无（仅限本机可信测试环境）
- 线程池：4 个 daemon 线程
- 动作 API 在 Swing EDT 上同步执行；请求完成时 GUI 状态已更新。

### 1.1 成功响应

```json
{"success":true}
```

### 1.2 错误响应

```json
{"success":false,"error":"错误描述"}
```

| HTTP 状态码 | 含义 |
| --- | --- |
| `200` | 成功 |
| `400` | 参数/Selector/动作类型错误，例如不是 `JButton`、缺少 `value`、无效 `index` |
| `404` | 未找到窗口、组件、下拉项或端点 |
| `405` | HTTP 方法不匹配（GET/POST 用错） |
| `409` | 组件处于禁用状态，无法点击/选择/设置 Spinner |
| `500` | Agent 内部未预期异常（会输出堆栈到 GUI 进程 stderr） |

## 2. 查询接口

### 2.1 GET `/health`

Agent 健康检查。

响应示例：

```json
{
  "status": "UP",
  "agent": "atdl4j-automation-agent",
  "pid": 27260,
  "port": 13203,
  "attachedAt": 1798384921000
}
```

### 2.2 GET `/agent/info`

Agent 与目标 JVM 信息，用于确认注入目标与 Instrumentation 能力。

响应示例：

```json
{
  "agent": "atdl4j-automation-agent",
  "pid": 27260,
  "javaVersion": "21.0.13",
  "javaVendor": "Eclipse Adoptium",
  "osName": "Windows 11",
  "attachedAt": 1798384921000,
  "atdl4jLoadedClassCount": 128,
  "instrumentation": {
    "available": true,
    "canRedefineClasses": true,
    "canRetransformClasses": true
  }
}
```

### 2.3 GET `/windows`

返回所有 `isDisplayable()` 的顶层窗口。

响应示例：

```json
{
  "windows": [
    {
      "id": "w0",
      "title": "atdl4j - The Open-Source Java Solution for FIXatdl (Swing)",
      "role": "JFrame",
      "className": "javax.swing.JFrame",
      "visible": true,
      "showing": true,
      "x": 320,
      "y": 120,
      "width": 475,
      "height": 500,
      "layout": "java.awt.BorderLayout",
      "awtType": "java.awt.Window"
    }
  ]
}
```

### 2.4 GET `/snapshot?window=<window>`

返回窗口信息 + 扁平组件列表（深度优先顺序，不包含窗口根节点自身，顶层子组件从 `w0/0` 开始）。

`window` 参数省略时选择主窗口（优先 showing、有标题的 `Frame`）。

响应结构：

```json
{
  "window": {
    "id": "w0",
    "title": "atdl4j - The Open-Source Java Solution for FIXatdl (Swing)",
    "role": "JFrame",
    "className": "javax.swing.JFrame",
    "visible": true,
    "showing": true,
    "x": 320,
    "y": 120,
    "width": 475,
    "height": 500,
    "layout": "java.awt.BorderLayout",
    "awtType": "java.awt.Window"
  },
  "components": [
    {
      "id": "w0/0/1/0/3/0/1",
      "role": "JTextField",
      "className": "javax.swing.JTextField",
      "text": "E:\\repos\\atdl4j-4.0.1\\src\\test\\resources\\Example CheckBoxList.xml",
      "name": null,
      "borderTitle": "Load FIXatdl XML File",
      "toolTip": null,
      "enabled": true,
      "visible": true,
      "showing": true,
      "layout": null,
      "awtType": "java.awt.Container",
      "x": 16,
      "y": 8,
      "width": 420,
      "height": 26,
      "background": "#ffffff",
      "selected": false,
      "editable": true
    }
  ]
}
```

组件字段：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | string | 树路径 ID，`w0/0/1/...`；结构变化后会变化 |
| `role` | string | 简单类名，如 `JButton`、`JCheckBox`、`JComboBox`、`DateSpinner` |
| `className` | string | 完整类名，如 `com.jidesoft.spinner.DateSpinner` |
| `text` | string/null | 按钮/标签文本、文本框值、下拉框当前项、JSpinner 编辑器文本 |
| `name` | string/null | `Component.getName()`；atdl4j 常用 `c_X/text`、`c_X/button/e_Open`、`c_X/dateclock`、`c_X/timeclock`、`c_X/enablebutton` |
| `borderTitle` | string/null | 自身或最近祖先 `TitledBorder` 标题 |
| `toolTip` | string/null | `JComponent.getToolTipText()` |
| `enabled` | boolean | `Component.isEnabled()` |
| `visible` | boolean | `Component.isVisible()` |
| `showing` | boolean | `Component.isShowing()` |
| `layout` | string/null | 容器 `LayoutManager` 类名（非容器为 null） |
| `awtType` | string | `java.awt.Window` / `java.awt.Container` / `java.awt.Component` |
| `x` / `y` | int | 相对父容器位置 |
| `width` / `height` | int | 组件尺寸 |
| `background` | string/null | 背景色 `#rrggbb`（null 表示未设置） |
| `selected` | boolean | `AbstractButton` 是否选中 |
| `editable` | boolean | 文本组件/下拉框是否可编辑；JSpinner 为 `isEnabled()` |
| `items` | string[] | 仅 `JComboBox`/`JList` 存在 |

### 2.5 GET `/screenshot?window=<window>`

返回指定窗口的 PNG 字节流，`Content-Type: image/png`。

实现：EDT 上 `window.printAll(Graphics)` 到 `BufferedImage`，`ImageIO.write(..., "png")`。

限制：离屏渲染，不含系统原生边框特效/其他弹窗/右键菜单；详见 [notes-and-limitations.md](./notes-and-limitations.md)。

## 3. 动作接口（POST）

所有动作接口返回 `{"success":true}` 或错误 JSON。

### 3.1 POST `/click`

点击 `AbstractButton`（`JButton`、`JCheckBox`、`JRadioButton` 等）。

- 参数：Selector
- 前置：组件必须实现 `AbstractButton` 且 `enabled`
- 行为：EDT 上调用 `button.doClick()`

示例：

```text
POST /click?window=w0&role=JButton&text=Validate%20Output
```

### 3.2 POST `/setText`

设置文本组件内容。

- 参数：Selector + `value`
- 前置：组件必须实现 `JTextComponent`
- 行为：EDT 上 `textComponent.setText(value)`；`value` 可为空字符串

示例：

```text
POST /setText?window=w0&roleContains=TextField&borderTitle=Load%20FIXatdl%20XML%20File&value=E%3A%5Cpath%5CExample.xml
```

### 3.3 POST `/pressKey`

向组件注册的 `KeyListener` 派发按键事件。

- 参数：Selector + `key`
- 支持按键：`ENTER` / `RETURN`、`TAB`、`ESCAPE` / `ESC`、`SPACE`、`UP`、`DOWN`、`LEFT`、`RIGHT`、`BACKSPACE`
- 行为：EDT 上调用组件的 `KeyListener.keyPressed` / `keyReleased`（不经过系统焦点/KeyBindings）
- 前置：组件 `enabled`

示例：

```text
POST /pressKey?window=w0&roleContains=TextField&borderTitle=Load%20FIXatdl%20XML%20File&key=ENTER
```

### 3.4 POST `/select`

设置切换型按钮选中状态。

- 参数：Selector + `selected=true|false`
- 前置：组件必须实现 `AbstractButton` 且 `enabled`
- 行为：状态不同时调用 `doClick()`；状态相同则无操作

示例：

```text
POST /select?window=w0&name=c_OpenClose/button/e_Open&selected=true
```

### 3.5 POST `/selectCombo`

选择 `JComboBox` 条目。

- 参数：Selector + (`value` 或 `index`)
- 前置：组件必须为 `JComboBox`
- 行为：按 `toString()` 精确匹配 `value`，或按索引 `setSelectedIndex(...)`

示例：

```text
POST /selectCombo?window=w0&role=JComboBox&value=Clock%20Tests
POST /selectCombo?window=w0&role=JComboBox&index=0
```

### 3.6 POST `/setSpinnerValue`

设置 `JSpinner` 值（包含 JIDE `DateSpinner`）。

- 参数：Selector + `value`
- 前置：组件必须为 `JSpinner` 且 `enabled`
- 解析规则：
  - `JSpinner.DateEditor`：用 `getFormat().parse(value)` 得 `Date`
  - `JSpinner.NumberEditor`：用 `NumberFormat.parse(value)`
  - 当前模型值为 `String` 或 `null`：直接设置 `value`
  - 其他类型：返回 400
- 行为：`spinner.setValue(parsed)`，触发模型 ChangeEvent

示例（JIDE 日期/时间）：

```text
POST /setSpinnerValue?window=w0&name=c_FixtureDate/dateclock&className=com.jidesoft.spinner.DateSpinner&value=27.12.2026
POST /setSpinnerValue?window=w0&name=c_FixtureTime/timeclock&className=com.jidesoft.spinner.DateSpinner&value=12%3A34%3A56
```

### 3.7 POST `/closeWindow`

派发窗口关闭事件。

- 参数：`window`（可选；省略则主窗口）
- 行为：EDT 上 `window.dispatchEvent(new WindowEvent(window, WINDOW_CLOSING))`，若仍可显示则 `dispose()`

### 3.8 POST `/exit`

停止 Agent HTTP 服务并退出目标 GUI JVM。

- 参数：`code`（可选，默认 0）
- 行为：先返回成功响应，随后在独立线程等待约 250ms，停止 HTTP Server 并 `System.exit(code)`
- 注意：`EXTERNAL_ATTACH` 模式默认不会调用该端点（`exit-on-close=false`），以保留外部 JWS/桌面进程。

## 4. Selector 规则

Selector 通过查询参数传递，至少需要提供一个组件条件（`window` 单独不算组件条件）。

| 参数 | 匹配方式 |
| --- | --- |
| `id` | 与组件路径 ID 精确相等 |
| `window` | 指定窗口：`w0`/`w1`（按当前可显示窗口顺序）或窗口标题精确/包含匹配；用于限定查找窗口 |
| `role` | `component.getClass().getSimpleName()` 精确相等 |
| `roleContains` | 简单类名包含 |
| `className` | `component.getClass().getName()` 精确相等 |
| `classNameContains` | 完整类名包含 |
| `text` | 可见文本精确相等（见快照 `text` 语义） |
| `textContains` | 可见文本包含 |
| `name` | `getName()` 精确相等 |
| `nameContains` | `getName()` 包含 |
| `borderTitle` | 最近 `TitledBorder` 标题精确相等 |
| `borderTitleContains` | 最近 `TitledBorder` 标题包含 |
| `index` | 多个匹配结果中的 0 基索引，默认 0；负数/非法值返回 400 |

匹配顺序：如果不指定 `window`，则遍历所有可显示窗口的组件树；递归顺序为 `Container.getComponents()` 深度优先；匹配结果按遍历顺序编号后取 `index`。

窗口解析：

1. 指定 `w<N>`：取当前 `Window.getWindows()` 过滤 `isDisplayable()` 后的第 N 个窗口；
2. 指定标题：先精确匹配窗口标题，再包含匹配；
3. 未指定：优先第一个 `showing` 且标题非空的 `Frame`，否则第一个 `showing` 窗口，否则第一个可显示窗口。

## 5. 调用示例

### 5.1 PowerShell 调用（本地已附加 Agent）

```powershell
$port = 13203
Invoke-RestMethod "http://127.0.0.1:$port/health"
Invoke-RestMethod "http://127.0.0.1:$port/windows" | ConvertTo-Json -Depth 5
Invoke-RestMethod "http://127.0.0.1:$port/snapshot?window=w0" | ConvertTo-Json -Depth 8
Invoke-RestMethod -Method Post "http://127.0.0.1:$port/click?window=w0&role=JButton&text=Validate%20Output"
```

### 5.2 Java 客户端

驱动端封装在 `AgentClient`：

```java
AgentClient client = new AgentClient("127.0.0.1", port, actionTimeout,
        Duration.ofMillis(properties.getStepDelayMillis()));

client.health();
client.windows();
Snapshot snapshot = client.snapshot("w0");

client.setText(new ComponentSelector().window("w0")
        .roleContains("TextField").borderTitle("Load FIXatdl XML File"), strategyPath);
client.pressKey(new ComponentSelector().window("w0")
        .roleContains("TextField").borderTitle("Load FIXatdl XML File"), "ENTER");

client.click(new ComponentSelector().window("w0").role("JButton").text("Validate Output"));
String fixMessage = client.snapshot("w0").components().stream()
        .filter(c -> c.role().contains("TextField") && "Validation".equals(c.borderTitle()))
        .findFirst().orElseThrow().text();
```

## 6. 典型操作序列

### 6.1 加载 FIXatdl 策略

1. `GET /snapshot` 确认文件框存在（`borderTitle=Load FIXatdl XML File`）
2. `POST /setText` 写入策略 XML 路径
3. `POST /pressKey` `key=ENTER` 触发 `SwingFixatdlFileSelectionPanel` 的 KeyListener
4. 轮询 `GET /snapshot` 直到策略下拉框 `items` 包含目标策略的 `uiRep` 或 `name`

### 6.2 校验并读取 FIX 消息

1. `POST /click` `role=JButton&text=Validate Output`
2. `GET /snapshot` 找到 `borderTitle=Validation` 的 `JTextField`
3. 读取 `text`，FIX 字段间使用 SOH (`\u0001`)，JSON 中会转义为 `\u0001`

### 6.3 操作 JIDE Clock 控件

1. `GET /snapshot` 找到 `name=<controlId>/enablebutton`，`POST /select` 选中
2. `GET /snapshot` 找到 `<controlId>/dateclock` 或 `<controlId>/timeclock`，校验 `className=com.jidesoft.spinner.DateSpinner`
3. `POST /setSpinnerValue` 写入格式化值（`dd.MM.yyyy` 或 `HH:mm:ss`）
4. `POST /click` Validate Output，验证 FIX 输出（注意 UTC 转换）

### 6.4 关闭并退出

1. `POST /click` `text=Cancel`（atdl4j 会 dispose JFrame）
2. `GET /windows` 确认目标 atdl4j 窗口已消失（JWS 场景可能还有其他 splash/console 窗口，不要求列表为空）
3. 若 `exit-on-close` 生效，`POST /exit` 停止 Agent 并结束 GUI JVM；外部附着模式默认保留进程
