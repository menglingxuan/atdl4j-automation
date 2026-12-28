# 测试指南

本文档说明已有测试体系、自定义 Fixtures 使用方法、如何新增 GUI 测试用例以及测试设计注意事项。

## 1. 测试分层

| 层次 | 位置 | 说明 |
| --- | --- | --- |
| Agent 单元测试 | `automation-agent/src/test/java` | 不启动 GUI，测试 JSON 编码、Selector 参数解析等纯逻辑 |
| Driver 单元测试 | `automation-driver/src/test/java` | 不启动 GUI，测试启动模式解析、`exit-on-close` 默认策略、目标进程命令行匹配与外部 PID 解析 |
| GUI 集成测试 | `automation-driver/src/test/java` | 按 launch-mode 启动/附加真实 atdl4j Swing GUI，动态注入 Agent，执行端到端操作与断言 |
| Demo 冒烟 | `automation-driver/src/main/java` + `gradle run` | 非 JUnit 的完整演示流程，便于人工观察操作过程 |

## 2. 已有测试清单

### 2.1 Agent 单元测试

| 测试类 | 覆盖内容 |
| --- | --- |
| `ComponentSelectorTest` | 必须提供组件条件（仅 `window` 报 400）；解析 `index`；拒绝负数 `index` |
| `JsonTest` | 转义 FIX 消息中的控制字符 `\u0001`；引号/反斜杠/换行转义；null 编码 |

### 2.2 Driver 单元测试

| 测试类 | 覆盖内容 |
| --- | --- |
| `LaunchModeTest` | `LaunchMode.parse` 的别名/默认值/非法值；`EXTERNAL_ATTACH` 与 `WEB_START` 的 `exit-on-close` 默认策略与显式覆盖 |
| `TargetProcessLocatorTest` | 命令行大小写不敏感匹配与空模式忽略；默认/自定义模式及 JNLP URL、Base64、`jp2launcher` 合并；显式存活 PID 解析 |
| `AgentAttacherTest` | 检测 JDK 8 / JRE 8 home、`javaws-executable` 路径推导、JRE 8 + 单独 `java8-tools-jar`（文件或 JDK 目录）解析、无 `tools.jar` 时回退；嵌入 Java 8 attach helper 资源存在 |

### 2.3 GUI 集成测试

| 测试类 / 方法 | 覆盖内容 |
| --- | --- |
| `JideClockFixtureTest.operatesJideDateSpinnersThroughCustomClockFixture` | 加载 `fixtures/jide-clock-strategy.xml`；校验 `DateSpinner` 类型与初始禁用状态；通过 Fixture 启用可选 Clock；设置日期 `27.12.2026` / 时间 `12:34:56`；回读显示值；点击 Validate Output；断言 FIX `9992` / `9991`（按系统时区计算 UTC）；保存截图 |
| `AwtFixtureTest.awtWindowContainerLayoutsAndWindowEvent` | 验证 `JFrame` 的 `awtType=java.awt.Window`；验证 `GridBagLayout` / `BorderLayout` 存在；验证关键组件已布局且在父容器边界内；通过 `WINDOW_CLOSING` 事件关闭窗口并验证目标 atdl4j 窗口已消失（`isAtdl4jWindowOpen()==false`） |
| `AwtFixtureTest.awtItemEventTogglesWidgetEnablement` | 验证 Enable/disable 复选框的 AWT ItemEvent/ItemListener：选中后策略控件和策略下拉框禁用，取消后重新启用；保存禁用/启用状态截图 |

### 2.4 测试资源

| 资源 | 说明 |
| --- | --- |
| `automation-driver/src/test/resources/fixtures/jide-clock-strategy.xml` | 自定义测试策略，包含 `LocalMktDate_t` 与 `UTCTimeOnly_t` 两个可选 `Clock_t` 控件，用于覆盖 JIDE date/time `DateSpinner` |
| `Example CheckBoxList.xml` | 默认来自 atdl4j `src/test/resources`，由 Gradle `atdl4j.automation.strategy-file` 注入；用于 Demo 与 AWT 测试 |

## 3. 自定义 Fixtures

### 3.1 生命周期 Fixture：`Atdl4jGuiFixture`

```java
AutomationProperties properties = ...; // 通常从 Gradle 注入的系统属性构造
try (Atdl4jGuiFixture gui = Atdl4jGuiFixture.start(properties)) {
    Snapshot loaded = gui.loadStrategy(strategyFile, "JIDE Clock Fixture");
    ComponentInfo combo = gui.findIn(loaded, "strategy combo",
            c -> "JComboBox".equals(c.role()) && c.items().contains("JIDE Clock Fixture"));
    String fixMessage = gui.validateOutput();
    gui.saveScreenshot("my-test.png");
    gui.closeWindowViaCancel();
}
```

主要方法：

