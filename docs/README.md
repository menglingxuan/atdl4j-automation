# atdl4j-automation 文档

`atdl4j-automation` 是 atdl4j GUI 应用的自动化测试工程。默认目标是本地 atdl4j 的 Swing 测试应用
`org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp`。

## 文档导航

### 核心文档

| 文档 | 说明 |
| --- | --- |
| [architecture.md](./architecture.md) | 技术架构：模块划分、进程边界、类职责、数据流、构建结构 |
| [principles.md](./principles.md) | 技术原理：Java Agent 动态注入、HTTP 控制 API、Swing/AWT/JIDE 操作、Fixtures 与等待/延时机制 |
| [running.md](./running.md) | 运行方式：环境准备、构建、Demo、测试、配置项、Agent API、Selector 与排障 |
| [launch-modes.md](./launch-modes.md) | 启动模式与 Oracle Java Web Start 兼容性：Java 8 Agent、目标 PID 发现、固定端口、JWS 沙箱与生命周期 |
| [notes-and-limitations.md](./notes-and-limitations.md) | 注意事项与限制：环境、动态 Agent、模态对话框、组件定位、时区、JIDE/AWT 特性、并发、安全与可移植性 |

### 参考与扩展

| 文档 | 说明 |
| --- | --- |
| [api-reference.md](./api-reference.md) | Agent HTTP API 参考：端点、参数、响应结构、Selector 规则、错误码与调用示例 |
| [testing-guide.md](./testing-guide.md) | 测试指南：测试清单、Fixtures 用法、新增 GUI 测试步骤、设计准则与报告 |
| [extension-guide.md](./extension-guide.md) | 扩展开发指南：新增 Agent 接口/Selector/Fixture/策略 XML/配置项与提交检查清单 |
| [design-decisions.md](./design-decisions.md) | 设计决策与权衡：接入方式、协议、定位策略、动作语义、JIDE/AWT 策略、延时与环境依赖 |
| [troubleshooting.md](./troubleshooting.md) | 故障排查与调试指南：诊断顺序、常见故障表、手工调试技巧与日志关键字 |
| [glossary.md](./glossary.md) | 术语表：atdl4j、FIXatdl、Agent、Selector、Fixture、AWT/JIDE 等术语 |

## 工程概览

- 语言与运行时：Driver 使用 Java 21；Agent 使用 `--release 8` 编译（class major version 52），兼容 Java 8 Oracle JWS 目标
- 应用框架：Spring Boot 4.2.0（Spring Framework 7.1.0）
- 构建工具：本地 Gradle 8.14.5，无 Gradle Wrapper，可离线构建（依赖来自本地 Gradle 缓存）
- 目标应用：`DIRECT_JAVA` 模式使用本地 atdl4j 工程构建的 `atdl4j-ui-4.0.1-SNAPSHOT.jar`；也支持 `WEB_START`（已用 Oracle JDK 8u202 `javaws` + atdl4j `prepareJws` 实测）与 `EXTERNAL_ATTACH`
- 连接方式：JDK Attach API（Java 8/JWS 目标使用嵌入的 Java 8 attach helper，支持 JDK 8 或 JRE 8 + 单独 `tools.jar`）动态注入 Java Agent，再通过 localhost HTTP 控制目标 GUI JVM

## 模块结构

```text
atdl4j-automation/
├── docs/                       # 本文档目录
├── automation-agent/           # Java Agent（纯 JDK，无第三方运行时依赖）
│   └── src/main/java/org/atdl4j/automation/agent/
│       ├── Atdl4jAutomationAgent.java   # premain / agentmain 入口
│       ├── AutomationHttpServer.java    # localhost HTTP 控制服务
│       ├── GuiAutomationService.java    # EDT 上的 Swing/AWT/JIDE 组件操作
│       ├── ComponentSelector.java      # 组件选择器
│       └── Json.java                   # 轻量 JSON 编码
├── automation-driver/          # Spring Boot 测试驱动与 Fixtures
│   └── src/main/java/org/atdl4j/automation/
│       ├── Atdl4jAutomationApplication.java
│       ├── config/AutomationProperties.java
│       ├── config/LaunchMode.java
│       ├── gui/GuiProcessLauncher.java
│       ├── gui/TargetProcessLocator.java
│       ├── agent/AgentAttacher.java
│       ├── agent/AgentClient.java
│       ├── demo/GuiAutomationDemo.java
│       └── fixtures/
│           ├── Atdl4jGuiFixture.java
│           ├── JideDateSpinnerFixture.java
│           ├── JideClockControlFixture.java
│           ├── AwtWindowFixture.java
│           ├── AwtContainerFixture.java
│           └── AwtComponentFixture.java
├── README.md
├── settings.gradle
├── build.gradle
└── gradle.properties
```

## 快速命令

```powershell
cd E:\repos\otcc-testing\app\atdl4j-automation

# 离线构建（包含 GUI 测试）
gradle build --offline --console=plain

# 执行 GUI Demo（默认步骤间延时 500ms，可观察操作过程）
gradle :automation-driver:run --offline --console=plain

# 只执行 GUI 测试
gradle :automation-driver:test --offline --console=plain

# 自定义步骤间延时（PowerShell 中带点号的 Gradle 属性需要加引号）
gradle :automation-driver:run --offline --console=plain "-Patdl4j.stepDelayMillis=1000"

# Web Start / 外部附着模式示例见 launch-modes.md
gradle :automation-driver:run --offline --console=plain "-Patdl4j.launchMode=EXTERNAL_ATTACH" "-Patdl4j.targetPid=12345"
```

更多细节请参见各专题文档。
