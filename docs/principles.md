# 技术原理

本文说明自动化工程的核心实现原理，包括 Java Agent 动态注入、与 Oracle Java Web Start 兼容的启动/附加模式、HTTP 控制协议、Swing/AWT 操作、JIDE 组件适配、Fixtures 以及步骤延时机制。

## 1. Java Agent 动态注入

### 1.1 为什么使用 Agent

atdl4j 是一个已启动的独立 GUI 应用，自动化工具需要：

- 不修改 atdl4j 源码或启动脚本即可接入；
- 在目标 GUI 的 JVM 内直接访问 Swing/AWT 组件树；
- 从外部驱动线程安全地向 GUI 发送操作请求。

因此采用 **JDK Attach API + 动态 Java Agent**：

1. 驱动按 `launch-mode` 启动或定位 atdl4j GUI JVM 并取得目标 PID：
   - `DIRECT_JAVA`：直接 `java -cp ... SwingAtdl4jTesterApp`；
   - `WEB_START`：执行 `javaws [args] <jnlp-url>`，由 `TargetProcessLocator` 在新出现进程中匹配目标 JVM；
   - `EXTERNAL_ATTACH`：按 `target-pid` 或 `target-process-match` 定位已运行的 JWS/外部 JVM。
2. 驱动通过 `com.sun.tools.attach.VirtualMachine.attach(pid)` 附加到目标 JVM。
3. 调用 `vm.loadAgent(agentJarPath, agentArgs)`：
   - 默认 `port=0;portFile=<path>`；
   - 配置固定端口时为 `port=<port>`（适合 JWS 沙箱禁止写端口文件的场景）。
4. 目标 JVM 加载 `automation-agent.jar` 并执行 `Agent-Class` 指定的 `agentmain`。
5. `Atdl4jAutomationAgent.agentmain` 启动本地 HTTP 控制服务；动态端口模式写入实际端口。
6. 驱动读取端口文件（或使用固定端口），开始通过 HTTP 驱动 GUI。

Agent 同时提供 `premain`，因此也支持需要时在启动命令中使用 `-javaagent:automation-agent.jar`（当前 Demo 使用动态附加路径）。

### 1.1.1 Java 8 / Web Start 兼容原理

- `automation-agent` 以 `options.release = 8` 编译，class major version 为 52，可被 Java 8 JVM 加载；Driver 仍在 Java 21 运行。
- Agent 内不使用 Java 9+ 语法/API：PID 使用 `ManagementFactory.getRuntimeMXBean().getName()`，不使用 `ProcessHandle`；文件写入使用 `Files.write`，不使用 `Files.writeString`；集合操作不使用 `Stream.toList`。
- `com.sun.net.httpserver` 在 Java 8 JDK 中已存在；Java 21 直接启动模式显式加 `--add-modules jdk.httpserver`，Java 8 JWS 不需要该参数。
- **Java 8 Attach helper**：实测 JDK 21 的 Attach API 客户端对 Java 8u202 JWS 目标执行 `loadAgent` 失败（`Failed to load agent library: 0`）。`AgentAttacher` 会从目标进程路径、`javaws-executable` 或 `java8-home` 解析 Java 8 home（JDK 8 或 JRE 8），并定位 `tools.jar`（JDK 8 的 `lib/tools.jar`，或通过 `atdl4j.java8-tools-jar` 单独指定），再用嵌入的 Java 8 字节码 helper JAR 在该 Java 8 运行时上执行 `VirtualMachine.attach/loadAgent`。
- **JWS 多 AppContext**：JWS 的 Agent HTTP 线程没有应用 AWT `AppContext`，`SwingUtilities`/`ImageIO` 直接调用会失败；Agent 通过反射枚举 `sun.awt.AppContext` 的 `EventQueue`，选择包含 atdl4j 主窗口的应用上下文，并用 `InvocationEvent` 派发所有 Swing/AWT 操作与 PNG 编码。
- **JWS 目标定位**：Oracle 8u202 `javaws.exe` 很快退出并生成 `jp2launcher.exe`；JNLP URL 以 Base64 形式出现在 `jp2launcher` 命令行中，`TargetProcessLocator` 自动加入原文、Base64 与 `jp2launcher` 匹配模式。
- 目标定位、固定端口、URL 策略位置、JWS 权限配置与目标窗口级断言等改造详见 [launch-modes.md](./launch-modes.md)。

