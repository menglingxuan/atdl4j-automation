# 技术架构

## 1. 总体架构

工程采用“**驱动进程 + 目标 GUI 进程 + Java Agent 控制通道**”的架构，两个 JVM 进程相互独立：

```text
┌──────────────────────────────── automation-driver (Java 21 / Spring Boot 4.2.0) ───────────────────────────────┐
│                                                                                                               │
│  Atdl4jAutomationApplication / DemoRunner / JUnit Tests                                                        │
│        │                                                                                                      │
│        ├── AutomationProperties          配置（启动模式、atdl4j.home、agent jar、超时、步骤延时等）               │
│        ├── GuiProcessLauncher            支持 DIRECT_JAVA / WEB_START / EXTERNAL_ATTACH 三种启动模式            │
│        ├── TargetProcessLocator          WEB_START / EXTERNAL_ATTACH 模式下的目标 GUI JVM PID 发现              │
│        ├── AgentAttacher                 通过 JDK Attach API 将 automation-agent.jar 动态注入 GUI JVM           │
│        ├── AgentClient                   通过 HTTP 调用 GUI 进程内的 Agent 控制 API，并执行步骤间延时              │
│        └── Fixtures                      Atdl4jGuiFixture / JideClockControlFixture / Awt*Fixture               │
│                                                                                                               │
└───────────────────────────────┬───────────────────────────────────────────────────────────────────────────────┘
                                │ JDK Attach API (loadAgent) + localhost HTTP
                                ▼
┌─────────────────────────── atdl4j Swing GUI JVM (Java 8+ / Java 21) ──────────────────┐
│  org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp                                   │
│  ├── atdl4j-ui-4.0.1-SNAPSHOT.jar + slf4j + jide-oss + JAXB + log4j2                 │
│  ├── automation-agent.jar（动态附加到系统类加载器）                                   │
│  │     └── AutomationHttpServer（127.0.0.1 随机端口）                                  │
│  │           └── GuiAutomationService（所有 Swing/AWT 操作在 EDT 上执行）               │
│  ├── atdl4j Swing UI（JFrame / JPanel / JCheckBox / JComboBox / ...）                │
│  └── JIDE DateSpinner（ClockT 控件） / AWT 基础能力（Window / Container / 布局 / 事件） │
└───────────────────────────────────────────────────────────────────────────────────────┘
```

关键点：

1. GUI 进程是独立 JVM，不把测试/Spring 依赖塞入目标应用。
2. Java Agent 以动态附加方式注入，不要求目标应用启动时带 `-javaagent`；也支持 `premain` 启动时附加。
3. Agent 只使用 JDK API（`java.lang.instrument`、`com.sun.net.httpserver`、Swing/AWT），JAR 自包含，并以 `--release 8` 编译（class major version 52），可注入 Java 8 的 Oracle Java Web Start 目标 JVM。
4. 驱动端通过 JDK 21 自带的 `HttpClient` + Jackson 与 Agent 通信；驱动必须运行在 JDK 21，支持 Attach 到同机同用户的 Java 8/21 目标 JVM。
5. 三种启动模式共享同一套 Agent 协议与 Fixtures：`DIRECT_JAVA`（本地类路径直接启动，默认）、`WEB_START`（启动 `javaws` 并发现目标 JVM PID）、`EXTERNAL_ATTACH`（附加到已运行的 JWS/外部 GUI 进程，不强制终止该进程）。

## 2. 模块与职责

### 2.1 automation-agent

纯 JDK Java Agent 模块，打包后的 `automation-agent-0.1.0-SNAPSHOT.jar` 带有：

```text
Premain-Class: org.atdl4j.automation.agent.Atdl4jAutomationAgent
Agent-Class:   org.atdl4j.automation.agent.Atdl4jAutomationAgent
Can-Redefine-Classes: true
Can-Retransform-Classes: true
```

主要类：

| 类 | 职责 |
| --- | --- |
| `Atdl4jAutomationAgent` | `premain` / `agentmain` 入口；解析 `port`、`host`、`portFile` 参数；启动 HTTP 服务；处理 `/exit` 退出 |
| `AutomationHttpServer` | 基于 `com.sun.net.httpserver.HttpServer` 的 localhost 控制 API；线程池为 daemon 线程 |
| `GuiAutomationService` | 窗口/组件树采集、组件查找、点击、文本输入、按键、勾选、下拉、JSpinner、截图、关闭窗口；支持 JWS 多 AppContext 下的 EventQueue 探测与 EDT 调度（含截图 PNG 编码） |
| `ComponentSelector` | 解析选择器查询参数并描述选择条件 |
| `Json` | 轻量 JSON 字符串/对象编码，避免 Agent 引入第三方依赖 |
| `AgentOptions` | 解析 Agent 参数（`port=0;portFile=...` 或固定端口 `port=<port>`） |

