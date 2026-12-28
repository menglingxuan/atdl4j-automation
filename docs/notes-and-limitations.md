# 注意事项与限制

## 1. 环境与运行前提

1. **必须有桌面 GUI 会话**
   - 目标应用是 Swing/AWT GUI，需要 Windows 桌面会话。
   - 不能使用 `java.awt.headless=true` 或纯无头 CI；如 CI 无桌面，需要配置虚拟显示/桌面会话。
2. **仅针对 Windows 当前配置**
   - `automation-driver` 的 `guiRuntime` 固定使用 `org.eclipse.swt:org.eclipse.swt.win32.win32.x86_64:4.3`（沿用 atdl4j 工程配置）。
   - 虽然 Swing 路径通常不加载 SWT 类，但迁移到 Linux/macOS 时需要调整 SWT 构件与显示环境。
3. **`DIRECT_JAVA` 需要本地 atdl4j JAR**
   - `DIRECT_JAVA` 模式不会自动构建 atdl4j；默认读取 `E:\repos\atdl4j-4.0.1\build\libs\atdl4j-ui-4.0.1-SNAPSHOT.jar`。
   - 修改 atdl4j 源码后需重新构建该 JAR，否则测试的是旧版本。
   - `WEB_START` / `EXTERNAL_ATTACH` 不依赖本地 atdl4j JAR 与 `guiRuntime` classpath。
4. **Gradle 与依赖**
   - 使用本地 Gradle 8.14.5，不生成 Wrapper。
   - 当前验证使用 `--offline`，依赖来自本地 Gradle 缓存；在干净环境中离线构建可能因缺少缓存 artifact 失败。
   - 工程显式指定了与本地缓存兼容的版本（`commons-logging:1.4.0`、`org.jspecify:jspecify:1.0.1`），修改依赖版本时需同步评估。
5. **Java 版本**
   - Driver 工程基于 Java 21 Toolchain，`org.gradle.java.installations.auto-download=false`，不会自动下载 JDK。
   - Agent 以 `options.release = 8` 编译（class major version 52），可注入 Java 8 目标 JVM；Driver 仍然要求 Java 21。
   - `DIRECT_JAVA` 模式下目标 GUI 由 Java 21 运行；atdl4j 编译目标为 Java 8，但需兼容 Java 21 运行时行为（如本项目使用的日志/JAXB 依赖）。
   - 真实 Oracle Java Web Start 场景需要 Oracle JDK 8 `javaws`；当前环境未安装该工具，`WEB_START` 仅完成代码与单元测试验证。JWS 沙箱权限、目标 PID 发现等限制详见 [launch-modes.md](./launch-modes.md)。

## 2. Java Agent 与动态附加限制

1. **JDK 动态附加警告**
   - JDK 21 在动态加载 Agent 时会打印：
     ```text
     WARNING: A Java agent has been loaded dynamically (...)
     ```
   - 这是 JDK 提示，不影响运行；可通过 `-XX:+EnableDynamicAgentLoading` 隐藏（未默认添加）。
   - 更高版本 JDK 可能默认禁止动态附加或要求显式 JVM 参数；升级时需验证。
2. **同用户/本机权限**
   - `VirtualMachine.attach(pid)` 要求驱动进程与目标 GUI 进程在同一用户/权限上下文中，且目标进程存活。
   - 若目标进程立即退出，会出现 `GUI process exited before agent injection`。
3. **每个 GUI JVM 只启动一个 Agent 服务**
   - Agent 使用静态变量保存单一 `AutomationHttpServer`；重复加载 Agent 不会重启服务。
   - 动态端口模式通过 `port=0;portFile=...` 协商；多个 GUI 进程并不支持共享同一个 `agent-port.txt`（见并发限制）。
   - 固定端口模式通过 `port=<port>` 传入，不写端口文件，适合 JWS 沙箱限制写文件的场景；但需自行避免端口冲突。
