# 运行方式

## 1. 环境准备

| 项 | 要求 |
| --- | --- |
| 操作系统 | Windows（当前 GUI 运行时配置使用 `org.eclipse.swt.win32.win32.x86_64:4.3`） |
| JDK（Driver） | 21（`JAVA_HOME` 指向 JDK 21）；Agent 以 Java 8 字节码编译 |
| Gradle | 本地安装的 Gradle 8.14.5（不使用 Wrapper，不下载 Gradle 发行包） |
| 显示环境 | 需要可用的 Windows 桌面会话；不支持无头模式 |
| atdl4j（仅 `DIRECT_JAVA`） | 本地 atdl4j 工程已构建出 `build/libs/atdl4j-ui-4.0.1-SNAPSHOT.jar` |
| Java Web Start（仅 `WEB_START`/JWS 目标） | Oracle Java 8 `javaws`（本环境便携包位于 `E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202` 或仅 JRE 的 `E:\tools\jre-8u202-windows-x64\jre1.8.0_202`）及可访问的 JNLP 应用；Java 8 attach helper 需要 JDK 8 的 `lib/tools.jar`：使用 JDK 8 时自动获取，仅 JRE 8 时通过 `atdl4j.java8ToolsJar` 单独指定，详见 [launch-modes.md](./launch-modes.md) |
| 依赖缓存 | 工程默认使用 `--offline`，依赖需在本地 Gradle 缓存中 |

默认 atdl4j 路径：

```text
atdl4j-automation/
  gradle.properties: atdl4j.home=../../../atdl4j-4.0.1
```

即：

```text
E:\repos\otcc-testing\app\atdl4j-automation -> E:\repos\atdl4j-4.0.1
```

如 atdl4j 位置不同，可修改 `gradle.properties` 的 `atdl4j.home`，或通过 Gradle 属性覆盖：

```powershell
gradle build --offline --console=plain "-Patdl4j.home=E:/path/to/atdl4j"
```

如本地 JAR 不存在，可先在 atdl4j 工程构建：

```powershell
gradle -p E:\repos\atdl4j-4.0.1 jar --offline --console=plain
```

## 2. 构建

```powershell
cd E:\repos\otcc-testing\app\atdl4j-automation
gradle build --offline --console=plain
```

`build` 会编译 `automation-agent` 与 `automation-driver`，运行 agent 单元测试，并运行 GUI 集成测试：

- `org.atdl4j.automation.agent.ComponentSelectorTest`
- `org.atdl4j.automation.agent.JsonTest`
- `org.atdl4j.automation.config.LaunchModeTest`
- `org.atdl4j.automation.gui.TargetProcessLocatorTest`
- `org.atdl4j.automation.fixtures.JideClockFixtureTest`
- `org.atdl4j.automation.fixtures.AwtFixtureTest`

只构建不跑测试：

```powershell
gradle assemble --offline --console=plain
```

## 3. 运行 GUI 自动化 Demo

### 3.1 默认运行

```powershell
gradle :automation-driver:run --offline --console=plain
```

Demo 流程：

1. 按 `launch-mode` 启动或定位目标 GUI JVM（默认 `DIRECT_JAVA` 启动 `SwingAtdl4jTesterApp`）
2. 动态附加 `automation-agent`（支持动态端口或固定端口）
3. 查找 atdl4j 窗口并生成组件快照（按标题匹配，不假设窗口 ID）
4. 在文件选择框填入策略位置（本地路径或 URL）并按 ENTER 加载
5. 勾选 `Open`、取消 `Close`
6. 点击 **Validate Output**，校验 FIX 消息包含 `6408=1`
7. 保存截图到 `automation-driver/build/demo-output/`
8. 点击 **Cancel** 关闭窗口，并等待目标 atdl4j 窗口消失
9. 若 `exit-on-close` 生效，通过 `/exit` 退出 GUI JVM；`EXTERNAL_ATTACH` 默认保留目标进程

默认步骤间隔为 `500 ms`，控制台会打印每一步：

```text
Automation step delay: 500 ms
[automation-step] POST /setText {window=w0, roleContains=TextField, borderTitle=Load FIXatdl XML File, value=...} (next step in 500 ms)
[automation-step] POST /pressKey {window=w0, roleContains=TextField, borderTitle=Load FIXatdl XML File, key=ENTER} (next step in 500 ms)
[automation-step] POST /select {window=w0, name=c_OpenClose/button/e_Open, selected=true} (next step in 500 ms)
...
=== atdl4j GUI automation demo PASSED ===
```

### 3.2 调整步骤延时（便于观察）

PowerShell 中带点号的 Gradle 属性需要加引号：

