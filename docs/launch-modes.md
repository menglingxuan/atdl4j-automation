# 启动模式与 Oracle Java Web Start 兼容性

本文说明 `atdl4j-automation` 对三种目标 GUI 启动方式的兼容设计，重点覆盖“通过 Oracle Java Web Start (JWS) 启动 atdl4j”的场景。

## 1. 背景与结论

- Oracle Java Web Start (`javaws`) 只存在于 Oracle JDK 8；JDK 11+ 已移除 JWS。因此 JWS 目标通常是 **Java 8 JVM**。
- 原来的 Agent 以 Java 21 字节码编译（class major version 65），无法注入 Java 8 目标。
- 本次改造后：
  - `automation-agent` 使用 `--release 8` 编译（class major version 52），可在 Java 8 与 Java 21 目标 JVM 中加载。
  - Driver 仍然运行在 Java 21 / Spring Boot 4.2.0，通过 JDK 21 的 Attach API 附加到目标进程。
  - 新增 `DIRECT_JAVA`、`WEB_START`、`EXTERNAL_ATTACH` 三种启动模式。
  - 支持显式目标 PID / 进程命令行匹配、固定 Agent 端口、URL 策略位置、目标窗口级别关闭断言以及外部进程非破坏式清理。

> 结论：**Agent 控制协议与 GUI 驱动能力与启动方式无关，JWS 兼容的关键在 Agent 字节码版本、Java 8 Attach 方式、目标 JVM 定位、AWT AppContext 隔离、端口/文件权限与窗口/进程生命周期处理。**
>
> 本仓库已在真实 Oracle JDK 8u202 `javaws` + `jp2launcher` 环境完成 `WEB_START` 端到端验证（Java 8 JWS 目标启动、Agent 注入、策略加载、控件操作、FIX 校验、截图、通过 `/exit` 正常退出），并验证了 `EXTERNAL_ATTACH` 与 `DIRECT_JAVA` 模式。

## 2. 三种启动模式

| 模式 | 使用场景 | 目标 JVM 获取方式 | 清理策略 |
| --- | --- | --- | --- |
| `DIRECT_JAVA`（默认） | 本地开发/回归测试 | 驱动执行 `java --add-modules jdk.httpserver -cp <guiRuntime> SwingAtdl4jTesterApp` | 最终发送 `/exit`，必要时销毁进程树 |
| `WEB_START` | 由驱动调用 `javaws` 启动 JNLP | 驱动启动 `javaws`，`TargetProcessLocator` 在新出现进程中匹配目标 JVM | 默认发送 `/exit` 并清理驱动启动的进程树 |
| `EXTERNAL_ATTACH` | JWS/桌面快捷方式等已启动的目标，或需要保留目标进程 | 按 `target-pid` 或 `target-process-match` 发现已存在 JVM | **默认不发送 `/exit`、不终止外部进程**；只关闭 GUI 窗口 |

公共行为：

- 三种模式都通过 JDK Attach API 注入同一个 `automation-agent.jar`。
- 三种模式都可配置固定 Agent 端口 `atdl4j.automation.agent-port`。
- 三种模式都使用同一套 HTTP API、Selector、Fixtures 与策略文件加载逻辑。
- 策略位置支持本地路径与 URL（`http://`、`https://`、`file:` 等）。

## 3. Java 8 Agent 兼容性

### 3.1 字节码与 API

- `automation-agent/build.gradle` 中设置 `options.release = 8`，所有 Agent class 的 major version 为 52。
- Agent 源码不使用 records、pattern matching、switch expression、`ProcessHandle`、`Files.writeString`、`String.isBlank`、`Stream.toList`、`Path.of` 等 Java 9+ 语法/API。
- Agent 已改为使用 Java 8 可用的 API：
  - PID 通过 `ManagementFactory.getRuntimeMXBean().getName()` 解析；
  - 端口文件通过 `Files.write(Path, byte[])` 写入；
  - JSON 编码与 HTTP 路由使用传统 class/switch/if-else 结构。
- HTTP 控制服务使用 `com.sun.net.httpserver`，Java 8 的 JDK 自带该模块；`DIRECT_JAVA` 模式在 Java 21 启动时显式添加 `--add-modules jdk.httpserver`，Java 8 不需要也不支持 `--add-modules`。

### 3.2 Attach 前提与 Java 8 Attach Helper

JWS 场景仍需满足 JDK Attach 的基本条件：

