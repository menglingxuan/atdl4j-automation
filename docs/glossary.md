# 术语表

| 术语 | 说明 |
| --- | --- |
| atdl4j | FIXatdl 的开源 Java 实现，提供根据 FIXatdl XML 生成交易策略输入界面的能力；本工程自动化目标为其 Swing Tester 应用 |
| FIXatdl | FIX Algorithmic Trading Definition Language，用于描述算法交易策略参数与界面的 XML 标准 |
| FIX 消息 | FIX 协议消息；atdl4j 校验后输出 `tag=value` 片段，字段间分隔符为 SOH (`\u0001`) |
| Swing | Java 轻量级 GUI 工具包，atdl4j Swing UI 主体使用 |
| AWT | Java 早期 GUI/图形基础库；Swing 构建在 AWT 基础类（`Component`/`Container`/`Window`、布局、事件、`Color` 等）之上 |
| EDT | Event Dispatch Thread，Swing/AWT 事件调度线程；所有组件状态修改与事件处理在此线程执行 |
| JIDE / jide-oss | JIDE 开源组件库；atdl4j 仅在 Swing Clock 控件中使用 `com.jidesoft.spinner.DateSpinner` |
| DateSpinner | JIDE 增强型日期/时间 JSpinner，`com.jidesoft.spinner.DateSpinner extends javax.swing.JSpinner` |
| ClockT | FIXatdl 的时钟控件类型；atdl4j Swing 默认映射到 `SwingJideClockWidget` |
| Java Agent | 通过 `premain` 或 `agentmain` 注入目标 JVM 的 Java 组件，可接收 `Instrumentation` 实例 |
| Oracle Java Web Start (JWS) | Oracle JDK 8 时代的应用分发/启动机制，通过 `javaws <jnlp>` 启动应用；JDK 11+ 已移除 |
| `LaunchMode` | 本工程三种目标启动模式：`DIRECT_JAVA`、`WEB_START`、`EXTERNAL_ATTACH` |
| `TargetProcessLocator` | `WEB_START` / `EXTERNAL_ATTACH` 下按显式 PID 或命令行模式发现目标 GUI JVM 的组件 |
| `WEB_START` | 驱动调用 `javaws` 启动 JNLP，从新出现的进程中定位目标 JVM 并注入 Agent |
| `EXTERNAL_ATTACH` | 附加到已启动的外部/JWS GUI 进程，默认只关闭窗口、不退出且不强杀该进程 |
| 固定端口模式 | 通过 `agent-port > 0` 让 Agent 监听指定端口，不写 `agent-port.txt`；用于 JWS 沙箱禁止写文件或权限受限场景 |
| `exit-on-close` | 控制结束时是否发送 `/exit` 退出目标 JVM；外部附着模式默认 `false`，直接/Web Start 模式默认 `true` |
| Java 8 字节码（major 52） | `automation-agent` 以 `--release 8` 编译，使 Agent 可注入 Java 8 目标 JVM |
| Attach API | JDK 的 `com.sun.tools.attach` 模块，允许本机进程附加到另一 JVM 并加载 Agent |
| `agentmain` | Java Agent 在动态附加时执行的入口方法 |
| `premain` | Java Agent 在 JVM 启动时通过 `-javaagent` 执行的入口方法 |
| `Instrumentation` | Java Agent 获取的 JDK 接口，提供类加载信息、redefine/retransform 能力等 |
| Agent 控制 API | 注入到 GUI JVM 的 `AutomationHttpServer` 暴露的 localhost HTTP 接口 |
| 快照（Snapshot） | 通过 `/snapshot` 获取的扁平组件树 JSON，包含组件属性与 AWT/布局信息 |
| Selector | 按 `id/window/role/className/text/name/borderTitle/...` 匹配组件的查询条件 |
| 窗口 ID | `w0`、`w1`... 来自可显示顶层窗口的当前顺序；随窗口集合变化可能变化 |
| 组件 ID | 组件树路径，如 `w0/0/1/2`；随树结构变化可能失效 |
| `awtType` | 快照中组件的最具体 AWT 基础类型：`java.awt.Window`、`java.awt.Container`、`java.awt.Component` |
| `layout` | 容器当前 `LayoutManager` 的全类名，如 `java.awt.GridBagLayout`、`java.awt.BorderLayout` |
| Fixture | 封装测试准备/操作/清理的可复用测试夹具；本工程含生命周期 Fixture 与组件 Fixture |
| `Atdl4jGuiFixture` | 自定义 GUI 生命周期 Fixture：启动 GUI、注入 Agent、加载策略、校验、截图、清理 |
| `JideDateSpinnerFixture` | 操作 JIDE `DateSpinner` 的组件 Fixture |
| `JideClockControlFixture` | 操作 atdl4j Clock 控件（enable checkbox + date/time spinner）的组合 Fixture |
| `AwtWindowFixture` | 操作/校验 AWT 窗口（含 `WINDOW_CLOSING` 事件）的 Fixture |
| `AwtContainerFixture` | 校验 AWT 容器/布局/边界的 Fixture |
| `AwtComponentFixture` | 组件查找、AWT 事件操作、文本/背景读取的通用 Fixture |
| 步骤延时（step delay） | 每次 GUI 操作后的可配置等待，用于让人观察操作过程；`atdl4j.automation.step-delay-millis` |
| `agent-port.txt` | Agent 动态附加时写出的端口文件，驱动读取后连接控制 API |
| 离线构建 | 使用 `--offline` 仅从本地 Gradle 缓存解析依赖，不进行网络下载 |
| guiRuntime | `automation-driver` 中专门用于启动目标 GUI 子进程的依赖配置 |
| `prepareGuiRuntime` | 将 `guiRuntime` JAR 同步到 `build/gui-runtime/` 的 Gradle 任务 |
| FIX Tag 示例 | atdl4j 示例策略中如 `6408`（CheckBoxList 参数）、`847`（StrategyID）、`9992`/`9991`/`9994`（测试用自定义参数） |
| UTC 转换 | atdl4j `DateTimeConverter` 输出 FIX 线值时将日期/时间统一按 UTC 格式化，可能与本地显示时区不同 |
| LocalMktDateT / UTCTimeOnlyT / UTCTimestampT | FIXatdl 日期/时间参数类型；影响 ClockT 显示日期/时间 spinner 及 UTC 转换行为 |
| SOH | FIX 消息字段分隔符控制字符 `\u0001`；JSON 中会被转义 |