### 1.1.2 注入执行流程与细节

1. **构建与 Agent JAR 路径传递**
   - Gradle 的 `:automation-driver:run` / `test` 任务依赖 `:automation-agent:jar`。
   - 驱动启动时通过系统属性 `atdl4j.automation.agent-jar` 获得 `automation-agent-0.1.0-SNAPSHOT.jar` 的绝对路径。
   - `GuiAutomationDemo` 和测试 Fixture 从 `AutomationProperties.getAgentJar()` 读取该路径并交给 `AgentAttacher`。

2. **`AgentAttacher.attach(...)` 的准备步骤**
   - 校验 Agent JAR 存在。
   - 动态端口模式下先删除旧的 `agent-port.txt`，避免读到上一次运行残留端口。
   - 生成 `agentArgs`：
     - 默认：`port=0;portFile=<output-dir>/agent-port.txt`；
     - `atdl4j.agentPort > 0`：`port=<fixedPort>`。
   - 根据配置和目标进程信息确定是否使用 JDK 8 Attach helper。

3. **Java 8 Attach helper 的解析与调用**
   - Java 8 home 解析顺序：`atdl4j.java8Home` → `javaws-executable` 所在目录 → 驱动 Java 可执行路径 → 目标进程可执行路径（`ProcessHandle.info().command()`）。
   - Java 8 home 判定标准：目录存在 `bin/java(.exe)`，且存在 `lib/rt.jar`（JRE 8）或 `lib/tools.jar`（JDK 8）；因此 `java8-home` 既可以是 JDK 8，也可以是 JRE 8。
   - `tools.jar` 解析顺序：`atdl4j.java8ToolsJar`（文件路径，或包含 `lib/tools.jar` 的 JDK 目录）→ `<java8-home>/lib/tools.jar` → `<java8-home>/../lib/tools.jar`（JDK 的 `jre` 子目录布局）→ 其他候选路径推导出的 Java 8 home 下的 `lib/tools.jar`。
   - 当 `java8-home` 指向 JRE 8 且未找到 `tools.jar` 时，记录警告并回退到驱动 JDK 21 的 Attach API（对 Java 8u202 目标会失败）；使用 `atdl4j.java8ToolsJar` 指向任意 JDK 8 的 `tools.jar` 即可启用 helper。
   - helper JAR 作为资源 `/java8-attach-helper.jar` 嵌入在 driver 中，首次使用时提取到临时目录；可通过系统属性 `atdl4j.automation.java8-attach-helper-jar` 覆盖。
   - 实际命令行：
     ```text
     <java8-home>\bin\java.exe -cp <java8-attach-helper.jar>;<tools.jar> \
       org.atdl4j.automation.attach.Java8AttachHelper <pid> <agentJar> <agentArgs>
     ```
   - helper 内部执行 Java 8 版本的 `VirtualMachine.attach(pid)` → `loadAgent(agentJar, agentArgs)` → `detach()`；helper 进程默认 15 秒超时。

4. **JDK 21 直接附加路径**
   - 未解析到 JDK 8 时，驱动使用自身的 JDK Attach API：
     ```java
     VirtualMachine vm = VirtualMachine.attach(Long.toString(pid));
     try {
         vm.loadAgent(agentJar.toAbsolutePath().toString(), agentArgs);
     } finally {
         vm.detach();
     }
     ```

5. **重试、端口发现与失败处理**
   - `AgentAttacher` 在 `startup-timeout-seconds`（默认 30 秒）内循环尝试注入，每次失败后等待 250ms 重试。
   - 若目标 GUI 进程提前退出，立即抛出异常并携带退出码。
   - 固定端口模式注入成功后直接返回端口；动态端口模式轮询 `agent-port.txt`（100ms 间隔）直至获得端口。
   - 超时错误会聚合最后一次异常；若错误信息包含 `Failed to load agent library`，提示配置 `atdl4j.java8-home`，并在使用 JRE 时同时配置 `atdl4j.java8-tools-jar`。

6. **Agent 端启动与幂等保护**
   - `Atdl4jAutomationAgent.agentmain(String, Instrumentation)` 解析 `AgentOptions`（默认 `host=127.0.0.1`、默认端口 `18650`）。
   - 通过静态锁保证重复 attach 不会启动第二个 HTTP Server。
   - 启动 `AutomationHttpServer` 后写入端口文件（仅动态端口模式），并输出监听日志。