- 驱动与目标必须在**同一台主机、同一用户**下运行（Attach API 不支持远程附加）。
- 目标进程必须存活，且 JVM 未禁用附加（部分安全加固或容器策略可能禁用）。
- Windows 上进程完整性级别/权限、安全软件拦截也可能影响附加。

实测发现：**JDK 21 Attach API 客户端对 Java 8u202 JWS 目标执行 `loadAgent` 会失败**（`AgentLoadException: Failed to load agent library: 0`），而 Java 8 自带 `tools.jar` 的 Attach API 可以成功注入。因此驱动增加了 Java 8 attach helper：

- 驱动自动从目标进程可执行路径（`jp2launcher.exe`/`java.exe` 的上级目录）、`javaws-executable` 或 `java8-home` 属性解析 Java 8 home；home 可以是 JDK 8，也可以是仅含 `lib/rt.jar` 的 JRE 8。
- 嵌入资源 `java8-attach-helper.jar` 由单独的 Java 8 字节码编译任务生成，使用 Java 8 的 `java.exe + tools.jar` 执行 `VirtualMachine.attach/loadAgent`。
- `tools.jar` 默认取自 JDK 8 home 的 `lib/tools.jar`；如果 `java8-home` 是 JRE 8（没有 `lib/tools.jar`），可通过 `atdl4j.automation.java8-tools-jar`（Gradle 属性 `-Patdl4j.java8ToolsJar=...`）单独指定一个 JDK 8 的 `tools.jar` 或 JDK 8 home 目录。
- 若无法自动识别 Java 8 home，可显式配置 `-Patdl4j.java8Home=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202` 或 `-Patdl4j.java8Home=E:\tools\jre-8u202-windows-x64\jre1.8.0_202`（JRE 方案需同时配置 `-Patdl4j.java8ToolsJar=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202\lib\tools.jar`）。
- 直接启动 Java 21 目标时仍使用 JDK 21 原生 Attach API，不受影响。

## 4. 目标 JVM 定位（TargetProcessLocator）

### 4.1 显式 PID（最可靠）

```powershell
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=EXTERNAL_ATTACH" `
  "-Patdl4j.targetPid=12345"