| 方法 | 说明 |
| --- | --- |
| `start(AutomationProperties)` | 启动 GUI、注入 Agent、等待健康与窗口、打印 Agent 信息 |
| `loadStrategy(Path strategyFile, String expectedStrategyName)` | 本地策略文件加载（校验文件存在后委托 `loadStrategyLocation`） |
| `loadStrategyLocation(String strategyLocation, String expectedStrategyName)` | 填写本地路径或 URL 到文件框并 ENTER，轮询策略下拉框，必要时选中目标策略，返回加载后快照 |
| `isAtdl4jWindowOpen()` | 判断是否存在 showing 且标题包含 `atdl4j` 的顶层窗口（JWS 场景不要求所有窗口为空） |
| `snapshot()` / `find(...)` / `findIn(...)` / `findOptional(...)` | 获取快照和查找组件 |
| `validateOutput()` | 点击 Validate Output，读取 Validation 区域文本框内容 |
| `saveScreenshot(String fileName)` | 保存 PNG 到 `outputDir` |
| `await(...)` | 带超时的 200ms 轮询等待 |
| `closeWindowViaCancel()` | 点击 Cancel 并等待目标 atdl4j 窗口消失 |
| `close()` | 仅当 `exit-on-close` 生效时发送 `/exit`；外部附着进程默认保留且不强制销毁 |

### 3.2 JIDE Fixtures

- `JideDateSpinnerFixture`：
  - `requireJideComponent()`：按组件 `name` 查找并校验 `className` 精确为 `com.jidesoft.spinner.DateSpinner`
  - `findOptional()`
  - `valueText()` / `isEnabled()`
  - `setFormattedValue(value)` / `setDate(LocalDate)` / `setTime(LocalTime)`
- `JideClockControlFixture`：
  - 构造参数：`Atdl4jGuiFixture` + `controlId`
  - 自动映射 `controlId + "/dateclock"`（格式 `dd.MM.yyyy`）与 `controlId + "/timeclock"`（格式 `HH:mm:ss`）
  - `enable()` / `disable()` 操作 `controlId + "/enablebutton"`
  - `hasDateSpinner()` / `hasTimeSpinner()` / `verifyJideSpinners()`
  - `setDate(LocalDate)` / `setTime(LocalTime)`

### 3.3 AWT Fixtures

- `AwtWindowFixture`：
  - `requireAwtWindow()`：校验 `awtType=java.awt.Window`、showing、正尺寸
  - `closeWithWindowEvent()`：`/closeWindow` 触发 `WINDOW_CLOSING` 并等待目标 atdl4j 窗口消失
- `AwtContainerFixture`：
  - `containers()` / `layoutManagers()` / `containersWithLayout(...)`
  - `assertLayoutManagerPresent(layout)` 常量：`GRID_BAG_LAYOUT`、`BORDER_LAYOUT`、`GRID_LAYOUT`、`SPRING_LAYOUT`
  - `requireShowingContainerWithLayout(layout)`：返回处于显示且有正尺寸的容器
  - `assertLaidOut(component)` / `assertWithinParentBounds(component)` / `parentOf(component)`
- `AwtComponentFixture`：
  - `byName(name)` / `byRole(role)` / `byRoleAndText(role, text)` / `descendantByRoleContains(ancestor, roleContains)`
  - `refresh(component)`：按 id 重新读取最新快照
  - `setSelected(component, boolean)` / `click(component)` / `setText(component, value)`

## 4. 新增 GUI 测试的推荐步骤

1. **准备策略 XML**
   - 如需特定控件组合，在 `automation-driver/src/test/resources/fixtures/` 下新建 FIXatdl XML；
   - 使用 atdl4j 支持的 `xsi:type`（如 `lay:Clock_t`、`lay:SingleSpinner_t`、`lay:CheckBoxList_t`）和合法 Strategy `name`/`uiRep`。
2. **新建测试类**
   - 放在 `automation-driver/src/test/java/org/atdl4j/automation/fixtures/`；
   - JUnit 5/6 `@Test`，用 try-with-resources 管理 `Atdl4jGuiFixture`。
3. **构造 `AutomationProperties`**
   - 优先复用 `TestAutomationProperties.fromSystemProperties()`，读取 Gradle 注入的启动模式、JWS、目标 PID、Agent 端口、`exit-on-close`、agent jar、输出目录与步骤延时等系统属性；
   - `gui-classpath` / `atdl4j-home` 仅 `DIRECT_JAVA` 需要；JWS 场景可用 `-Patdl4j.strategyFile=<URL>`（或测试专用 `-Patdl4j.jideStrategyLocation=<URL>`）提供目标可访问的策略位置。
4. **定位组件**
   - 优先使用 `name`、`role + text`、`borderTitle`、`className` 等语义定位，避免硬编码 `id`；
   - 自适应控件类时同时校验 `className`/`role`（如 JIDE `DateSpinner`）。
