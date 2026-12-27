# 设计决策与权衡

本文档记录当前自动化工程关键设计选择、原因与权衡，便于后续维护和评审。

## 1. 工程定位与目标

- 目标：对本地 atdl4j Swing Tester GUI 做真实 GUI 自动化验证，覆盖标准 Swing、JIDE 自定义组件与 AWT 基础能力；并兼容通过 Oracle Java Web Start 启动的 atdl4j 目标（Java 8）。
- 非目标：不替代 atdl4j 自身的单元测试；不直接测试 SWT 应用；不提供生产级远程控制平台。

## 2. 模块拆分

| 决策 | 原因 |
| --- | --- |
| 拆分为 `automation-agent` 与 `automation-driver` 两个 Gradle 子模块 | Agent 必须注入到目标 GUI JVM 且尽量轻量/无第三方依赖；Driver 使用 Spring Boot 管理配置、流程与测试。二者依赖边界清晰。 |
| Agent 使用纯 JDK 实现 | 动态附加时避免额外依赖注入、类冲突与打包迁移成本；Swing/AWT/JSpinner 能力均可直接用 JDK API 实现。 |
| Driver 使用非 Web 的 Spring Boot 4.2.0 应用 | 只需依赖注入/配置绑定/日志与 ApplicationRunner，无需要 Web 容器；`WebApplicationType.NONE` 启动快。 |
| 使用本地 Gradle，不生成 Wrapper | 满足“使用本地 Gradle、不下载 Gradle 发行包”的要求；`org.gradle.java.installations.auto-download=false` 避免自动下载 JDK。 |

## 3. Java Agent 接入方式

| 决策 | 原因 |
| --- | --- |
| 使用动态附加（Attach API + `agentmain`）而非仅 `-javaagent` | 无需改变目标应用的启动方式，对已启动 GUI 进程注入；同时保留 `premain` 以支持启动时附加。 |
| Agent 使用 `--release 8` 编译（class major 52） | Oracle Java Web Start 只存在于 JDK 8；Agent 字节码与 API 必须兼容 Java 8，Driver 保持 Java 21。 |
| Agent 参数支持 `port=0` + `portFile` 与固定端口 `port=<n>` | 默认随机端口避免冲突；JWS 沙箱可能禁止目标写端口文件，固定端口是可配置替代方案。 |
| 使用 localhost HTTP + JSON | 实现简单，JDK 内置 HttpServer/HttpClient 即可；易调试（可用 curl/Invoke-RestMethod 直接查看）；相比 RMI/JMX 更少依赖和配置。 |
| Agent 内动作在 EDT 同步执行 | Swing 线程安全要求；驱动动作返回即可断言结果，减少竞态；HTTP 请求超时用于捕获阻塞。 |
| 每个目标 JVM 单 Agent 实例 | 避免重复附加启动多个服务；通过静态变量保护。 |
| 提供 `DIRECT_JAVA` / `WEB_START` / `EXTERNAL_ATTACH` 三种启动模式 | 兼顾本地回归、由 Driver 拉起 JWS、以及附加到用户已启动 JWS 的场景；共享同一套 Agent 与 Fixtures，避免分叉。 |
| 目标 JVM 定位优先显式 `target-pid`，辅以命令行匹配 | JWS 启动器与实际应用 JVM PID 不同、命令行随版本变化；显式 PID 最可靠，命令行匹配提供便利入口。 |
| 外部附着进程使用只读 `GuiProcess` 句柄 | 外部 JWS 进程不由 Driver 拥有；清理时仅关闭窗口、默认不发送 `/exit`、绝不强制终止。 |

权衡/代价：

- JDK 动态附加会有告警，未来 JDK 可能收紧；
- 本地 HTTP 无认证，只能在可信环境使用；
- 同步动作会被模态对话框阻塞（已在 Fixtures 中规避）。

## 4. 组件发现与定位

| 决策 | 原因 |
| --- | --- |
| 使用扁平组件快照（DFS）而非只暴露 Java 对象引用 | 驱动端无需加载 atdl4j/JIDE 类，也不依赖目标内部实现；JSON 化便于断言、日志、调试。 |
| 同时提供路径 `id` 与语义条件（`name`/`role`/`text`/`borderTitle`/`className`） | `id` 简单直接但易随树变化；atdl4j 的 `Component.getName()`、边框标题等语义定位更稳定。 |
| Selector 采用“所有条件 AND + index” | 可表达精确组合；`index` 处理重复项；简单可预测。 |
| 快照包含隐藏组件并暴露 `showing/visible` | 能检查可见性/禁用状态，便于测试 Enable/disable、Show/Hide 等行为；由调用方筛选 showing 组件。 |
| 暴露 `awtType` / `layout` / 边界 / `background` | 支持 AWT 布局与事件测试；同时为未来颜色校验等扩展预留信息。 |

## 5. 动作语义