4. **Agent 与目标应用类加载**
   - Agent 作为独立 JAR 动态附加到目标 JVM；它不依赖 atdl4j/JIDE 编译类，按 Swing/AWT 通用父类操作（如 JIDE `DateSpinner` 按 `JSpinner` 处理）。
   - 如果目标应用使用特殊自定义类加载器/模块隔离，Agent 对某些类的访问可能受限；atdl4j Swing Tester 默认系统类加载器场景已验证。
5. **安全边界**
   - Agent HTTP 仅绑定 `127.0.0.1` 且无认证，但能在目标 JVM 内执行任意已暴露的 GUI 操作。
   - 仅应在可信的本地测试环境使用；不要把 Agent 端口暴露到外部网络，不要在日志/策略文件中放置敏感信息。
6. **Oracle Java Web Start（JWS）特定限制**
   - JWS 默认 SecurityManager 沙箱可能禁止目标写端口文件、绑定 localhost 端口或读取驱动本地策略文件；解决方式包括固定 `agent-port`、将策略 XML 放到 HTTP(S) 位置、为 JNLP 配置签名/权限。
   - **JWS 目标需授予注入 Agent JAR 权限**：JWS SecurityManager 会对动态加载的 Agent 代码做 `SocketPermission/listen` 等检查。可在目标 JRE 的 `lib/security/javaws.policy` 增加针对 automation-agent JAR 的 `AllPermission` grant（已实测针对 `.../automation-agent/build/libs/-` 的定向 grant 可行）。示例与 atdl4j JWS 启动说明见 atdl4j 仓库 `docs/java-web-start.md`。
   - **JDK 8 Attach 协议兼容**：JDK 21 Attach API 不能直接向 Java 8u202 JWS 目标 `loadAgent`，需使用 Java 8 `lib/tools.jar` 的 Attach helper；驱动自动检测 `java8-home`，也可用 `-Patdl4j.java8Home=...` 指定 Java 8 home（JDK 8 或 JRE 8）。若仅有 JRE 8（无 `lib/tools.jar`），使用 `-Patdl4j.java8ToolsJar=<JDK8>/lib/tools.jar` 单独提供 `tools.jar`。
   - **JWS 多 AppContext**：Agent 必须通过应用 AppContext 的 EventQueue 执行 Swing/AWT 和 `ImageIO` 操作；已在 Agent 内实现，详见 [launch-modes.md](./launch-modes.md)。
   - JWS 会创建 splash/console 等额外窗口，且窗口 ID 不保证为 `w0`；自动化按标题匹配目标窗口（并排除 Java Console），关闭断言改为“目标窗口消失”，不要假设 `windows()` 为空。
   - Attach API 只能附加本机同用户进程；远程 JWS、跨用户或安全策略禁止附加时不可用。
   - `EXTERNAL_ATTACH` 不会强杀外部 JWS 进程；`WEB_START` 的进程发现依赖命令行匹配，必要时请显式指定 `target-pid`。完整说明见 [launch-modes.md](./launch-modes.md)。

## 3. 同步执行与模态对话框限制

1. **动作在 EDT 同步执行**
   - `/click`、`/setText`、`/pressKey` 等动作通过 `SwingUtilities.invokeAndWait` 在 EDT 上执行，HTTP 响应等待动作完成。
   - 如果动作触发模态对话框（`JOptionPane.showMessageDialog`、`JFileChooser.showOpenDialog`、模态 `JDialog`），EDT 会阻塞在模态循环中，HTTP 请求将超时（默认 20 秒）。
2. **atdl4j 中可能触发模态对话框的场景**
   - 加载无效/格式错误的 FIXatdl 文件时，`displayException` 弹出 `JOptionPane`；
   - 校验失败且异常未被捕获时可能弹出异常对话框；
   - 点击 `...` 文件浏览按钮会打开 `JFileChooser`；
   - 点击 **Input And Filter Data** 会打开模态 `JDialog`（`SwingAtdl4jInputAndFilterDataSelectionPanel`）；
   - 点击 **OK** 且未选择策略/校验成功时可能弹出信息对话框。
   - 当前自动化策略是**绕过这些模态交互**：直接填写文件路径并按 ENTER 加载、只加载有效策略、校验成功、用 **Cancel** 关闭窗口。