```

系统属性：`atdl4j.automation.target-pid`。适用于任何启动方式，推荐在自动化流水线中优先使用。

### 4.2 进程命令行匹配

未设置 `targetPid` 时，按 `targetProcessMatch` 匹配进程命令行（大小写不敏感的子串匹配）。默认模式：

- `SwingAtdl4jTesterApp`
- `org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp`

`WEB_START` 模式还会自动加入以下匹配模式：

- 配置的 `jnlp-url` 原文；
- `jnlp-url` 的标准 Base64 编码（Oracle 8u202 的 `jp2launcher.exe` 命令行使用 `-ma <base64(JNLP URL)>` 传递 JNLP 地址）；
- `jp2launcher`（Java Web Start 实际 GUI JVM 进程名）。

匹配规则：

- `WEB_START` 启动前记录已有 PID 集合，只匹配启动后新出现的进程，避免误附加旧 GUI。
- `javaws.exe` 包装进程通常很快退出（exit 0）并生成 `jp2launcher.exe`；定位器不会因启动器退出而立即失败，而是继续等待到启动超时。
- 同时匹配到 `javaws` 启动器与子进程时优先选择非启动器进程；JWS 实际窗口由 `jp2launcher.exe` 承载。
- `EXTERNAL_ATTACH` 若匹配到多个进程会报错并列出 PID/命令行，此时应改用显式 `target-pid`。

## 5. JWS 沙箱与权限注意事项

Oracle JWS 默认在 SecurityManager 沙箱中运行未签名/受限应用，可能影响 Agent 与驱动协作：

1. **端口文件写入被拒绝**
   - 动态端口模式要求目标进程写 `<output>/agent-port.txt`。
   - 解决：配置固定端口 `-Patdl4j.agentPort=19000`，Agent 参数变为 `port=19000`，不再写端口文件。
   - 固定端口需确保端口未被占用；同一主机并发执行多个目标时应为每个目标分配不同端口。
2. **HTTP Server 绑定 localhost 被拒绝**
   - `AutomationHttpServer` 需要创建 `ServerSocket`。JWS 沙箱可能要求 `SocketPermission`。
   - 解决：为 JNLP/应用配置所需权限（如签名并申请 `all-permissions`），或在企业策略允许的范围内部署；这是 JWS 侧权限配置，不是 Driver 能绕过的限制。
3. **目标无法读取驱动本地策略文件**
   - 沙箱可能阻止 JWS 应用读取任意本地文件。
   - 解决：将策略 XML 放到可访问的 HTTP(S) 位置，`atdl4j.automation.strategy-file` 或 Fixture `loadStrategyLocation(...)` 直接传 URL；或通过 JWS 权限配置允许读取特定目录。
4. **JNLP 参数/模块限制**
   - Java 8 无 `--add-modules`；Agent 不需要该参数。若未来目标迁移到带 `jdk.httpserver` 模块化的 JVM，需在 JNLP 的 `j2se/java` 参数或启动脚本中确保模块可用。
   - JWS 通常还会创建 splash/console 等额外窗口。
5. **日志配置差异**
   - `DIRECT_JAVA` 会附加 `-Dlog4j.configurationFile=...` 静默日志；JWS 模式由 JNLP/目标环境决定日志配置，Driver 不注入该参数。

## 5.1 JWS 中的 AWT AppContext 隔离

Oracle JWS（8u202）会创建多个 AWT `AppContext`/`AppContext` EventQueue（`AWT-EventQueue-0/1/2`）。动态注入到 Attach Listener 线程的 Agent HTTP 线程没有继承应用的 AppContext，直接调用 `SwingUtilities.isEventDispatchThread()`/`invokeAndWait` 会因 `AppContext` 为空而出现 `NullPointerException`，`ImageIO` 在 HTTP 线程初始化也会失败。

Agent 的处理方式：

- 检测到无 AppContext（`NullPointerException`/`SecurityException`）时，反射枚举 `sun.awt.AppContext.getAppContexts()` 及其 `EventQueue`；
- 在候选 EventQueue 上通过 `InvocationEvent` 探测窗口标题，选择包含 atdl4j 主窗口（且排除 Java 控制台）的 EventQueue 并缓存；
- 所有 Swing/AWT 操作（包括 PNG `ImageIO.write` 编码）都在该 EventQueue 的 EDT 上执行；
- `/windows` 返回该应用 AppContext 的窗口，避免把 Java Console 等 JWS 额外窗口当作目标窗口。

## 6. 窗口与断言兼容性

JWS 可能创建 splash、console、安全提示等额外顶层窗口，且主窗口的 ID 不保证是 `w0`。因此：

- `Atdl4jGuiFixture` 通过“标题包含 `atdl4j`、`showing=true`，且排除含 `控制台`/`console` 的窗口”查找目标窗口。
- 关闭窗口后的断言使用 `isAtdl4jWindowOpen()` / 目标窗口消失，不再使用 `agent.windows().isEmpty()`。
- `AwtWindowFixture.closeWithWindowEvent()` 与 `AwtFixtureTest`、`GuiAutomationDemo` 均改为目标窗口关闭语义。
- 截图和快照始终基于发现到的目标窗口 ID。

## 7. 进程生命周期与清理

`atdl4j.automation.exit-on-close` 控制结束时是否通过 Agent `/exit` 退出目标 JVM：

- 显式配置时以配置为准（`true`/`false`）。
- 未配置时：
  - `DIRECT_JAVA`：默认 `true`；
  - `WEB_START`：默认 `true`；
  - `EXTERNAL_ATTACH`：默认 `false`。

清理行为：

- `DIRECT_JAVA`：`GuiProcess` 包装驱动启动的进程，退出失败时可销毁进程树。
- `WEB_START`：`GuiProcess` 记录目标 JVM PID 与 `javaws` 启动进程；清理时若启动的进程树仍存活则终止。目标发现失败时也会清理启动器。
- `EXTERNAL_ATTACH`：`GuiProcess` 是只读外部句柄，`close()` 不会终止目标进程；即使窗口关闭后 JVM 仍存活，也不会强杀。

## 8. 配置示例

```powershell
# 1) 默认直接启动（回归测试/本地 Demo）
gradle :automation-driver:run --offline --console=plain