7. **注入后的连接与生命周期**
   - 驱动创建 `AgentClient` 连接 `127.0.0.1:<port>`，轮询 `GET /health` 直至返回 `UP`。
   - 之后所有 GUI 操作均通过 `AgentClient` 的 localhost HTTP 请求完成。
   - `DIRECT_JAVA` / `WEB_START` 由驱动管理进程生命周期，结束时可通过 `POST /exit` 让目标 JVM 退出；`EXTERNAL_ATTACH` 不强制终止外部目标进程。
   - 驱动注册 shutdown hook，异常退出时清理其启动的 GUI 进程树。

完整链路可概括为：

```text
Driver 启动/定位 GUI 进程 PID
  → AgentAttacher 构造 agentArgs
  → JDK 21 Attach API（或 Java 8 java.exe + tools.jar + java8-attach-helper.jar）
  → VirtualMachine.attach(pid).loadAgent(agentJar, args)
  → 目标 JVM 执行 Atdl4jAutomationAgent.agentmain
  → Agent 启动 127.0.0.1 HTTP 服务并写端口文件
  → Driver 读取端口并轮询 GET /health
  → AgentClient 通过 HTTP 驱动 GUI
```

### 1.2 Agent JAR 的 Manifest

`automation-agent/build.gradle` 生成：

```text
Manifest-Version: 1.0
Premain-Class: org.atdl4j.automation.agent.Atdl4jAutomationAgent
Agent-Class: org.atdl4j.automation.agent.Atdl4jAutomationAgent
Can-Redefine-Classes: true
Can-Retransform-Classes: true
```

Agent 内部保存 `Instrumentation` 引用，并通过 `/agent/info` 暴露：

- 是否支持 class retransform / redefine；
- 目标 JVM 中已加载的 `org.atdl4j.*` 类数量（用于确认注入目标正确）；
- JVM/JDK/OS 信息与 PID。

> 当前 Agent 使用 `Instrumentation` 提供的运行时能力与类加载信息，不依赖字节码增强来进行组件操作；组件操作直接发生在目标 JVM 的 EDT 上。

### 1.3 端口协商与健康检查

- Agent 参数 `port=0` 表示由操作系统分配空闲端口；`port=<n>` 表示使用固定端口。
- Agent 启动 `HttpServer` 后，动态端口模式将 `server.getAddress().getPort()` 写入 `portFile`。
- 驱动等待端口文件出现（固定端口模式直接使用），再轮询 `GET /health` 确认 `{"status":"UP"}`。
- `AgentAttacher` 对 `attach/loadAgent` 有重试逻辑，以覆盖目标 JVM 初始化尚未完成或端口文件尚未写出的短暂窗口。

### 1.4 Agent 自包含

Agent 仅依赖 JDK：

- `java.lang.instrument`
- `com.sun.net.httpserver`
- Swing/AWT
- Java 8 可用的 `java.lang.management`、`java.nio.file` 等

不引入 Jackson/JIDE/atdl4j 编译依赖，避免向目标进程注入额外类或依赖冲突。JIDE 组件按 `JSpinner` 通用父类处理，AWT 组件使用 AWT/Swing 基类处理。

## 2. 本地 HTTP 控制 API

### 2.1 服务与协议

- 绑定地址：`127.0.0.1`
- 默认端口：`18650`（动态附加时使用 `port=0` 随机端口）
- 请求/响应：JSON（截图接口返回 `image/png`）
- 线程池：4 个 daemon 线程
- 成功响应：`{"success":true}`
- 失败响应：`{"success":false,"error":"..."}`，HTTP 状态码 `400` / `404` / `405` / `409` / `500`

### 2.2 组件树快照

`GET /snapshot?window=w0` 遍历 `Window.getWindows()` 与 `Container.getComponents()`，生成扁平组件列表。

每个组件包含：