Agent 源码避免 Java 9+ API/语法，Gradle 中配置 `options.release = 8`，因此生成的 JAR 可被 Java 8 JVM 加载；详见 [principles.md](./principles.md)。详细 API 见 [running.md](./running.md)。

### 2.2 automation-driver

Spring Boot 4.2.0 应用与测试框架：

| 类 | 职责 |
| --- | --- |
| `Atdl4jAutomationApplication` | Spring Boot 启动入口，非 Web 应用（`WebApplicationType.NONE`） |
| `AutomationProperties` | `atdl4j.automation.*` 配置绑定，包括启动模式、JNLP URL、`javaws` 参数、目标 PID/进程匹配、固定 Agent 端口、`exit-on-close` |
| `LaunchMode` | 启动模式枚举与解析（`DIRECT_JAVA` / `WEB_START` / `EXTERNAL_ATTACH`） |
| `GuiProcessLauncher` | 按启动模式构造目标 GUI 命令：直接 JVM、`javaws` + JNLP，或附加到外部进程 |
| `GuiProcess` | 目标 JVM 句柄（PID、存活判断、等待退出）；外部进程只读句柄不强制终止 |
| `TargetProcessLocator` | 通过显式 PID 或命令行匹配（支持 JNLP URL/自定义模式）发现 JWS/外部目标 JVM |
| `AgentAttacher` | 通过 `com.sun.tools.attach.VirtualMachine` 附加 Agent；对 Java 8/JWS 目标自动改用嵌入的 `java8-attach-helper.jar` + Java 8 home（JDK 8 或 JRE 8 + 单独指定的 `tools.jar`）；读取端口文件或使用固定端口，带重试 |
| `AgentClient` | Agent HTTP 客户端；统一记录 `[automation-step]` 日志并在动作后执行可配置延时 |
| `GuiAutomationDemo` | 端到端 Demo：加载 CheckBoxList 策略、勾选、校验、截图、取消关闭 |
| `DemoRunner` | Spring `ApplicationRunner`，执行 Demo 并输出结果 |
| `fixtures.Atdl4jGuiFixture` | 自定义测试生命周期 Fixture：启动 GUI、注入 Agent、加载策略、校验、截图、清理 |
| `fixtures.JideDateSpinnerFixture` | JIDE `DateSpinner` 组件 Fixture |
| `fixtures.JideClockControlFixture` | atdl4j `ClockT` 控件组合 Fixture |
| `fixtures.AwtWindowFixture` | AWT `Window`/`WindowEvent` Fixture |
| `fixtures.AwtContainerFixture` | AWT `Container`/布局管理器/边界校验 Fixture |
| `fixtures.AwtComponentFixture` | AWT/Swing 组件查找与事件操作 Fixture |

## 3. 进程与线程模型

### 3.1 进程边界

- 驱动 JVM：运行 Spring Boot、JUnit 测试、HTTP 客户端（固定 Java 21 / JDK Attach API）。
- 目标 GUI JVM：运行 `SwingAtdl4jTesterApp` + atdl4j/JIDE 运行时 + Agent；可为 Java 8（Oracle JWS）或 Java 21（本地直接启动）。
- 三种进程来源：
  - `DIRECT_JAVA`：驱动以 `java --add-modules jdk.httpserver -cp <guiRuntime> SwingAtdl4jTesterApp` 启动，并管理子进程生命周期。
  - `WEB_START`：驱动执行 `javaws [args] <jnlp-url>`，通过 `TargetProcessLocator` 发现新出现的目标 JVM PID；清理时由驱动终止其启动的进程树。
  - `EXTERNAL_ATTACH`：目标应用已由用户或 JWS 启动；驱动按 `target-pid` 或 `target-process-match` 定位并只做 Agent 附加，`GuiProcess.close()` 不会终止该进程。
- 两者通过 localhost 端口通信：
  - 默认传 `port=0;portFile=<output>/agent-port.txt` 给 Agent；Agent 绑定随机端口后写入 `portFile`，驱动读取并轮询 `/health`。
  - 若配置 `agent-port` 固定端口（适合 JWS 沙箱禁止写端口文件的场景），驱动传 `port=<port>` 并直接连接，无需端口文件。

