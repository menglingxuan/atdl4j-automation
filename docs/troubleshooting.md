# 故障排查与调试指南

本文档提供常见故障的诊断顺序、原因与解决办法，以及手工调试技巧。

## 1. 推荐诊断顺序

1. **确认 GUI 进程是否启动**
   ```powershell
   Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
     Where-Object { $_.CommandLine -match 'SwingAtdl4jTesterApp' } |
     Select-Object ProcessId, CommandLine
   ```
2. **确认 Agent 是否注入并写出端口文件/使用固定端口**
   - 动态端口 Demo：`automation-driver/build/demo-output/agent-port.txt`
   - 动态端口测试：`automation-driver/build/test-output/agent-port.txt`
   - 固定端口：直接使用 `atdl4j.automation.agent-port` 值，不生成端口文件
   - 控制台应有：
     ```text
     Target GUI launch mode: <DIRECT_JAVA|WEB_START|EXTERNAL_ATTACH>
     [atdl4j-automation-agent] injected into pid <pid>, control API listening on http://127.0.0.1:<port>
     ```
3. **确认健康检查**
   ```powershell
   # 固定端口时把 $port 改为配置值
   $port = Get-Content E:\repos\otcc-testing\app\atdl4j-automation\automation-driver\build\demo-output\agent-port.txt
   Invoke-RestMethod "http://127.0.0.1:$port/health"
   ```
4. **查看窗口与快照**
   ```powershell
   Invoke-RestMethod "http://127.0.0.1:$port/windows" | ConvertTo-Json -Depth 5
   # JWS 场景窗口 ID 不一定是 w0，请用上一步返回的实际窗口 ID
   Invoke-RestMethod "http://127.0.0.1:$port/snapshot?window=w0" | ConvertTo-Json -Depth 8
   ```
5. **查看日志与报告**
   - 驱动控制台：`[automation-step]`、`GuiAutomationDemo`、`Atdl4jGuiFixture`、Spring 日志
   - GUI 进程 stdout/stderr（继承到同一控制台）：atdl4j/Agent/JVM 异常
   - 测试报告：`automation-driver/build/reports/tests/test/index.html`
   - 截图：`automation-driver/build/demo-output/`、`build/test-output/`

## 2. 常见故障

### 2.1 启动与构建

| 现象 | 可能原因 | 解决办法 |
| --- | --- | --- |
| `No cached version ... available for offline mode` | 本地 Gradle 缓存缺少依赖 | 使用团队预置缓存；核对依赖版本；必要时向团队申请同步缓存，不依赖下载 Gradle 发行包 |
| `Agent JAR not found` | 未构建 agent 或路径未注入 | 执行 `gradle build --offline`；确认 `automation-agent/build/libs/automation-agent-0.1.0-SNAPSHOT.jar` |
| `Strategy file not found` / `atdl4j JAR` 找不到 | `atdl4j.home` 配置错误或未构建 atdl4j | 检查 `gradle.properties` 的 `atdl4j.home`；在 atdl4j 工程执行 `gradle -p <atdl4j-home> jar --offline` |
| `Could not find or load main class ...SwingAtdl4jTesterApp` | GUI 类路径缺失/错误 | 检查 `guiRuntime` 配置与 `atdl4j.version`；确认 atdl4j JAR 内容 |
| `Task '.stepDelayMillis=...' not found` | PowerShell 拆分了 `-P` 属性 | 加双引号：`"-Patdl4j.stepDelayMillis=500"` |
| `Property atdl4j.automation.jnlp-url is required for WEB_START launch mode` | 使用 `WEB_START` 但未提供 JNLP | 传 `"-Patdl4j.jnlpUrl=..."` 或在 `application.properties` 配置 |
| `Failed to start Java Web Start command '...'` | `javaws` 路径不存在/无执行权限 | 确认 Oracle JDK 8 `javaws.exe` 路径并传 `"-Patdl4j.javawsExecutable=..."` |
| `java.awt.HeadlessException` / 窗口不出现 | 无桌面会话或 headless | 在 Windows 桌面会话运行，不要设置 headless |

### 2.2 启动 GUI 与附录