3. **超时后的清理**
   - `Atdl4jGuiFixture.close()` 在 `exit-on-close` 生效时会先尝试 `/exit`，失败或超时后由 `GuiProcess.close()` 清理驱动管理的进程；
   - `EXTERNAL_ATTACH` 模式下 `exit-on-close` 默认 `false`，外部进程不会被强杀，即使窗口关闭后 JVM 仍存活；
   - 若驱动进程被强制杀死，依赖 shutdown hook 清理其启动的进程（不适用于外部附着目标），但极端情况下可能残留 `SwingAtdl4jTesterApp` 进程，需要手工结束。

## 4. 键盘/鼠标事件限制

1. **`/pressKey` 直接调用 KeyListener**
   - 在本项目的附加后台 GUI 场景中，对无原生键盘焦点的组件调用 `Component.dispatchEvent(KeyEvent)` 曾导致 EDT 阻塞，因此 Agent 改为在 EDT 上直接调用组件注册的 `java.awt.event.KeyListener`（`keyPressed` / `keyReleased`）。
   - 因此：
     - 只对通过 `KeyListener` 处理按键的组件有效（atdl4j 文件选择框的 ENTER 属于此类）；
     - 不会触发 Swing KeyBindings/ActionMap、菜单快捷键、焦点遍历、输入法/IME 等全局键盘机制；
     - 不模拟字符逐键输入，复杂组合键/修饰键仅支持按键码映射。
2. **`/setText` 直接设置文本**
   - 不是逐字符键盘输入，而是直接 `JTextComponent.setText(...)`；
   - 对文档监听器/DocumentListener、格式化文本框会触发对应模型事件，但不产生逐键事件；
   - 若目标组件只在键盘事件中处理输入（非 Document 监听），需要扩展 Agent 动作。
3. **无通用鼠标事件接口**
   - `/click` 仅支持 `AbstractButton.doClick()`；
   - 当前未提供通用 `MouseEvent`/右键菜单/JPopupMenu 的自动化动作；
   - atdl4j 的右键弹出菜单（Show File Selection / Show Validate Output）尚未纳入自动化测试范围。

## 5. 组件定位与选择器限制

1. **`id` 是树路径索引**
   - 格式 `w0/0/1/2` 依赖当前窗口顺序和组件树顺序；
   - 策略重新加载、组件增删、窗口增删后 `id` 可能变化，旧 `id` 会失效；
   - 稳定定位优先使用 `name`（atdl4j 控件的 `c_*` 名称）、`role` + `text`、`borderTitle`、`className` 等语义条件。
2. **窗口 ID**
   - `w0`、`w1` 来自 `Window.getWindows()` 过滤 `isDisplayable()` 后的顺序；
   - 弹窗/对话框或关闭窗口后索引可能变化；当前 Fixtures 保存初始窗口 `id`，在单窗口流程内有效。
3. **隐藏组件也会被采集**
   - 快照包含 `visible=false` / `showing=false` 的组件；可配合 `showing`、`visible`、`enabled` 判断；
   - 同名/同文本组件存在多个时需使用 `index` 或更精确的属性（`name`、`className`、`borderTitle`）。
4. **`text` 的语义**
   - 对 `AbstractButton`/`JLabel` 是显示文本；
   - 对 `JTextComponent` 是文本值；
   - 对 `JComboBox` 是当前选中项文本；
   - 对 `JSpinner`/`DateSpinner` 是编辑器文本；
   - 对 `JTextField` 的 `text` 会随输入变化，查找输入框建议用 `borderTitle` 或 `name`。