5. **执行操作并断言**
   - 操作后必须用 `refresh`/重新 `snapshot` 读取最新状态；
   - 同时断言 GUI 状态（enabled/selected/text）和业务结果（FIX 输出）；
   - 避免触发模态对话框（无效 XML、JFileChooser、Input And Filter Data 对话框）。
6. **保存截图**
   - `gui.saveScreenshot("xxx.png")` 写入 `build/test-output/`，作为失败/验收证据。
7. **清理**
   - 正常测试由 try-with-resources `close()` 自动清理由驱动启动的 JVM（默认 `exit-on-close=true` 会发送 `/exit`）；
   - `EXTERNAL_ATTACH` 默认 `exit-on-close=false`，只关闭窗口、不退出/不强杀外部进程；测试自身需在结束时停止手工启动的目标进程（如果由测试脚本管理）。
8. **运行**
   ```powershell
   gradle :automation-driver:test --offline --console=plain --tests "org.atdl4j.automation.fixtures.MyNewTest"
   ```

## 5. 测试设计准则

- **不硬编码时区**：atdl4j 的日期/时间 FIX 线值按 UTC 输出；期望值使用 `ZoneId.systemDefault()` 动态计算（参考 `JideClockFixtureTest`）。
- **不依赖绝对组件 `id`**：树重建后 `id` 会变化；需要稳定查找时用 `name`/`className`/`text`/`borderTitle`。
- **等待而非 sleep**：使用 `Atdl4jGuiFixture.await(...)` 或 Fixture 内部轮询，超时可调；不要用固定长 `Thread.sleep` 等待加载。
- **避免模态阻塞**：不要点击 `...`（JFileChooser）、`Input And Filter Data`（模态 JDialog）或让校验抛出模态异常；若必须测试，需先扩展 Agent 模态处理能力。
- **聚焦行为**：每个测试覆盖一个明确功能点（JIDE 组件、AWT 布局/事件、CheckBoxList 等），失败时通过截图 + 步骤日志定位。
- **测试独立**：每个测试启动独立 GUI 进程；测试顺序不应相互依赖。
- **顺序执行**：默认不要开启并行测试；动态端口模式下避免多个 Fixture 共用 `output-dir/agent-port.txt`，固定端口模式则为每个目标分配独立端口。

## 6. 测试配置与执行

- 测试任务默认步骤延时 `0`：
  ```powershell
  gradle :automation-driver:test --offline --console=plain
  ```
- 慢速观察测试步骤：
  ```powershell
  gradle :automation-driver:test --rerun-tasks --offline --console=plain "-Patdl4j.stepDelayMillis=500"
  ```
- 调整启动/动作超时（通过 `application.properties` 或系统属性）：
  - `atdl4j.automation.startup-timeout-seconds`（默认 30）
  - `atdl4j.automation.action-timeout-seconds`（默认 20）
- 外部/JWS 目标测试示例（PowerShell 中 `-P` 属性加引号）：
  ```powershell
  # 附加到已启动的目标 JVM（默认测试步骤延时仍为 0）
  gradle :automation-driver:test --offline --console=plain `
    "-Patdl4j.launchMode=EXTERNAL_ATTACH" `
    "-Patdl4j.targetPid=12345" `
    "-Patdl4j.agentPort=19000"
  # WEB_START 模式（需 Oracle JDK 8 javaws）
  gradle :automation-driver:test --offline --console=plain `
    "-Patdl4j.launchMode=WEB_START" `
    "-Patdl4j.jnlpUrl=http://localhost:8080/atdl4j/atdl4j.jnlp"
  ```
- 测试结果：
  - 控制台 `[automation-step]` 日志 + Fixture INFO 日志
  - `automation-driver/build/test-results/test/*.xml`
  - `automation-driver/build/reports/tests/test/index.html`
  - `automation-driver/build/test-output/*.png`

## 7. 测试相关常见问题

| 问题 | 处理 |
| --- | --- |
| 测试启动慢/超时 | 增大 `atdl4j.automation.startup-timeout-seconds`；确认桌面会话正常 |
| 测试卡在动作请求 | 可能触发模态对话框阻塞 EDT；检查是否加载了无效策略或点击了对话框按钮 |
| 断言找不到组件 | 用 `/snapshot` 或临时打印组件列表确认 `name/role/text/borderTitle`；注意隐藏组件与重复组件 |
| JIDE 日期控件不存在 | atdl4j Timestamp Clock 默认只显示 `timeclock`；日期控件需使用日期类型参数或调整 atdl4j 配置 |
| AWT 布局断言失败 | 检查组件是否 showing、是否在滚动容器内；边界为相对父容器的 `getBounds()` |
| 期望 FIX 日期差一天/时间差 8 小时 | atdl4j `DateTimeConverter` 输出 UTC；按系统时区换算期望值 |