| 现象 | 可能原因 | 解决办法 |
| --- | --- | --- |
| `GUI process exited before agent injection (exit code X)` | GUI 启动即失败（依赖缺失/JAXB 异常/类路径错误等） | 查看同控制台打印的 GUI stderr；检查 atdl4j 运行时依赖与 `log4j2-atdl4j-gui.xml` 临时配置 |
| `No running target GUI JVM matched [...]` | `EXTERNAL_ATTACH` 未找到进程，或目标已退出 | 确认 JWS/atdl4j 已启动；用 `target-pid` 显式指定，或用 `target-process-match` 匹配实际命令行 |
| `Multiple target GUI JVMs matched [...]` | 同机有多个匹配进程（可能残留旧 GUI） | 结束无关进程，或使用 `"-Patdl4j.targetPid=<pid>"` 精确选择 |
| `Timed out ... waiting for Java Web Start target JVM` | JWS 子进程命令行未匹配默认模式，或 `javaws` 未真正启动应用 | 查看 JWS 日志；用 `"-Patdl4j.targetProcessMatch=..."` 加入实际命令行片段，或配置 `target-pid` |
| `Java Web Start launcher exited before target GUI JVM was discovered` | `javaws` 启动失败/JNLP 下载或权限错误 | 查看继承到控制台的 JWS 输出/日志；手工执行同一 `javaws <jnlp>` 验证 |
| JWS 沙箱拒绝写端口文件/绑定端口 | SecurityManager 权限不足 | 使用固定端口 `"-Patdl4j.agentPort=19000"`；为 JNLP 配置签名/所需权限（如 `SocketPermission`）；详见 [launch-modes.md](./launch-modes.md) |
| JWS 下策略文件加载失败 | 目标无法读取驱动本地路径 | 将策略放到 HTTP(S)，用 `"-Patdl4j.strategyFile=http://..."` 或 `-Patdl4j.jideStrategyLocation=...` |
| 窗口 ID 不是 `w0` / 关闭后仍有 splash 窗口 | JWS 额外窗口/窗口顺序不同 | Fixture 已按标题包含 `atdl4j` 匹配目标窗口并使用目标窗口关闭断言；手工调试时用 `/windows` 返回的实际 ID |
| `Agent attach not ready yet` 多次重试 | 目标 JVM 尚未完全初始化 | 正常短暂重试；若最终超时，增大 `atdl4j.automation.startup-timeout-seconds`，检查进程是否存活 |
| `AgentLoadException` / `AttachNotSupportedException` | 权限不足、不同用户、JVM 不支持附加、进程已退出 | 确认同用户运行；确认目标进程存活；关闭安全软件对 attach 的拦截 |
| `Timed out ... injecting Java agent` | 见上；或端口文件未写出 | 检查 Agent 日志 `[atdl4j-automation-agent] Failed to start control server`；检查 `portFile` 目录权限 |
| 端口文件存在但连接失败 | 旧端口文件残留/进程已退出 | 删除 `agent-port.txt` 后重试；检查是否有残留 GUI 进程 |
| 多个 GUI 进程/端口错乱 | 并发测试共用输出目录 | 串行运行测试或为每个 Fixture 分配独立输出目录 |

### 2.3 动作执行失败/超时

| 现象 | 可能原因 | 解决办法 |
| --- | --- | --- |
| `request timed out` | 动作在 EDT 被模态对话框阻塞，或 GUI 无响应 | 检查是否加载了无效 FIXatdl XML、点击了 `...`（JFileChooser）、`Input And Filter Data`（模态 JDialog）或未选策略点击 OK；先用 `/windows`/截图确认是否有对话框 |
| `No component matched selector ...` | Selector 条件不匹配、组件尚未加载、窗口/树结构变化 | 用 `/snapshot` 检查实际 `name/role/text/borderTitle/className`；等待加载完成；优先用语义条件而非旧 `id` |
| `Selector matched N component(s), index ... out of range` | 存在重复组件，`index` 超范围 | 使用更精确条件（`name`、`className`、`borderTitle`）或调整 `index` |
| `Component is disabled: ...` | 目标组件当前禁用（如可选 Clock 未启用、Enable/disable 被选中） | 先执行前置操作（调用 Fixture `enable()` / 取消 Enable/disable 勾选） |
| `Component is not a JSpinner` / `Invalid date/time value` | Selector 指向内层文本字段而非外层 `DateSpinner`；格式与编辑器不匹配 | 使用 `name=c_X/dateclock` 或 `timeclock` 定位外层组件；按 `dd.MM.yyyy` / `HH:mm:ss` 传值；可加 `className=com.jidesoft.spinner.DateSpinner` |
| `Agent /setText failed: ...` / `/pressKey` 后策略未加载 | 文件路径错误、Selector 定位错、按键事件未触发 | 确认路径为有权限的绝对路径；确认 Selector 定位到 `borderTitle=Load FIXatdl XML File` 的文本框；检查策略 XML 有效且 Strategy 名匹配 |
| `Strategy loaded` 但找不到控件 | 加载失败弹窗或策略 uiRep/name 不同、控件尚未创建 | 用 `/snapshot` 检查策略下拉框 `items` 与控件 `name`；确认目标策略名是 uiRep 还是 name |
| JIDE 日期控件找不到 | Timestamp Clock 默认不显示日期输入 | 使用日期类型参数（如 `LocalMktDate_t`）或调整 atdl4j `showDateInputOnTimestampClockControl`；检查 `dateclock`/`timeclock` 后缀 |
| FIX 输出找不到或为空 | 未点击 Validate Output、组件 disabled、或输出了异常对话框 | 检查点击步骤返回成功；检查 Validation 区域文本框 `text`；确认策略有效且可选控件已启用 |