| 字段 | 说明 |
| --- | --- |
| `id` | 组件路径 ID，例如 `w0/0/1/2`（窗口结构变化后会变化） |
| `role` | 简单类名，例如 `JButton`、`JCheckBox`、`JComboBox`、`DateSpinner` |
| `className` | 完整类名，例如 `com.jidesoft.spinner.DateSpinner` |
| `text` | 可见文本：按钮/标签文本、文本框内容、下拉框当前项、JSpinner 编辑器文本 |
| `name` | Swing `Component.getName()`，atdl4j 常用格式：`c_ControlId/text`、`c_ControlId/button/e_Open`、`c_ControlId/timeclock` |
| `borderTitle` | 自身或祖先 `TitledBorder` 的标题，例如 `Load FIXatdl XML File`、`Validation` |
| `toolTip` | 提示文本 |
| `enabled` / `visible` / `showing` | 组件状态 |
| `selected` | `AbstractButton` 是否选中 |
| `editable` | 文本组件/下拉框/Spinner 是否可编辑 |
| `items` | `JComboBox`/`JList` 的条目列表 |
| `layout` | 容器使用的布局管理器类名（如果存在） |
| `awtType` | AWT 基础类型：`java.awt.Window` / `java.awt.Container` / `java.awt.Component` |
| `x` / `y` / `width` / `height` | 相对父容器的布局边界 |
| `background` | 背景色 `#rrggbb`（可空） |

窗口信息（`/windows`、`/snapshot.window`）包含标题、类名、显示状态、位置尺寸、layout、`awtType=java.awt.Window`。

### 2.3 组件选择器

Selector 通过查询参数组合匹配条件：

- `id`：精确匹配路径 ID
- `window`：`w0` 形式窗口 ID，或窗口标题/标题片段
- `role`：简单类名精确匹配
- `roleContains`：简单类名包含
- `className`：完整类名精确匹配
- `classNameContains`：完整类名包含
- `text` / `textContains`：可见文本精确/包含匹配
- `name` / `nameContains`：`Component.getName()` 精确/包含匹配
- `borderTitle` / `borderTitleContains`：最近 `TitledBorder` 标题精确/包含匹配
- `index`：多个匹配时的 0 基索引，默认 0

匹配在窗口树中按深度优先顺序遍历。找不到返回 404；动作类型不符返回 400；组件禁用时点击/选择返回 409。

### 2.4 EDT 线程安全

所有 Swing/AWT 访问都在事件调度线程（EDT）执行：

- Agent HTTP 线程调用 `GuiAutomationService`。
- 服务用 `SwingUtilities.invokeAndWait` 将动作提交到 EDT，等待执行完成后返回。
- 如果当前已在 EDT，则直接执行。
- 动作内抛出的 `ApiException` 会保留 HTTP 状态码返回给驱动端。

这避免了直接从 HTTP 线程修改 Swing 组件导致的线程安全问题。

## 3. Swing/AWT 组件操作原理

### 3.1 文本输入（`/setText`）

找到目标 `javax.swing.text.JTextComponent` 后，在 EDT 调用 `setText(value)`。
对 atdl4j 的文件选择框，文本设置完成后由 `/pressKey` 触发 `ENTER`。

### 3.2 按键（`/pressKey`）

当前实现直接调用组件上注册的 `java.awt.event.KeyListener`：

- 生成 `KeyEvent(KEY_PRESSED/KEY_RELEASED)`；
- 对每个 `KeyListener` 调用 `keyPressed` / `keyReleased`。

原因说明见 [notes-and-limitations.md](./notes-and-limitations.md)：在已附加的后台 GUI 中，对无原生键盘焦点的组件调用 `Component.dispatchEvent(KeyEvent)` 可能阻塞 EDT，因此改为直接触发现有监听器。atdl4j 文件选择框使用 `KeyAdapter` 监听 `VK_ENTER` 加载 FIXatdl 文件，正好适用。

### 3.3 点击（`/click`）

要求目标组件是 `AbstractButton` 且 `enabled`：

- 在 EDT 调用 `button.doClick()`；
- 触发 ActionListener / ItemListener 等 Swing 模型事件；
- 普通按钮执行动作，复选框/单选按钮执行切换。

### 3.4 勾选（`/select`）

要求目标是 `AbstractButton`：

- 当前 `isSelected()` 与目标值不同时调用 `doClick()`；
- 相同则不做动作，避免重复触发事件。

atdl4j 的 CheckBoxList、可选 Clock 的 enable checkbox、Enable/disable 复选框均通过该操作驱动。

### 3.5 下拉框（`/selectCombo`）

要求目标是 `JComboBox`：

- 按 `value` 字符串匹配条目，或按 `index` 选择；
- 在 EDT 调用 `setSelectedIndex(...)`，触发 ItemEvent/ItemListener。