### 3.2 线程模型

- 驱动端：Spring 主线程 / JUnit worker 线程执行测试流程。
- Agent HTTP 线程池：4 个 daemon 线程，处理并发/顺序 HTTP 请求。
- Swing EDT：所有 Swing/AWT 组件访问都通过 `SwingUtilities.invokeAndWait` 或直接检测 `isEventDispatchThread()` 在 EDT 执行。
- 动作请求是同步的：HTTP 响应在对应 EDT 动作执行完毕后才返回，因此驱动端可立即用 `/snapshot` 断言结果。

## 4. 典型数据流

以 Demo 为例：

```text
1. GuiProcessLauncher 按 launch-mode 启动/定位目标 GUI JVM（DIRECT_JAVA / WEB_START / EXTERNAL_ATTACH）
2. AgentAttacher 读取 PID，VirtualMachine.attach(pid) + loadAgent(agentJar, "port=0;portFile=..." 或 "port=<fixed>")
3. Agent agentmain 启动 HTTP Server，写端口文件（固定端口模式无需写文件）
4. 驱动读取端口文件或使用固定端口，轮询 GET /health
5. GET /windows -> 找到标题含 "atdl4j" 的窗口（JWS 场景可能不是 `w0`，按标题/显示状态匹配）
6. GET /snapshot?window=w0 -> 获取初始组件树
7. POST /setText  -> 文件选择框写入策略 XML 路径
8. POST /pressKey -> 触发文件框 KeyListener 的 ENTER 事件，加载策略
9. GET /snapshot 轮询直到策略下拉框出现目标策略
10. POST /select  -> 勾选/取消 CheckBoxList 选项
11. POST /click   -> 点击 Validate Output
12. GET /snapshot -> 读取 Validation 区域的输出 FIX 消息
13. GET /screenshot -> 保存 PNG
14. POST /click   -> 点击 Cancel 释放窗口
15. 等待目标 atdl4j 窗口消失（不要求整个 JVM 所有窗口为空）
16. 若 `exit-on-close` 生效（默认 DIRECT_JAVA/WEB_START 为 true，EXTERNAL_ATTACH 为 false）：
    POST /exit -> Agent 停止 HTTP Server 并 System.exit(0)
```

每一步 `POST` 动作后，`AgentClient` 会输出 `[automation-step]` 日志并按 `step-delay-millis` 延时，方便观察 GUI 操作过程。

## 5. 构建结构

### 5.1 Gradle 多模块

- 根项目 `atdl4j-automation`
  - `automation-agent`
  - `automation-driver`
- 使用本地安装的 Gradle 8.14.5，不生成 Wrapper，不下载 Gradle 发行包。
- `gradle.properties` 设置 `org.gradle.java.installations.auto-download=false`，并定义：
  - `atdl4j.home=../../../atdl4j-4.0.1`
  - `atdl4j.version=4.0.1-SNAPSHOT`

### 5.2 GUI 运行时类路径

`automation-driver` 中定义独立 configuration `guiRuntime`，用于启动 GUI 子进程，而不是复用驱动自身类路径：

- `atdl4j` 本地 JAR（`<atdl4j.home>/build/libs/atdl4j-ui-<version>.jar`）
- `org.slf4j:slf4j-api:1.7.36`
- `org.eclipse.swt:org.eclipse.swt.win32.win32.x86_64:4.3`
- `com.jidesoft:jide-oss:3.6.18`
- `jakarta.xml.bind:jakarta.xml.bind-api:2.3.3`
- `org.glassfish.jaxb:jaxb-runtime:2.3.7`
- `org.apache.logging.log4j:log4j-slf4j-impl:2.17.2`
- `org.apache.logging.log4j:log4j-core:2.17.2`

`prepareGuiRuntime` 任务会将这个 classpath 同步到 `automation-driver/build/gui-runtime/`，作为 IDE 运行时的回退路径。

驱动端通过 `run` / `test` 任务把以下系统属性传入应用或测试 JVM：