| 决策 | 原因 |
| --- | --- |
| `/click` 使用 `AbstractButton.doClick()` | 触发完整按钮模型/监听器事件，行为接近用户点击，且无需原生鼠标事件。 |
| `/select` 仅在状态不同时 `doClick()` | 幂等，避免重复事件导致 atdl4j 状态规则重复执行。 |
| `/setText` 直接 `setText` | 快速确定；触发 DocumentListener；复杂逐字符输入非当前目标。 |
| `/pressKey` 直接调用 `KeyListener` | 在已附加后台 GUI 场景中，对无原生键盘焦点组件 `dispatchEvent(KeyEvent)` 曾阻塞 EDT；直接调用监听器可稳定触发 atdl4j 文件框 ENTER 加载。代价：不支持 KeyBindings/IME/全局快捷键。 |
| `/setSpinnerValue` 通过 Editor 格式解析 | 与控件显示格式一致；JIDE `DateSpinner` 继承 `JSpinner`，无需 JIDE 编译依赖即可操作。 |
| `/screenshot` 使用 `Window.printAll` 离屏渲染 | 不依赖桌面截屏权限/可见焦点；可稳定生成 PNG。代价：无原生窗口装饰/弹窗。 |
| `/closeWindow` 派发 `WINDOW_CLOSING` | 走 AWT 窗口事件链，验证 `DISPOSE_ON_CLOSE` 行为；`/exit` 单独负责结束 JVM（因 EDT 非 daemon）。 |
| 关闭断言采用“目标 atdl4j 窗口消失”而非 `windows().isEmpty()` | JWS 可能保留 splash/console 等额外窗口，且窗口 ID 不保证固定；按标题匹配目标窗口更稳健。 |
| 策略加载支持路径与 URL（`loadStrategyLocation` / `strategy-file`） | JWS 沙箱可能不允许读取驱动本地文件；HTTP(S) 策略位置是沙箱下可行方案。 |

## 6. JIDE 与 AWT 处理策略

| 决策 | 原因 |
| --- | --- |
| JIDE 仅通过通用 `JSpinner` 能力操作；Driver 用专门 Fixture 识别 `DateSpinner` | atdl4j 只有 ClockT 使用 JIDE `DateSpinner`（且继承 JSpinner）；Agent 保持零依赖，Fixture 提供类型校验与日期/时间语义 API。 |
| AWT 测试通过快照元数据 + 现有动作完成，不新增重量级 AWT 专用接口 | atdl4j 不直接用重量级 AWT 控件，而是基于 AWT 基类/布局/事件；现有 snapshot 与事件动作足够覆盖，减少接口膨胀。 |
| 测试用自定义 `jide-clock-strategy.xml` | atdl4j 默认 `showDateInputOnTimestampClockControl=false`，示例 Clock 策略仅生成时间 spinner；自定义策略同时覆盖日期与时间 JIDE spinner。 |

## 7. 步骤延时与可观察性

| 决策 | 原因 |
| --- | --- |
| 延时统一放在驱动端 `AgentClient.postAction` 成功后 | 覆盖 Demo 与所有 Fixtures，行为一致；只需一处配置/日志；不影响 HTTP GET 轮询。 |
| 默认 Demo 500ms、测试 0ms | Demo 面向人工观察；测试/构建追求速度；同一属性可覆盖两者便于调试。 |
| 每个 POST 输出 `[automation-step]` | 让日志与 GUI 过程对应，方便定位失败步骤与演示。 |
| 排除 `/exit`、`/closeWindow` 延时 | 关闭流程无需等待，避免无意义延迟。 |

## 8. 构建与依赖策略

| 决策 | 原因 |
| --- | --- |
| 独立 `guiRuntime` configuration，且仅 `DIRECT_JAVA` 模式解析/同步 | 目标 GUI 进程只需要 atdl4j 及其运行时依赖，不混入 Spring/Jackson 等驱动依赖；JWS 模式不依赖本地 atdl4j JAR，避免无谓依赖解析与构建。 |
| 使用 `--offline` 验证 | 满足无网络/不下载 Gradle 包要求；依赖来自本地缓存。 |
| 固定缓存兼容版本（`commons-logging:1.4.0`、`org.jspecify:jspecify:1.0.1`） | 本地缓存中 Spring Boot 4.2.0 / JUnit 6 的默认版本不可离线获取；显式版本保证离线构建。 |
| 将 GUI log4j 配置放到驱动资源并在运行时提取临时文件 | 使用 atdl4j 原配置 `status="debug"` 会产生大量日志噪声；独立静默配置使 Demo 输出清晰。 |

## 9. 已知权衡与后续方向

- 模态对话框导致同步动作超时：未来可增加异步动作/模态窗口检测/对话框操作能力；
- 无通用鼠标事件与右键菜单测试：可扩展 `MouseEvent`/PopupMenu 支持；
- SWT 应用未覆盖：如需覆盖，需要单独 SWT Agent 控制层；
- 动态 Agent 未来 JDK 兼容性需持续关注；
- 当前单 GUI 进程/单输出目录顺序测试：如需并行需扩展端口文件命名、固定端口分配与进程管理；
- Oracle JWS 真实环境（JDK 8 `javaws`、SecurityManager 沙箱、真实 JNLP 进程命令行）需要在目标部署环境做端到端确认；当前环境仅验证了 Java 8 字节码、启动模式/定位单元测试、直接启动与模拟外部附着；
- JWS 沙箱若禁止绑定 localhost HTTP 端口，则需要调整 JWS 权限/签名或未来改用纯 `java.base` Socket 传输。
