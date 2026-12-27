# 扩展开发指南

本文档说明如何在现有架构上扩展 Agent 能力、Selector、Fixtures、配置项、测试策略与文档。

## 1. 扩展 Agent 动作或查询接口

以新增一个动作 `POST /myAction` 为例：

1. **在 `GuiAutomationService` 增加业务方法**
   - 所有 Swing/AWT 访问必须通过 `onEdt(...)` 在 EDT 执行；
   - 参数校验失败抛 `ApiException(400, "...")`；
   - 找不到组件抛 `ApiException(404, "...")`；
   - 组件禁用等状态冲突抛 `ApiException(409, "...")`；
   - 如涉及新 JSON 字段，使用 `Json.ObjectBuilder` 构造响应。
2. **在 `AutomationHttpServer.handle(...)` 注册路由**
   - `GET` 查询类先 `requireMethod(method, "GET")`，动作类用 `POST`；
   - 返回成功统一 `sendSuccess(exchange)` 或 `sendJson(...)`；
   - 参数从 `query` 取，必要时校验必填参数（如 `value`）。
3. **在驱动端 `AgentClient` 增加方法**
   - 使用 `postAction(path, params)` / `get(path, params, timeout)` 统一处理错误、日志与步骤延时；
   - 如需 selector，使用驱动端 `ComponentSelector.toQueryParameters()`。
4. **更新文档与测试**
   - 更新 [api-reference.md](./api-reference.md)、[running.md](./running.md) 的接口表；
   - 在 `automation-agent` 增加纯逻辑测试（若可测）；
   - 在 GUI 测试中验证新动作（必要时新增策略资源）。

## 2. 扩展 Selector 条件

Selector 在两处定义：

- Agent：`automation-agent/.../ComponentSelector.java`
- Driver：`automation-driver/.../agent/ComponentSelector.java`

步骤：

1. Agent `ComponentSelector` 增加字段、`fromQuery` 读取、`hasNoCriteria` 纳入、getter、`toString` 输出；
2. Agent `GuiAutomationService.matches(...)` 增加匹配逻辑；
3. Driver `ComponentSelector` 增加 fluent setter 并在 `toQueryParameters()` 写入；
4. 更新 `ComponentSelectorTest`（至少覆盖缺省条件、无效值）；
5. 更新文档 Selector 参数表。

匹配注意：`index` 是在所有匹配结果上按遍历顺序取第 N 个；若增加条件，确保不影响 `index` 语义。

## 3. 扩展自定义组件 Fixture

当需要操作 JIDE/AWT/其他自定义组件时：

1. 先用 `/snapshot`（或临时测试打印组件列表）确认：
   - `className`、`role`；
   - `name`（atdl4j 通常为 `c_<ControlID>/<suffix>`）；
   - `borderTitle`、`text`、`editable`、`enabled`、`layout` 等。
2. 在 `automation-driver/src/main/java/org/atdl4j/automation/fixtures/` 新建 Fixture：
   - 持有 `Atdl4jGuiFixture`；
   - 对外提供语义化方法（如 `setDate`/`enable`/`valueText`）；
   - 定位时优先使用 `name` + `className`，校验组件真实类型，避免误操作同类组件；
   - 若组件有前置状态（例如 Clock 需先勾选 enable checkbox），在 Fixture 中显式提供 `enable()`/`select...()` 并在测试中按真实流程调用。
3. 在测试中使用 Fixture，并保存关键状态截图。
4. 在 [testing-guide.md](./testing-guide.md) 补充 Fixture 说明。

当前示例：

- JIDE：`JideDateSpinnerFixture` + `JideClockControlFixture`
- AWT：`AwtWindowFixture` + `AwtContainerFixture` + `AwtComponentFixture`

## 4. 扩展测试策略 XML

1. 在 `automation-driver/src/test/resources/fixtures/` 新建 XML；
2. 根元素使用 FIXatdl 1.1 命名空间，如：
   ```xml
   <Strategies
       xmlns="http://www.fixprotocol.org/FIXatdl-1-1/Core"
       xmlns:lay="http://www.fixprotocol.org/FIXatdl-1-1/Layout"
       xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
       strategyIdentifierTag="847" versionIdentifierTag="958">
     <Strategy name="MyStrategy" uiRep="My Strategy" wireValue="1" providerID="TEST">
       ...
     </Strategy>
   </Strategies>
   ```