5. **`awtType` 不是“纯 AWT 控件”判断**
   - Swing 组件继承 `JComponent -> Container`，因此大多数 Swing 组件 `awtType` 为 `java.awt.Container`；
   - 只有顶层 `JFrame` 为 `java.awt.Window`；
   - 若需判断是否 Swing 组件，应结合 `className` 是否以 `javax.swing.` / `com.jidesoft.` 开头。

## 6. JIDE / AWT 组件相关限制

1. **atdl4j 中 JIDE 使用范围有限**
   - 仅 Swing `ClockT` 的 `SwingJideClockWidget` 使用 `com.jidesoft.spinner.DateSpinner`；
   - 其他控件均为标准 Swing 组件；
   - `SWTNullableSpinner` 中对 `com.jidesoft.utils.StringUtils` 的 import 未实际使用。
2. **ClockT 默认不显示日期输入**
   - atdl4j 默认 `Atdl4jOptions.showDateInputOnTimestampClockControl=false`；
   - `Example Clock Tests.xml` 中的 Timestamp Clock 默认只有 `timeclock` DateSpinner，日期部分在控件逻辑中取当天（`useNowAsDate=true`）；
   - 自定义测试策略 `fixtures/jide-clock-strategy.xml` 使用 `LocalMktDate_t` 与 `UTCTimeOnly_t` 分别覆盖日期/时间 DateSpinner。
3. **atdl4j DateTimeConverter 的 UTC 输出行为**
   - FIX 线值输出统一按 UTC 格式化；
   - 由于显示控件使用本地时区，在非 UTC 时区下：
     - `LocalMktDate_t` 的本地日期可能因转 UTC 变成前一天（本项目在东八区测试 `27.12.2026` 得到 `9992=20261226`）；
     - `UTCTimeOnly_t` 的本地时间会减去时区偏移（`12:34:56` 在东八区得到 `9991=04:34:56`）；
   - 测试断言按 `ZoneId.systemDefault()` 计算期望 UTC，不写死某个时区结果。
4. **JSpinner 编辑器限制**
   - `/setSpinnerValue` 仅支持 `JSpinner.DateEditor` 与 `JSpinner.NumberEditor`，以及 String/空模型；
   - 其他自定义 Editor（自定义格式/非标准模型类型）会返回 400；
   - 日期/数字格式化使用编辑器当前 `DateFormat`/`NumberFormat` 的 Locale 与 TimeZone，需与控件创建时的格式一致；
   - JIDE `DateSpinner` 虽然继承 JSpinner，但其日期格式在 atdl4j 中固定为 `dd.MM.yyyy`（dateclock）与 `HH:mm:ss`（timeclock）。
5. **AWT 测试覆盖范围**
   - 已覆盖：`java.awt.Window` 基类、`GridBagLayout`/`BorderLayout`、布局边界、`WINDOW_CLOSING`、ItemEvent/ItemListener；
   - 已间接覆盖：文件框 KeyListener（ENTER 加载）、Validate Output/Cancel 的 ActionListener；
   - 未覆盖/需扩展：AWT `MouseListener` 弹出菜单、模态 `JDialog`（Input And Filter Data）、`JFileChooser`、`SwingNullableSpinner` 的 `Color.white`/`Color.red` 背景校验（快照已暴露 `background`，可扩展用例）。
6. **SWT UI 未纳入自动化**
   - 当前只启动 `SwingAtdl4jTesterApp`；
   - `SWTAtdl4jTesterApp` 需要 SWT 原生控件与消息循环，现有 Agent 仅面向 Swing/AWT，不直接操作 SWT Widget。

## 7. 截图限制

- `/screenshot` 使用 `Window.printAll(Graphics)` 离屏渲染到 `BufferedImage`，再 PNG 编码。
- 不带原生系统标题栏/窗口阴影/系统叠加层，可能与实际屏幕截图存在外观差异。
- 只渲染指定窗口，不包含其他弹窗、系统模态对话框、右键菜单或屏幕其他区域。
- 若窗口尚未完成布局（尺寸为 0），Agent 会尝试使用 `preferredSize` 并 `validate`；但极端情况下可能需要先等待组件显示完成。
- 透明/半透明效果、部分 Look&Feel 的动画或硬件加速绘制在离屏渲染中可能不同。