```powershell
# 更慢：1000ms
gradle :automation-driver:run --offline --console=plain "-Patdl4j.stepDelayMillis=1000"

# 更快/关闭延时：0ms
gradle :automation-driver:run --offline --console=plain "-Patdl4j.stepDelayMillis=0"
```

也可直接修改 `automation-driver/src/main/resources/application.properties`：

```properties
atdl4j.automation.step-delay-millis=500
```

或通过 JVM 系统属性覆盖：

```powershell
gradle :automation-driver:run --offline --console=plain "-Datdl4j.automation.step-delay-millis=300"
```

> 说明：`run` 任务仅在传入 `-Patdl4j.stepDelayMillis` 时把它转换为系统属性；否则使用 `application.properties`。

### 3.3 使用 Java Web Start / 外部附着模式

先准备 atdl4j 的 JWS 分发（详见 atdl4j `docs/java-web-start.md`）：

```powershell
cd E:\repos\atdl4j-4.0.1
gradle prepareJws --offline --console=plain
# 在另一个终端启动静态 HTTP 服务，默认 JNLP codebase 为 http://127.0.0.1:8765/
python -m http.server 8765 --bind 127.0.0.1 --directory E:\repos\atdl4j-4.0.1\build\jws
```

本环境 Oracle 8u202 自签名本地测试配置（一次性）：`deployment.expiration.check.enabled=false`、`security/exception.sites` 加入 `http://127.0.0.1:8765`、首次接受“安全警告”，并在便携 JRE 的 `lib/security/javaws.policy` 中对 automation-agent JAR 添加 `AllPermission` grant（示例见 atdl4j `docs/java-web-start.md`）。完成一次确认后即可自动化启动。

```powershell
# 由 Driver 启动 javaws 并发现 jp2launcher 目标 JVM（本环境实测）
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=WEB_START" `
  "-Patdl4j.jnlpUrl=http://127.0.0.1:8765/atdl4j.jnlp" `
  "-Patdl4j.javawsExecutable=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202\jre\bin\javaws.exe" `
  "-Patdl4j.agentPort=19010" `
  "-Patdl4j.java8Home=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202"

# 仅 Oracle JRE 8（无 JDK）环境：java8Home 指向 JRE，tools.jar 单独指定（本环境实测）
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=WEB_START" `
  "-Patdl4j.jnlpUrl=http://127.0.0.1:8765/atdl4j.jnlp" `
  "-Patdl4j.javawsExecutable=E:\tools\jre-8u202-windows-x64\jre1.8.0_202\bin\javaws.exe" `
  "-Patdl4j.agentPort=19010" `
  "-Patdl4j.java8Home=E:\tools\jre-8u202-windows-x64\jre1.8.0_202" `
  "-Patdl4j.java8ToolsJar=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202\lib\tools.jar"

# 附加到已运行的 JWS/外部 GUI，默认不退出、不强杀目标进程
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=EXTERNAL_ATTACH" `
  "-Patdl4j.targetPid=12345" `
  "-Patdl4j.agentPort=19000" `
  "-Patdl4j.java8Home=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202"
```

详细参数、PID 发现规则（Base64 JNLP URL、`jp2launcher`）、Java 8 attach helper 与 JWS 沙箱注意事项见 [launch-modes.md](./launch-modes.md)。

Demo 输出文件：

```text
automation-driver/build/demo-output/01-strategy-loaded.png
automation-driver/build/demo-output/02-validated.png
```

## 4. 运行测试

### 4.1 全部驱动测试

```powershell
gradle :automation-driver:test --offline --console=plain
```

测试默认步骤延时为 `0 ms`，以保持构建速度。强制重新执行：

```powershell
gradle :automation-driver:test --rerun-tasks --offline --console=plain
```

慢速观察测试步骤：

```powershell
gradle :automation-driver:test --rerun-tasks --offline --console=plain "-Patdl4j.stepDelayMillis=500"
```

### 4.2 单个测试类/方法

```powershell
gradle :automation-driver:test --offline --console=plain --tests "org.atdl4j.automation.fixtures.AwtFixtureTest"
gradle :automation-driver:test --offline --console=plain --tests "org.atdl4j.automation.fixtures.JideClockFixtureTest"
gradle :automation-driver:test --offline --console=plain --tests "org.atdl4j.automation.fixtures.AwtFixtureTest.awtItemEventTogglesWidgetEnablement"
```

### 4.3 Agent 单元测试

```powershell
gradle :automation-agent:test --offline --console=plain
```

### 4.4 测试产物

```text
automation-driver/build/test-output/
├── awt-window-layout.png
├── awt-item-event-widgets-disabled.png
├── awt-item-event-widgets-enabled.png
├── jide-clock-fixture-before-validate.png
└── jide-clock-fixture-validated.png