### 2.4 断言/时区/布局问题

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| FIX 日期比输入早一天 | atdl4j `DateTimeConverter` 将本地日期按 UTC 格式化（如东八区本地 00:00 -> 前一天 UTC） | 期望值按 `ZonedDateTime.of(localDate, LocalTime.MIDNIGHT, ZoneId.systemDefault()).withZoneSameInstant(ZoneOffset.UTC)` 计算 |
| FIX 时间比输入少 8 小时 | 同上，`UTCTimeOnlyT` 本地时间转 UTC | 按系统时区换算期望 UTC 时间，不硬编码 `08:00` 差值 |
| AWT 布局/边界断言失败 | 组件隐藏、尺寸为 0、位于滚动区域或边界相对父容器 | 检查 `showing/width/height/layout`；只对 showing 且完成布局的组件断言边界；必要时 `validate`/重新截图 |
| AWT `awtType` 不是 `Component` | Swing 组件继承 `JComponent -> Container` | 这是正常现象：`JFrame` 为 `Window`，多数 Swing 组件为 `Container`；结合 `className` 判断 |
| Enter 键无效 | 目标组件不是通过 `KeyListener` 处理按键，或有前置焦点要求 | 当前 `/pressKey` 只调用组件注册的 `KeyListener`；对非 KeyListener 场景需扩展 Agent 动作 |

### 2.5 进程与清理

| 现象 | 处理 |
| --- | --- |
| 测试/Demo 结束后仍有 `SwingAtdl4jTesterApp` 进程 | 查看其 PID 并结束（按 PID 精确操作）：<br>`Get-CimInstance Win32_Process -Filter "Name='java.exe'" \| Where-Object { $_.CommandLine -match 'SwingAtdl4jTesterApp' } \| Select-Object ProcessId`<br>确认后 `Stop-Process -Id <pid>` |
| 外部附着/JWS 进程在 Demo/测试结束后仍在运行 | `EXTERNAL_ATTACH` 默认 `exit-on-close=false`，不会退出/强杀外部进程；如需结束请按 PID 手工停止，或显式传 `"-Patdl4j.exitOnClose=true"`（会发送 `/exit`） |
| 端口文件残留 | 正常关闭后可删除 `build/demo-output/agent-port.txt`、`build/test-output/agent-port.txt`；下次启动会重新生成；固定端口模式不生成端口文件 |
| 测试报告显示失败但没有明显异常 | 打开 `build/test-output/*.png` 看界面状态；结合测试 XML 报告中的堆栈与 `[automation-step]` 日志定位失败步骤 |

## 3. 手工调试技巧

### 3.1 慢速运行 Demo

```powershell
gradle :automation-driver:run --offline --console=plain "-Patdl4j.stepDelayMillis=1500"
```

在步骤间观察 GUI 窗口变化，同时日志中 `[automation-step]` 显示下一步操作。

### 3.2 直接调用 Agent

先运行 Demo（使其停在某步骤前）后，用端口文件取端口（固定端口模式直接用配置端口），手工调用：

```powershell
$port = Get-Content E:\repos\otcc-testing\app\atdl4j-automation\automation-driver\build\demo-output\agent-port.txt
Invoke-RestMethod "http://127.0.0.1:$port/agent/info" | ConvertTo-Json -Depth 5
Invoke-RestMethod "http://127.0.0.1:$port/windows" | ConvertTo-Json -Depth 5
Invoke-RestMethod -Method Post "http://127.0.0.1:$port/click?window=w0&role=JButton&text=Validate%20Output"
```

> 注意：Demo 会自动走到结束并退出 GUI，手工调试时可在代码中加断点或临时提高 `stepDelayMillis`。

### 3.3 保存快照 JSON 便于分析

```powershell
Invoke-RestMethod "http://127.0.0.1:$port/snapshot?window=w0" |
  ConvertTo-Json -Depth 10 |
  Set-Content "$env:TEMP\atdl4j-snapshot.json" -Encoding UTF8
```

搜索 `name`、`className`、`borderTitle` 确认组件定位条件。

### 3.4 查看测试 XML 报告

```powershell
Get-ChildItem E:\repos\otcc-testing\app\atdl4j-automation\automation-driver\build\test-results\test\*.xml |
  ForEach-Object { [xml]$x = Get-Content $_; $s = $x.testsuite; "$($s.name): tests=$($s.tests) failures=$($s.failures) errors=$($s.errors)" }
```

## 4. 日志关键字

| 关键字 | 含义 |
| --- | --- |
| `Target GUI launch mode: ...` | 当前生效的启动模式 |
| `Java Web Start target GUI JVM discovered: pid=...` | `WEB_START` 模式已找到目标 JVM |
| `Leaving externally launched atdl4j GUI process running: pid=...` | `EXTERNAL_ATTACH` 模式按预期保留外部进程 |
| `[atdl4j-automation-agent] injected into pid ...` | Agent 已成功注入并启动 HTTP 服务 |
| `[atdl4j-automation-agent] Request failed:` | Agent 处理请求内部异常（查看后续堆栈） |
| `Automation step delay: <n> ms` | 当前生效的步骤延时 |
| `[automation-step] POST ...` | 驱动端即将进入下一步，括号内为下一步等待时间 |
| `=== atdl4j GUI automation demo PASSED ===` | Demo 成功结束 |
| `Timed out after ... waiting for ...` | Fixture 等待条件超时（启动/窗口/策略/关闭） |