| 系统属性 | 来源 |
| --- | --- |
| `atdl4j.automation.launch-mode` | `-Patdl4j.launchMode`，默认 `DIRECT_JAVA` |
| `atdl4j.automation.atdl4j-home` | `atdl4j.home` 解析后的绝对路径（若配置） |
| `atdl4j.automation.agent-jar` | `automation-agent` 的 `jar` 任务输出路径 |
| `atdl4j.automation.gui-classpath` | 仅 `DIRECT_JAVA` 模式注入：`guiRuntime` 配置的 `asPath` |
| `atdl4j.automation.strategy-file` | 默认 atdl4j `Example CheckBoxList.xml`，可用 `-Patdl4j.strategyFile` 覆盖（也支持 URL） |
| `atdl4j.automation.jnlp-url` | `-Patdl4j.jnlpUrl`（`WEB_START` 必填） |
| `atdl4j.automation.javaws-executable` | `-Patdl4j.javawsExecutable`，默认 `javaws` |
| `atdl4j.automation.javaws-arguments` | `-Patdl4j.javawsArgs`，逗号分隔 |
| `atdl4j.automation.target-pid` | `-Patdl4j.targetPid` |
| `atdl4j.automation.target-process-match` | `-Patdl4j.targetProcessMatch`，逗号分隔 |
| `atdl4j.automation.agent-port` | `-Patdl4j.agentPort`，默认 `0`（随机端口） |
| `atdl4j.automation.exit-on-close` | `-Patdl4j.exitOnClose`，默认随启动模式（外部模式为 `false`） |
| `atdl4j.automation.output-dir` | Demo：`build/demo-output`；测试：`build/test-output` |
| `atdl4j.automation.step-delay-millis` | 测试默认 `0`；Demo 默认取 `application.properties` 的 `500` |

非 `DIRECT_JAVA` 模式不会运行 `prepareGuiRuntime`，也不解析 `guiRuntime` classpath；因此 JWS 模式不依赖本地 atdl4j JAR 构建产物。

### 5.3 目标 GUI 进程启动参数

`DIRECT_JAVA` 模式下，`GuiProcessLauncher` 启动目标 JVM 时附加：

- `--add-modules jdk.httpserver`：Agent HTTP 服务所需模块
- `-Dfile.encoding=UTF-8`
- `-Dlog4j.configurationFile=file:///...`：从驱动资源 `log4j2-atdl4j-gui.xml` 提取到临时文件的静默日志配置
- `-cp <guiRuntime classpath>`
- 主类：`org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp`
- 工作目录：`atdl4j.home`（若存在）

`WEB_START` 模式下，驱动执行 `javaws [javaws-arguments] <jnlp-url>`，继承标准输出/错误（便于观察 JWS 日志），并在 `startup-timeout-seconds` 内通过 `TargetProcessLocator` 从新出现的进程里匹配目标 JVM。`EXTERNAL_ATTACH` 模式只解析目标 PID，不启动任何进程。

`Atdl4jGuiFixture.loadStrategyLocation` / Demo 的策略路径支持 `http://`、`https://`、`file:` 等 URL，以适配 JWS 沙箱下目标应用无法读取驱动本地路径的情况。

## 6. 自动化 Fixtures 架构

`Atdl4jGuiFixture` 封装完整生命周期，JIDE/AWT 组件 Fixture 基于它操作具体组件：

```text
Atdl4jGuiFixture
 ├── 启动/注入/发现窗口/等待/加载策略（本地路径或 URL）/校验输出/截图/关闭
 ├── 目标窗口关闭断言（isAtdl4jWindowOpen），不要求 windows() 全空
 ├── exit-on-close 策略：外部进程默认仅关闭窗口、不发送 /exit、不强制终止
 ├── JideClockControlFixture -> JideDateSpinnerFixture
 │      └── 通过 name + className 定位 com.jidesoft.spinner.DateSpinner
 └── AwtWindowFixture / AwtContainerFixture / AwtComponentFixture
        └── 基于 snapshot 的 awtType / layout / bounds / background + AWT 事件操作
```

测试用例：

| 测试类 | 覆盖内容 |
| --- | --- |
| `JideClockFixtureTest` | 加载 `fixtures/jide-clock-strategy.xml`；通过自定义 Fixture 校验/启用/操作 JIDE `DateSpinner`；校验 `9992`/`9991` FIX 输出 |
| `AwtFixtureTest` | AWT `Window`、`GridBagLayout`/`BorderLayout`、布局边界、`WINDOW_CLOSING`、`ItemEvent`/`ItemListener`（Enable/disable 复选框） |

## 7. 产物

- Demo 截图：`automation-driver/build/demo-output/*.png`
- 测试截图：`automation-driver/build/test-output/*.png`
- 测试报告：`automation-driver/build/reports/tests/test/index.html`
- 测试结果 XML：`automation-driver/build/test-results/test/*.xml`
