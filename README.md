# atdl4j-automation

GUI automation project for the local atdl4j Swing tester application.

- Driver: Java 21
- Agent: compiled with `--release 8` (bytecode major 52) for Oracle Java 8 Web Start compatibility
- Spring Boot 4.2.0 (Spring Framework 7.1.0)
- Gradle 8.14.5 (uses the locally installed Gradle; no Gradle wrapper or distribution download)
- Dynamic Java Agent injection (`VirtualMachine.attach` + `agentmain`) into the running atdl4j GUI JVM
- Launch modes: `DIRECT_JAVA` (default), `WEB_START` (Oracle `javaws`), `EXTERNAL_ATTACH`

## Documentation

Detailed documentation is available in [docs/README.md](./docs/README.md):

- [Technical architecture](./docs/architecture.md)
- [Working principles](./docs/principles.md)
- [Running guide and configuration](./docs/running.md)
- [Launch modes and Oracle Java Web Start compatibility](./docs/launch-modes.md)
- [Notes and limitations](./docs/notes-and-limitations.md)
- [Agent HTTP API reference](./docs/api-reference.md)
- [Testing guide](./docs/testing-guide.md)
- [Extension guide](./docs/extension-guide.md)
- [Design decisions](./docs/design-decisions.md)
- [Troubleshooting and debugging](./docs/troubleshooting.md)
- [Glossary](./docs/glossary.md)

## Modules

| Module | Description |
| --- | --- |
| `automation-agent` | Self-contained Java agent (`Agent-Class` / `Premain-Class`) injected into the atdl4j GUI JVM. Exposes a localhost HTTP control API for Swing window/component discovery, text input, key presses, clicks, checkbox/combo/spinner selection, screenshots, and graceful exit. |
| `automation-driver` | Spring Boot 4.2.0 application that launches the atdl4j Swing GUI process, injects the agent, drives the GUI through the agent API, and runs the demo and GUI test fixtures. |

### Custom GUI fixtures

`automation-driver` provides reusable custom fixtures under `org.atdl4j.automation.fixtures`:

| Fixture | Purpose |
| --- | --- |
| `Atdl4jGuiFixture` | Custom test lifecycle fixture: starts the atdl4j GUI JVM, injects the agent, waits for the window, loads a FIXatdl strategy file, validates output, captures screenshots and cleans up the process. |
| `JideDateSpinnerFixture` | Custom component fixture for JIDE `com.jidesoft.spinner.DateSpinner` (extends `javax.swing.JSpinner`). Verifies the JIDE component type, reads its formatted value, and sets formatted/date/time values through the agent `/setSpinnerValue` endpoint. |
| `JideClockControlFixture` | Composite fixture for atdl4j `ClockT` controls. Locates the JIDE `dateclock` / `timeclock` spinners by control id, toggles the optional enable checkbox and sets date/time values. |
| `AwtWindowFixture` | Custom fixture for `java.awt.Window` base windows (atdl4j `JFrame`): verifies AWT window type/bounds/showing state and closes using an AWT `WINDOW_CLOSING` event. |
| `AwtContainerFixture` | Custom fixture for AWT `Container` and layout managers (`GridBagLayout`, `BorderLayout`, etc.): verifies layouts, component bounds and parent containment. |
| `AwtComponentFixture` | Custom fixture for AWT/Swing component interactions: AWT item/action event dispatch (`setSelected`, `click`), text input and component lookup by id/name/role. |

Example integration tests:

- `JideClockFixtureTest` loads `src/test/resources/fixtures/jide-clock-strategy.xml`, operates the JIDE date and time spinners via the custom fixtures, and validates the generated `9992` / `9991` FIX tags.
- `AwtFixtureTest` verifies atdl4j's AWT-based window/container/layout behaviour (`java.awt.Window`, `java.awt.GridBagLayout`, `java.awt.BorderLayout`, laid-out bounds), AWT `WINDOW_CLOSING` handling, and AWT `ItemEvent`/`ItemListener` behaviour of the **Enable/disable** checkbox.

The agent uses only JDK APIs (`java.lang.instrument`, `com.sun.net.httpserver`, Swing/AWT) and does not require additional runtime dependencies inside the target process. It is compiled for Java 8 bytecode compatibility, so it can be injected into Java 8 Oracle Web Start targets as well as the local Java 21 target. In `DIRECT_JAVA` mode the target GUI is launched on the Java 21 runtime with the atdl4j JAR and its runtime dependencies on the classpath; see [docs/launch-modes.md](./docs/launch-modes.md) for `WEB_START` and `EXTERNAL_ATTACH`.

## Prerequisites

1. JDK 21 on `JAVA_HOME`.
2. Locally installed Gradle (tested with Gradle 8.14.5).
3. Local atdl4j checkout with a built JAR at `<atdl4j.home>/build/libs/atdl4j-ui-4.0.1-SNAPSHOT.jar`.
   Default `atdl4j.home` is `../../../atdl4j-4.0.1` (relative to this project), overridable in `gradle.properties` or with `-Patdl4j.home=...`.
   Build it once with the local Gradle if needed: `gradle -p <atdl4j-home> jar`.
4. Dependencies are resolved from the local Gradle cache; the project builds and runs with `--offline`.

## Build

```powershell
cd E:\repos\otcc-testing\app\atdl4j-automation
gradle build --offline --console=plain
```

The `build` task also runs the GUI integration tests (`JideClockFixtureTest`, `AwtFixtureTest`), which launch the atdl4j Swing GUI, inject the agent and operate the JIDE `DateSpinner` and AWT-based GUI functionality. To run only the tests:

```powershell
gradle :automation-driver:test --offline --console=plain
```

Test screenshots are written to `automation-driver/build/test-output/`. Tests run with `step-delay-millis=0` by default; pass `"-Patdl4j.stepDelayMillis=500"` to watch the test steps slowly.

## Run the GUI automation demo

```powershell
gradle :automation-driver:run --offline --console=plain
```

The demo:

1. Starts `org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp` in a separate JVM.
2. Injects `automation-agent` into that JVM via the JDK Attach API and waits for the control API.
3. Finds the atdl4j window and snapshots its Swing component tree.
4. Loads `Example CheckBoxList.xml` through the GUI file field (set text + ENTER).
5. Toggles the first CheckBoxList control (`Open` on, `Close` off).
6. Clicks **Validate Output** and verifies the FIX message contains `6408=1`.
7. Saves screenshots to `automation-driver/build/demo-output/` and closes the GUI via **Cancel**.
8. Stops the GUI process through the agent `/exit` endpoint.

Each GUI operation is logged as `[automation-step] POST ...` and followed by a configurable pause
(`atdl4j.automation.step-delay-millis`, default `500` ms in `application.properties`) so the user can
observe the detailed GUI operation process step by step.

```powershell
# Slower/faster visible demo (quote the -P property in PowerShell)
gradle :automation-driver:run --offline --console=plain "-Patdl4j.stepDelayMillis=1000"
gradle :automation-driver:run --offline --console=plain "-Patdl4j.stepDelayMillis=0"
```

Expected log line: `=== atdl4j GUI automation demo PASSED ===`.

## Agent control API

Default bind address is `127.0.0.1`; when injected dynamically the driver requests port `0` and receives the bound port through an agent port file.

| Method | Endpoint | Description |
| --- | --- | --- |
| GET | `/health` | Agent liveness and PID. |
| GET | `/agent/info` | JVM info, instrumentation capabilities, loaded atdl4j class count. |
| GET | `/windows` | Displayable top-level windows. |
| GET | `/snapshot?window=w0` | Flat Swing component tree with roles, className, text, names, border titles, state, combo/list items, AWT base type (`awtType`), layout manager (`layout`), bounds (`x/y/width/height`) and background colour. |
| GET | `/screenshot?window=w0` | PNG render of the window. |
| POST | `/click` | Click a matching button. |
| POST | `/setText` | Set text on a matching text component. |
| POST | `/pressKey` | Invoke key listeners on a matching component (e.g. `key=ENTER`). |
| POST | `/select` | Set checkbox/toggle selection state. |
| POST | `/selectCombo` | Select a combo box item by value or index. |
| POST | `/setSpinnerValue` | Set a `JSpinner` value using its editor format (supports JIDE `DateSpinner` date/time editors and numeric editors). |
| POST | `/closeWindow` | Dispatch window closing and dispose. |
| POST | `/exit` | Stop the agent and terminate the GUI JVM. |

Component selectors are query parameters: `id`, `window`, `role`, `roleContains`, `className`, `classNameContains`, `text`, `textContains`, `name`, `nameContains`, `borderTitle`, `borderTitleContains`, `index`.

## Configuration

Driver properties (`automation-driver/src/main/resources/application.properties`, overridable via system properties / environment):

- `atdl4j.automation.demo-enabled` (default `true`)
- `atdl4j.automation.atdl4j-home`
- `atdl4j.automation.gui-classpath` (set by the Gradle `run` task from the `guiRuntime` configuration)
- `atdl4j.automation.gui-runtime-dir` (fallback when `gui-classpath` is not set; default `build/gui-runtime`)
- `atdl4j.automation.agent-jar`
- `atdl4j.automation.strategy-file`
- `atdl4j.automation.output-dir`
- `atdl4j.automation.startup-timeout-seconds`
- `atdl4j.automation.action-timeout-seconds`
- `atdl4j.automation.step-delay-millis` (delay between GUI operations, default `500`; override with `-Datdl4j.automation.step-delay-millis=...` or `"-Patdl4j.stepDelayMillis=..."`)
- `atdl4j.automation.java-executable` (optional; defaults to `java.home/bin/java`)

Launch / Web Start configuration (also settable via Gradle properties such as `-Patdl4j.launchMode=WEB_START`):

- `atdl4j.automation.launch-mode` (`DIRECT_JAVA`, `WEB_START`, `EXTERNAL_ATTACH`)
- `atdl4j.automation.jnlp-url`, `atdl4j.automation.javaws-executable`, `atdl4j.automation.javaws-arguments`
- `atdl4j.automation.target-pid`, `atdl4j.automation.target-process-match`
- `atdl4j.automation.agent-port` (fixed port; `0` = ephemeral port file)
- `atdl4j.automation.exit-on-close` (default `true` for direct/Web Start, `false` for external attach)
- `atdl4j.automation.java8-home` (Java 8 home — JDK 8 or JRE 8 — for the Java 8 attach helper; auto-detected when possible)
- `atdl4j.automation.java8-tools-jar` (JDK 8 `tools.jar` file or a JDK 8 home containing `lib/tools.jar`; needed when only a JRE 8 is available)

Oracle Java Web Start targets are supported end-to-end: build the signed JNLP distribution in the atdl4j project (`gradle prepareJws --offline`), serve `build/jws` over HTTP, and run with `-Patdl4j.launchMode=WEB_START -Patdl4j.jnlpUrl=... -Patdl4j.javawsExecutable=... -Patdl4j.java8Home=...`. See [docs/launch-modes.md](./docs/launch-modes.md) and atdl4j `docs/java-web-start.md`.