### 3.6 JSpinner / JIDE DateSpinner（`/setSpinnerValue`）

JIDE `com.jidesoft.spinner.DateSpinner` 继承 `javax.swing.JSpinner`，Agent 按 JSpinner 通用方式操作：

- 若编辑器为 `JSpinner.DateEditor`：从 `dateEditor.getFormat()` 获取 `DateFormat`，将输入字符串解析为 `Date` 后调用 `spinner.setValue(date)`；
- 若编辑器为 `JSpinner.NumberEditor`：使用 `NumberFormat` 解析数字并设置；
- 若当前模型值为 `String` 或 `null`：直接设置字符串；
- 其他不支持的类型返回 400。

快照中 `text` 字段对 JSpinner 取编辑器文本（`JSpinner.DefaultEditor.getTextField().getText()`），因此驱动端可回读 JIDE DateSpinner 的格式化显示值。

### 3.7 截图（`/screenshot`）

- 在 EDT 创建与窗口等大的 `BufferedImage`；
- `window.printAll(graphics)` 离屏渲染；
- 通过 `ImageIO.write(..., "png", ...)` 输出 PNG 字节流。

截图不依赖系统屏幕捕获，但可能缺少原生窗口装饰/系统特效，详见限制文档。

### 3.8 关闭窗口（`/closeWindow`）与退出（`/exit`）

- `closeWindow`：在 EDT 向窗口派发 `WindowEvent.WINDOW_CLOSING`，必要时 `dispose()`；由于 atdl4j `JFrame` 设置了 `DISPOSE_ON_CLOSE`，窗口会被释放，但 JVM 可能仍因 EDT/Agent 线程存活。
- `exit`：返回响应后，由独立线程短暂等待，停止 HTTP Server 并 `System.exit(code)`。

## 4. JIDE 组件适配原理

atdl4j 的 FIXatdl `ClockT` 在 Swing 中默认映射到 `org.atdl4j.ui.swing.widget.SwingJideClockWidget`，内部使用：

- `com.jidesoft.spinner.DateSpinner` 作为日期控件和/或时间控件；
- 控件名分别为 `<controlId>/dateclock`、`<controlId>/timeclock`；
- 可选 Clock 还包含 `<controlId>/enablebutton` 复选框。

驱动端 Fixtures：

- `JideDateSpinnerFixture`：要求组件 `className` 精确为 `com.jidesoft.spinner.DateSpinner`，按格式 `dd.MM.yyyy` / `HH:mm:ss` 设置并回读；
- `JideClockControlFixture`：组合 enable checkbox + date/time spinner，支持启用、设置日期/时间、校验 JIDE 类型。

atdl4j 行为注意点（测试中已体现）：

- `Atdl4jOptions.showDateInputOnTimestampClockControl` 默认 `false`，所以 `Example Clock Tests.xml` 的 Timestamp Clock 默认只显示 `timeclock`，日期默认取当天（`useNowAsDate`）。
- 为同时覆盖日期与时间 JIDE spinner，测试使用自定义策略 `automation-driver/src/test/resources/fixtures/jide-clock-strategy.xml`（`LocalMktDate_t` + `UTCTimeOnly_t`）。
- atdl4j `DateTimeConverter` 输出 FIX 时统一转换为 UTC；测试按系统时区计算期望 UTC 值，不硬编码东八区结果。

## 5. AWT 能力适配原理

atdl4j Swing UI 构建在 AWT 基础类之上：

- 顶层窗口 `JFrame` 的 `awtType` 为 `java.awt.Window`；
- 面板/按钮/文本框等 Swing 组件继承 `JComponent -> Container`，`awtType` 为 `java.awt.Container`；
- 布局管理器使用 `java.awt.GridBagLayout`、`java.awt.BorderLayout`、`java.awt.GridLayout`、`javax.swing.SpringLayout`；
- 事件使用 AWT 的 `ActionListener`、`ItemListener`、`KeyListener`、`MouseListener`、`WindowEvent`；
- `SwingNullableSpinner` 使用 AWT `Color.white` / `Color.red` 表示格式化校验状态。

驱动端 Fixtures：

- `AwtWindowFixture`：验证 `java.awt.Window` 基类、显示状态、正尺寸，使用 `WINDOW_CLOSING` 事件关闭窗口；
- `AwtContainerFixture`：验证布局管理器存在、容器已布局（正尺寸且 showing）、子组件在父容器边界内；
- `AwtComponentFixture`：按 id/name/role/text 定位并触发 AWT Item/Action 事件、设置文本、读取背景色等。