## 8. 步骤延时与日志

1. **延时单位与默认值**
   - `atdl4j.automation.step-delay-millis`，默认 Demo `500ms`，测试任务默认 `0ms`；
   - 延时只发生在成功的 POST 动作之后；`/exit`、`/closeWindow` 不延时；
   - 增大会显著增加 Demo/测试耗时（每个动作叠加），排查时可设为 `0` 加速。
2. **PowerShell 属性**
   - Gradle 属性含点号时必须加双引号：
     ```powershell
     "-Patdl4j.stepDelayMillis=1000"
     ```
   - 不加引号会被 PowerShell 拆分，出现 `Task '.stepDelayMillis=1000' not found`。
3. **日志内容**
   - `[automation-step]` 会打印 selector 与参数，可能包含策略文件路径、输入值等；
   - 生产环境若路径或值敏感，应调整日志级别或避免在共享日志中记录。

## 9. 并发与端口文件

1. **单 GUI 进程顺序执行**
   - 每个 `Atdl4jGuiFixture` 启动或附加一个 GUI 进程；动态端口模式通过 `outputDir/agent-port.txt` 交换端口；
   - 同一输出目录下并发启动多个 Fixture 会互相覆盖端口文件，导致附加/连接错误；固定端口模式则需为每个目标分配不同端口；
   - 默认 Gradle test 不开启并行；如需并行，应为每个 Fixture 分配独立 `output-dir` 或唯一固定端口。
2. **端口选择**
   - Agent 默认使用 `port=0` 让系统分配空闲端口，避免硬编码端口冲突；JWS 模式下可改用固定端口 `atdl4j.automation.agent-port`；
   - 目标 JVM 中 HTTP 服务线程为 daemon 线程，但 AWT EDT 非 daemon，因此窗口关闭后 JVM 不会自动退出，需 `/exit`、进程销毁或外部模式保留进程。

## 10. 测试与维护注意事项

1. **自定义策略/测试资源**
   - `JideClockFixtureTest` 默认依赖 `automation-driver/src/test/resources/fixtures/jide-clock-strategy.xml`；JWS 场景可通过 `-Patdl4j.jideStrategyLocation=<URL>` 指向目标可访问的 URL；
   - `AwtFixtureTest` 默认依赖 Gradle 注入的 `Example CheckBoxList.xml` 路径（可用 `-Patdl4j.strategyFile=<URL>` 覆盖）；atdl4j 测试资源变更可能影响测试。
2. **测试依赖真实 GUI**
   - GUI 测试会实际启动窗口、注入 Agent、占用桌面数秒；不适合无桌面环境；
   - 测试失败时可通过 `build/test-output/` 截图与 GUI 进程日志定位；测试 XML/HTML 报告在 `build/test-results/test`、`build/reports/tests/test`。
3. **GUI 自动化稳定性**
   - 轮询等待默认 200ms，超时 30s（启动）/20s（动作）；
   - 如机器较慢或窗口/策略加载耗时增加，可通过 `atdl4j.automation.startup-timeout-seconds`、`action-timeout-seconds` 调大；
   - 窗口获得/失去焦点、系统锁屏、远程桌面断开等桌面状态可能影响 Swing 绘制与事件。
4. **扩展建议**
   - 如需测试模态对话框：为 Agent 增加异步动作或专门处理模态窗口的线程/窗口扫描；
   - 如需测试右键菜单：增加 `MouseEvent`/PopupMenu 扫描与点击接口；
   - 如需测试 Color：读取快照 `background` 并针对 `SwingNullableSpinner` 的格式化校验输入进行断言；
   - 如需测试 SWT：需要单独实现基于 SWT Display/Shell 的 Agent 控制层。