# 2) 由 Driver 启动 JWS（本环境已实测的 Oracle JDK 8u202 便携包示例）
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=WEB_START" `
  "-Patdl4j.jnlpUrl=http://127.0.0.1:8765/atdl4j.jnlp" `
  "-Patdl4j.javawsExecutable=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202\jre\bin\javaws.exe" `
  "-Patdl4j.agentPort=19010" `
  "-Patdl4j.java8Home=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202"

# 2b) 仅使用 Oracle JRE 8（无 JDK）：java8-home 指向 JRE，tools.jar 单独指定（本环境已实测）
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=WEB_START" `
  "-Patdl4j.jnlpUrl=http://127.0.0.1:8765/atdl4j.jnlp" `
  "-Patdl4j.javawsExecutable=E:\tools\jre-8u202-windows-x64\jre1.8.0_202\bin\javaws.exe" `
  "-Patdl4j.agentPort=19010" `
  "-Patdl4j.java8Home=E:\tools\jre-8u202-windows-x64\jre1.8.0_202" `
  "-Patdl4j.java8ToolsJar=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202\lib\tools.jar"

# 3) 附加到已经通过 JWS 启动的 atdl4j，并保留进程
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=EXTERNAL_ATTACH" `
  "-Patdl4j.targetPid=12345" `
  "-Patdl4j.agentPort=19000" `
  "-Patdl4j.java8Home=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202" `
  "-Patdl4j.exitOnClose=false"

# 4) 使用进程命令行模式而不是显式 PID
gradle :automation-driver:run --offline --console=plain `
  "-Patdl4j.launchMode=EXTERNAL_ATTACH" `
  "-Patdl4j.targetProcessMatch=atdl4j.jnlp,atdl4j-client.jar"
```

PowerShell 中带点号的 `-P` 属性请加引号。

## 9. 验证记录与已知限制

已验证（本环境 Oracle JDK 8u202 便携包 `E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202` + atdl4j `build/jws` 自签名 JNLP）：

- `WEB_START`（固定端口与动态端口）端到端 Demo 通过：`javaws` 启动 → 发现 `jp2launcher.exe` → Java 8 attach helper 注入 Agent → Java 8 JWS 目标操作 CheckBoxList、校验 FIX、截图 → `/exit` 正常退出。
- **仅 JRE 8 + 单独 `tools.jar` 的 `WEB_START` Demo 通过**：使用 Oracle JRE 8 便携目录 `E:\tools\jre-8u202-windows-x64\jre1.8.0_202`（无 `lib/tools.jar`）作为 `java8-home` 与 `javaws`，通过 `-Patdl4j.java8ToolsJar=E:\tools\jdk-8u202-windows-x64\jdk1.8.0_202\lib\tools.jar` 提供 `tools.jar`，日志显示 `Using Java 8 attach helper (java=...\jre1.8.0_202\bin\java.exe, tools.jar=...\lib\tools.jar)`，目标 `jp2launcher.exe` 运行于该 JRE 8，Demo PASSED；移除 `java8ToolsJar` 后注入按预期超时失败并给出配置提示。
- `EXTERNAL_ATTACH` 附加到已运行的 JWS 目标 Demo 通过，外部进程按预期保留。
- `DIRECT_JAVA` 在 Java 21 目标上的回归 Demo 通过。

已知限制：

- Oracle JDK 8u202 是过期版本，JWS 会做过期检查；本地测试在用户 `deployment.properties` 设置 `deployment.expiration.check.enabled=false`，并在 `security/exception.sites` 加入 JNLP 来源站点。自签名应用首次/更新后仍会显示一次“安全警告”确认框，需接受一次（或使用受信任 CA 证书签名）；`WEB_START` 全自动运行前应完成一次确认或使用受信任证书。
- JWS 目标的 SecurityManager 需要对动态注入的 agent JAR 授予权限（`javaws.policy` 定向 `AllPermission` grant）；未授权会出现 `SocketPermission "listen,resolve"` 拒绝。
- Java 8 目标必须有可用的 JDK 8 `lib/tools.jar` 供 attach helper 使用；仅 JRE 8 环境可将 `java8-home` 指向该 JRE，并通过 `java8-tools-jar`（`-Patdl4j.java8ToolsJar=...`）单独指定 JDK 8 的 `lib/tools.jar`。
- Attach API 仅限本机同用户；远程 JWS 或跨用户附加无法通过当前 Driver 实现。
- JWS 目标 JVM 命令行格式因 Java 8 版本、Windows 平台和 JNLP 启动器实现而异；已支持 Base64 JNLP URL 与 `jp2launcher`，必要时仍可用 `target-pid` 或自定义 `target-process-match`。
- 当前 Agent HTTP 传输基于 `com.sun.net.httpserver`；若未来 JWS 环境无法提供/开放 HTTP server 能力，可考虑改为纯 `java.base` Socket 传输（需另行扩展协议，未包含在本次改造中）。