automation-driver/build/reports/tests/test/index.html
automation-driver/build/test-results/test/*.xml
```

## 5. 配置项

`AutomationProperties` 前缀为 `atdl4j.automation`。

| 属性 | 默认值 | 说明 |
| --- | --- | --- |
| `atdl4j.automation.demo-enabled` | `true` | 是否执行 Spring DemoRunner |
| `atdl4j.automation.launch-mode` | `DIRECT_JAVA` | 启动模式：`DIRECT_JAVA` / `WEB_START` / `EXTERNAL_ATTACH` |
| `atdl4j.automation.jnlp-url` | 空 | `WEB_START` 模式的 JNLP URL |
| `atdl4j.automation.javaws-executable` | `javaws` | `WEB_START` 模式使用的 Java Web Start 命令 |
| `atdl4j.automation.javaws-arguments` | 空 | 传给 `javaws` 的额外参数（列表） |
| `atdl4j.automation.target-pid` | 空 | 显式指定目标 GUI JVM PID（`EXTERNAL_ATTACH` / `WEB_START`） |
| `atdl4j.automation.target-process-match` | 默认匹配 `SwingAtdl4jTesterApp` | 目标进程命令行匹配模式（逗号分隔） |
| `atdl4j.automation.agent-port` | `0` | Agent 端口；`0` 为随机端口并写端口文件，`>0` 为固定端口 |
| `atdl4j.automation.java8-home` | 自动检测 | Java 8 home（JDK 8 或含 `lib/rt.jar` 的 JRE 8），用于向 Java 8/JWS 目标注入 Agent 的 attach helper |
| `atdl4j.automation.java8-tools-jar` | 自动检测 | JDK 8 的 `tools.jar` 文件路径，或包含 `lib/tools.jar` 的 JDK 8 home 目录；仅 JRE 8 环境用于单独提供 attach helper 所需的 `tools.jar` |
| `atdl4j.automation.exit-on-close` | 随启动模式 | 结束时是否通过 `/exit` 退出目标 JVM；外部模式默认 `false` |
| `atdl4j.automation.atdl4j-home` | Gradle 注入（若配置） | 本地 atdl4j 根目录 |
| `atdl4j.automation.gui-classpath` | Gradle 注入（仅 DIRECT_JAVA） | 启动 GUI 子进程的完整类路径 |
| `atdl4j.automation.gui-runtime-dir` | `build/gui-runtime` | 未配置 `gui-classpath` 时的 JAR 目录回退 |
| `atdl4j.automation.agent-jar` | Gradle 注入 | automation-agent JAR 路径 |
| `atdl4j.automation.strategy-file` | Gradle 注入 | 默认 `Example CheckBoxList.xml` 路径；支持 URL |
| `atdl4j.automation.output-dir` | `build/demo-output` / 测试 `build/test-output` | 输出目录（端口文件、截图） |
| `atdl4j.automation.java-executable` | `java.home/bin/java(.exe)` | 启动 GUI 子进程的 Java 可执行文件（`DIRECT_JAVA`） |
| `atdl4j.automation.startup-timeout-seconds` | `30` | GUI/Agent/目标 JVM 启动等待超时 |
| `atdl4j.automation.action-timeout-seconds` | `20` | 驱动端 HTTP 动作请求超时 |
| `atdl4j.automation.step-delay-millis` | `500`（Demo）；测试 `0` | 每次 GUI 操作后的延时毫秒数 |

Gradle 相关：

| Gradle 属性 | 说明 |
| --- | --- |
| `atdl4j.home` | 本地 atdl4j 路径，默认 `../../../atdl4j-4.0.1` |
| `atdl4j.version` | atdl4j JAR 版本，默认 `4.0.1-SNAPSHOT` |
| `atdl4j.stepDelayMillis` | 覆盖 run/test 的系统属性 `atdl4j.automation.step-delay-millis` |
| `atdl4j.launchMode` | 覆盖 `atdl4j.automation.launch-mode` |
| `atdl4j.strategyFile` | 覆盖策略位置（本地路径或 URL） |
| `atdl4j.jnlpUrl` / `atdl4j.javawsExecutable` / `atdl4j.javawsArgs` | `WEB_START` 相关系统属性 |
| `atdl4j.targetPid` / `atdl4j.targetProcessMatch` | 目标 JVM 定位 |
| `atdl4j.agentPort` / `atdl4j.exitOnClose` | 固定端口与退出策略 |
| `atdl4j.java8Home` | Java 8 attach helper 使用的 Java 8 home（JDK 8 或 JRE 8；可选） |
| `atdl4j.java8ToolsJar` | attach helper 使用的 `tools.jar` 路径或 JDK 8 home 目录（仅 JRE 8 环境需要） |

## 6. Agent HTTP API

绑定 `127.0.0.1`，无认证。动态端口模式由 `agent-port.txt` 传递实际端口；配置 `agent-port > 0` 时使用固定端口且不写端口文件。

### 6.1 查询接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/health` | `{status, agent, pid, port, attachedAt}` |
| GET | `/agent/info` | JVM 信息、Instrumentation 能力、已加载 atdl4j 类数量 |
| GET | `/windows` | 所有可显示顶层窗口及其 AWT 类型/布局/边界 |
| GET | `/snapshot?window=w0` | 扁平组件树快照（窗口 + 组件列表） |
| GET | `/screenshot?window=w0` | 返回 PNG 图像（离屏 `printAll`） |

### 6.2 动作接口（POST）

| 路径 | 主要参数 | 说明 |
| --- | --- | --- |
| `/click` | selector | 点击 `AbstractButton`（`doClick`） |
| `/setText` | selector + `value` | 设置 `JTextComponent` 文本 |
| `/pressKey` | selector + `key`（`ENTER`/`TAB`/`ESCAPE`/`SPACE`/方向键等） | 调用组件注册的 `KeyListener` |
| `/select` | selector + `selected=true|false` | 设置复选框/切换按钮选中状态 |
| `/selectCombo` | selector + `value` 或 `index` | 选择 `JComboBox` 条目 |
| `/setSpinnerValue` | selector + `value` | 按编辑器格式设置 `JSpinner`（含 JIDE DateSpinner） |
| `/closeWindow` | `window` | 派发 `WindowEvent.WINDOW_CLOSING` 并释放窗口 |
| `/exit` | `code`（可选） | 停止 Agent 并退出 GUI JVM |

### 6.3 Selector 参数

`id`、`window`、`role`、`roleContains`、`className`、`classNameContains`、`text`、`textContains`、`name`、`nameContains`、`borderTitle`、`borderTitleContains`、`index`。

示例：

```text
/click?window=w0&role=JButton&text=Validate%20Output
/setText?window=w0&roleContains=TextField&borderTitle=Load%20FIXatdl%20XML%20File&value=...
/select?window=w0&name=c_OpenClose/button/e_Open&selected=true
/setSpinnerValue?window=w0&name=c_FixtureTime/timeclock&className=com.jidesoft.spinner.DateSpinner&value=12%3A34%3A56
```

## 7. 常见排障

| 现象 | 排查 |
| --- | --- |
| `Agent JAR not found` | 先执行构建，确认 `automation-agent/build/libs/automation-agent-0.1.0-SNAPSHOT.jar` 存在 |
| `atdl4j JAR` 缺失/过期 | 在 atdl4j 工程执行 `gradle -p ... jar` |
| `Failed to start GUI` / 窗口找不到 | 确认当前会话有桌面环境；检查 GUI 进程日志 |
| `GUI process exited before agent injection` | GUI 启动即失败，查看控制台输出的 atdl4j/JVM 异常 |
| HTTP 动作超时 | 可能触发了模态对话框（JOptionPane/JFileChooser/JDialog）阻塞 EDT；查看 GUI 日志与当前窗口 |
| 无法解析依赖（offline） | 确保本地 Gradle 缓存包含所需依赖（或由团队预置本地缓存）；公共依赖版本已固定，不依赖在线下载 Gradle 发行包 |
| PowerShell 属性报错 `Task '.stepDelayMillis=...' not found` | 给 `-Patdl4j.stepDelayMillis=...` 加双引号 |
| 端口文件/进程残留 | 检查 `build/demo-output/agent-port.txt`、`build/test-output/agent-port.txt` 与运行中的 `SwingAtdl4jTesterApp` JVM |
| `WEB_START` 报 `Property atdl4j.automation.jnlp-url is required` | 传 `"-Patdl4j.jnlpUrl=..."` 或配置 `application.properties` |
| `Timed out ... waiting for Java Web Start target JVM` | 检查 `javaws` 是否成功启动；用 `"-Patdl4j.targetProcessMatch=..."` 匹配实际命令行，或直接传 `"-Patdl4j.targetPid=..."` |
| 多个目标进程/误附加 | 使用显式 `target-pid`，并确认同机没有残留的 `SwingAtdl4jTesterApp`/JWS 进程 |
| JWS 沙箱拒绝写端口文件或绑定端口 | 使用固定端口 `"-Patdl4j.agentPort=19000"`，并为 JWS 配置所需签名/权限；详见 [launch-modes.md](./launch-modes.md) |
| 外部附着进程在测试后被结束 | 检查是否显式设置了 `exit-on-close=true`；外部模式默认不发送 `/exit` 且不强杀进程 |