测试覆盖：

- 布局/容器/窗口事件：`AwtFixtureTest.awtWindowContainerLayoutsAndWindowEvent`
- AWT ItemEvent 驱动 Enable/disable 禁用/启用控件：`AwtFixtureTest.awtItemEventTogglesWidgetEnablement`
- 文件加载依赖 AWT `KeyListener`，校验输出/取消依赖 `ActionListener`（在 Fixtures/Demo 流程中使用）

## 6. Fixtures 与等待策略

### 6.1 Atdl4jGuiFixture

`Atdl4jGuiFixture` 是自定义测试生命周期 Fixture，负责：

1. 解析 `agent jar` 和输出目录；
2. 按 `launch-mode` 启动或定位 GUI 进程；
3. 动态注入 Agent（支持固定端口）；
4. 等待 `/health` 与 atdl4j 窗口（200ms 轮询 + 超时；按标题包含 `atdl4j`、`showing=true` 且排除 Java 控制台窗口匹配，不假设窗口 ID 为 `w0`）；
5. `loadStrategy` / `loadStrategyLocation`：设置文件框路径或 URL，触发 ENTER，轮询策略下拉框出现目标策略；
6. `validateOutput`：点击 Validate Output 并读取 Validation 区域文本框；
7. `saveScreenshot`：保存 PNG；
8. `closeWindowViaCancel` / `isAtdl4jWindowOpen`：点击 Cancel 并等待**目标 atdl4j 窗口消失**（不要求 `windows()` 全空）；
9. `close`：仅在 `exit-on-close` 生效时发送 `/exit`；外部附着进程默认保留且不强制销毁。

### 6.2 轮询等待

- 驱动端等待条件使用固定 200ms 轮询间隔，带总超时（默认 30 秒启动超时）。
- HTTP GET 请求超时较短（最多 5 秒）；POST 动作超时使用 `action-timeout-seconds`（默认 20 秒）。
- Agent 动作在 EDT 上同步执行，因此动作返回后通常不需要额外等待即可断言。

### 6.3 资源清理

- `Atdl4jGuiFixture` 实现 `AutoCloseable`，测试使用 try-with-resources。
- `GuiProcess.close` 对驱动管理的进程（直接启动或 JWS 启动器）先销毁子进程及其后代，再 `destroyForcibly`；对 `EXTERNAL_ATTACH` 外部进程为空操作（绝不强杀）。
- `GuiProcessLauncher` 对驱动启动的进程注册 JVM shutdown hook，驱动异常退出时尽量回收；外部附着模式不注册销毁动作。
- `atdl4j.automation.exit-on-close=false` 时，Fixture/Demo 只关闭 GUI 窗口，不发送 `/exit`；用于观察或保留目标应用。

## 7. 可配置步骤延时与操作日志

### 7.1 配置

- Spring 配置：`atdl4j.automation.step-delay-millis`，默认 `500`（`application.properties`）。
- 驱动 `AgentClient` 构造时接收 `Duration stepDelay`。
- `GuiAutomationDemo` 与 `Atdl4jGuiFixture` 均从 `AutomationProperties` 读取并传入。

### 7.2 行为

每次成功的 `POST` 动作（`/click`、`/setText`、`/pressKey`、`/select`、`/selectCombo`、`/setSpinnerValue`）执行后：

1. 输出 INFO 日志：

   ```text
   [automation-step] POST /select {window=w0, name=c_OpenClose/button/e_Open, selected=true} (next step in 500 ms)
   ```

2. 若延时 > 0，则 `Thread.sleep(delay)`。

`/exit` 和 `/closeWindow` 不延时，避免关闭流程被拖延。

### 7.3 Gradle 覆盖

- Demo：
  - 默认取 `application.properties` 的 `500`；
  - 传入 `"-Patdl4j.stepDelayMillis=1000"` 时，`run` 任务将其转为系统属性覆盖默认值。
- 测试：
  - `test` 任务默认传入 `atdl4j.automation.step-delay-millis=0`，保持测试速度；
  - 同样可用 `"-Patdl4j.stepDelayMillis=..."` 覆盖，以便观察测试步骤。
- 测试手动构造 `AutomationProperties` 时会读取该测试系统属性。