3. 参数类型与控件类型的 `xsi:type` 必须匹配 atdl4j 生成的 JAXB 类型（例如 `LocalMktDate_t`、`UTCTimeOnly_t`、`lay:Clock_t`）；JWS 场景请将策略部署到目标可访问的 HTTP(S) URL，并通过 `loadStrategyLocation` / `-Patdl4j.strategyFile=...` 传入；
4. 测试中 `gui.loadStrategy(file, "<Strategy uiRep 或 name>")`，期望名是 `Atdl4jHelper.getStrategyUiRepOrName`：有 `uiRep` 用 `uiRep`，否则用 `name`；
5. 运行测试验证解析与控件创建；如触发异常/模态框，先检查 XML 格式与必填属性。

## 5. 扩展配置项

以新增 `atdl4j.automation.my-option` 为例：

1. `AutomationProperties` 增加字段 + getter/setter（提供合理默认值）；
2. 若 Demo 默认值应来自外部，加入 `application.properties`；
3. 若 Gradle `run`/`test` 需注入系统属性：
   - 在 `automation-driver/build.gradle` 对应任务添加 `systemProperty`；
   - 测试中通过 `TestAutomationProperties.fromSystemProperties()` 或手动从系统属性读取并设置；
4. 更新 [running.md](./running.md) 配置表与根 README；
5. 如属性影响行为，补充测试。

注意：Gradle 属性名含点号时，PowerShell 调用必须加双引号（例如 `"-Patdl4j.stepDelayMillis=500"`）。

## 6. 扩展步骤延时/日志行为

- 延时与步骤日志集中在 `AgentClient.postAction(...)` → `pauseBetweenSteps(...)`；
- 若新增动作希望不延时（如关闭/退出），在 `pauseBetweenSteps` 排除对应路径；
- 如需不同动作不同延时可扩展配置（例如 map/额外属性），但需保持默认单值配置的简单性；
- 不要让 GET 查询/轮询也执行步骤延时，否则等待逻辑会被拖慢。

## 7. Agent 扩展的 Java 8 兼容约束

由于 Agent 需兼容 Oracle Java 8 Web Start 目标，扩展 `automation-agent` 时必须保持 Java 8 字节码与 API 兼容：

- 不使用 records、pattern matching、switch expression、text block 等 Java 9+ 语法；
- 不使用 `ProcessHandle`、`Files.writeString`、`String.isBlank`、`Stream.toList`、`Path.of` 等 Java 9+ API；
- 新增 Agent 类后运行 `gradle :automation-agent:jar --offline`，并用 `javap -verbose -cp automation-agent/build/libs/automation-agent-*.jar <class>` 确认 `major version: 52`；
- 如新增网络/文件权限需求，评估 JWS SecurityManager 沙箱影响并记录到 [launch-modes.md](./launch-modes.md) 与 [notes-and-limitations.md](./notes-and-limitations.md)。

Fixture 扩展时：

- 关闭窗口的断言应判断目标 atdl4j 窗口消失（复用 `gui.isAtdl4jWindowOpen()`），不要断言 `agent.windows().isEmpty()`；
- 清理逻辑应尊重 `exit-on-close`，不要强杀 `EXTERNAL_ATTACH` 外部进程；
- 策略加载优先使用 `loadStrategyLocation` 以同时支持本地路径和 URL。

## 8. 新增文档

- 新主题放入 `docs/`，并在 [docs/README.md](./README.md) 的导航表中登记；
- 使用相对链接引用其他文档；
- 同步更新根 [README.md](../README.md) 的必要入口。

## 9. 提交前检查清单

- [ ] `gradle build --offline --console=plain` 通过；
- [ ] 如修改 Agent，确认 class major version 为 52 且 Agent 单元测试通过；
- [ ] 新 GUI 测试在默认（0 延时）和慢速（如 200ms）下均可通过；
- [ ] 无残留 `SwingAtdl4jTesterApp` 进程（外部附着目标按预期保留）；
- [ ] 变更涉及 Agent API/Selector 时更新 `api-reference.md`；
- [ ] 变更涉及 Fixture/测试时更新 `testing-guide.md`；
- [ ] 变更涉及配置/命令时更新 `running.md` 与根 README；
- [ ] 变更涉及启动方式/JWS 时更新 `launch-modes.md`；
- [ ] 不引入未在本地缓存/未声明的依赖，保持离线可构建。
