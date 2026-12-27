package org.atdl4j.automation.demo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.atdl4j.automation.agent.AgentAttacher;
import org.atdl4j.automation.agent.AgentClient;
import org.atdl4j.automation.agent.AgentInfo;
import org.atdl4j.automation.agent.ComponentInfo;
import org.atdl4j.automation.agent.ComponentSelector;
import org.atdl4j.automation.agent.HealthInfo;
import org.atdl4j.automation.agent.Snapshot;
import org.atdl4j.automation.agent.WindowInfo;
import org.atdl4j.automation.config.AutomationProperties;
import org.atdl4j.automation.gui.GuiProcess;
import org.atdl4j.automation.gui.GuiProcessLauncher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class GuiAutomationDemo {
    private static final Logger log = LoggerFactory.getLogger(GuiAutomationDemo.class);
    private static final String STRATEGY_NAME = "CheckBoxList Tests";
    private static final String OPEN_CHECKBOX = "c_OpenClose/button/e_Open";
    private static final String CLOSE_CHECKBOX = "c_OpenClose/button/e_Close";
    private static final String FILE_SELECTION_BORDER = "Load FIXatdl XML File";
    private static final String VALIDATION_BORDER = "Validation";

    private final AutomationProperties properties;
    private final GuiProcessLauncher guiProcessLauncher;
    private final AgentAttacher agentAttacher;

    public GuiAutomationDemo(AutomationProperties properties, GuiProcessLauncher guiProcessLauncher,
            AgentAttacher agentAttacher) {
        this.properties = properties;
        this.guiProcessLauncher = guiProcessLauncher;
        this.agentAttacher = agentAttacher;
    }

    public DemoResult run() {
        long startedAt = System.currentTimeMillis();
        Duration startupTimeout = Duration.ofSeconds(properties.getStartupTimeoutSeconds());
        Duration actionTimeout = Duration.ofSeconds(properties.getActionTimeoutSeconds());
        Path outputDir = Path.of(properties.getOutputDir()).toAbsolutePath().normalize();
        String strategyLocation = resolveStrategyLocation();
        Path agentJar = resolveAgentJar();
        try {
            Files.createDirectories(outputDir);
        } catch (IOException e) {
            throw new AutomationException("Failed to create output directory " + outputDir + ": " + e.getMessage(), e);
        }

        List<Path> screenshots = new ArrayList<>();
        GuiProcess guiProcess = guiProcessLauncher.launch();
        log.info("atdl4j GUI process started: pid={}, external={}", guiProcess.pid(), guiProcess.isExternal());
        try {
            Path portFile = outputDir.resolve("agent-port.txt");
            int agentPort = agentAttacher.attach(guiProcess, agentJar, portFile, startupTimeout, properties.getAgentPort(),
                    properties);
            log.info("Automation step delay: {} ms", properties.getStepDelayMillis());
            AgentClient client = new AgentClient("127.0.0.1", agentPort, actionTimeout,
                    Duration.ofMillis(properties.getStepDelayMillis()));

            HealthInfo health = awaitHealth(client, startupTimeout);
            log.info("Automation agent is healthy: pid={}, port={}, status={}", health.pid(), health.port(), health.status());
            AgentInfo agentInfo = client.agentInfo();
            log.info("Agent info: java={}, atdl4jLoadedClasses={}, instrumentationAvailable={}, canRetransformClasses={}",
                    agentInfo.javaVersion(), agentInfo.atdl4jLoadedClassCount(),
                    agentInfo.instrumentationAvailable(), agentInfo.canRetransformClasses());

            WindowInfo window = awaitAtdl4jWindow(client, startupTimeout);
            log.info("Found atdl4j window: id={}, title='{}', showing={}, size={}x{}",
                    window.id(), window.title(), window.showing(), window.width(), window.height());

            Snapshot initial = client.snapshot(window.id());
            log.info("Initial GUI snapshot contains {} components ({} showing)", initial.components().size(),
                    initial.components().stream().filter(ComponentInfo::showing).count());

            ComponentSelector fileField = new ComponentSelector()
                    .window(window.id())
                    .roleContains("TextField")
                    .borderTitle(FILE_SELECTION_BORDER);
            ComponentInfo fileFieldInfo = findComponent(initial, "file selection text field", component -> component.name() == null
                    && component.role().contains("TextField") && FILE_SELECTION_BORDER.equals(component.borderTitle()));
            log.info("Setting FIXatdl strategy location on field {} to {}", fileFieldInfo.id(), strategyLocation);
            client.setText(fileField, strategyLocation);
            client.pressKey(fileField, "ENTER");

            AtomicReference<Snapshot> loadedRef = new AtomicReference<>();
            await("strategy '" + STRATEGY_NAME + "' to load", startupTimeout, () -> {
                Snapshot snapshot = client.snapshot(window.id());
                boolean comboLoaded = snapshot.components().stream()
                        .anyMatch(component -> "JComboBox".equals(component.role())
                                && component.items().contains(STRATEGY_NAME));
                boolean widgetsLoaded = snapshot.components().stream()
                        .anyMatch(component -> CLOSE_CHECKBOX.equals(component.name()));
                if (comboLoaded && widgetsLoaded) {
                    loadedRef.set(snapshot);
                    return true;
                }
                return false;
            });
            Snapshot loaded = loadedRef.get();
            screenshots.add(saveScreenshot(client, window.id(), outputDir.resolve("01-strategy-loaded.png")));

            ComponentInfo strategyCombo = findComponent(loaded, "strategy combo box", component ->
                    "JComboBox".equals(component.role()) && component.items().contains(STRATEGY_NAME));
            if (!STRATEGY_NAME.equals(strategyCombo.text())) {
                client.selectComboByValue(new ComponentSelector().window(window.id()).role("JComboBox"), STRATEGY_NAME);
                loaded = client.snapshot(window.id());
            }
            log.info("Strategy loaded: '{}' (combo items: {})", strategyCombo.text(), strategyCombo.items());

            ComponentInfo openCheckBox = findComponent(loaded, "checkbox " + OPEN_CHECKBOX,
                    component -> OPEN_CHECKBOX.equals(component.name()));
            ComponentInfo closeCheckBox = findComponent(loaded, "checkbox " + CLOSE_CHECKBOX,
                    component -> CLOSE_CHECKBOX.equals(component.name()));
            log.info("Initial checkbox state: '{}' selected={}, '{}' selected={}",
                    openCheckBox.text(), openCheckBox.selected(), closeCheckBox.text(), closeCheckBox.selected());

            client.setSelected(new ComponentSelector().window(window.id()).name(OPEN_CHECKBOX), true);
            client.setSelected(new ComponentSelector().window(window.id()).name(CLOSE_CHECKBOX), false);

            Snapshot toggled = client.snapshot(window.id());
            ComponentInfo toggledOpen = findComponent(toggled, "checkbox " + OPEN_CHECKBOX,
                    component -> OPEN_CHECKBOX.equals(component.name()));
            ComponentInfo toggledClose = findComponent(toggled, "checkbox " + CLOSE_CHECKBOX,
                    component -> CLOSE_CHECKBOX.equals(component.name()));
            if (!toggledOpen.selected() || toggledClose.selected()) {
                throw new AutomationException("Checkbox interaction failed: " + OPEN_CHECKBOX + "=" + toggledOpen.selected()
                        + ", " + CLOSE_CHECKBOX + "=" + toggledClose.selected());
            }
            log.info("Updated checkbox state: '{}' selected={}, '{}' selected={}",
                    toggledOpen.text(), toggledOpen.selected(), toggledClose.text(), toggledClose.selected());

            client.click(new ComponentSelector().window(window.id()).role("JButton").text("Validate Output"));

            Snapshot validated = client.snapshot(window.id());
            ComponentInfo outputField = findComponent(validated, "validation output field", component ->
                    component.role().contains("TextField") && VALIDATION_BORDER.equals(component.borderTitle()));
            String fixMessage = outputField.text() == null ? "" : outputField.text();
            log.info("Validation output FIX message: {}", printableFixMessage(fixMessage));
            if (!fixMessage.contains("6408=1")) {
                throw new AutomationException("Expected validated FIX message to contain '6408=1' but got: "
                        + printableFixMessage(fixMessage));
            }
            screenshots.add(saveScreenshot(client, window.id(), outputDir.resolve("02-validated.png")));

            client.click(new ComponentSelector().window(window.id()).role("JButton").text("Cancel"));
            await("atdl4j window to close after clicking Cancel", Duration.ofSeconds(5),
                    () -> !isAtdl4jWindowOpen(client));
            log.info("atdl4j GUI window closed via the Cancel button");

            if (properties.isExitOnCloseEffective()) {
                client.exit(0);
                boolean exited = guiProcess.waitForExit(Duration.ofSeconds(10));
                if (!exited) {
                    log.warn("GUI process did not exit after agent /exit");
                } else {
                    log.info("atdl4j GUI process exited cleanly");
                }
            } else {
                log.info("exit-on-close disabled; leaving target JVM running (external={})", guiProcess.isExternal());
            }

            return new DemoResult(
                    guiProcess.pid(),
                    strategyLocation,
                    STRATEGY_NAME,
                    fixMessage,
                    List.copyOf(screenshots),
                    System.currentTimeMillis() - startedAt);
        } finally {
            if (guiProcess.isAlive()) {
                if (guiProcess.isExternal()) {
                    log.info("Leaving externally launched atdl4j GUI process running: pid={}", guiProcess.pid());
                } else {
                    log.warn("Cleaning up atdl4j GUI process pid={}", guiProcess.pid());
                    guiProcess.close();
                }
            }
        }
    }

    private String resolveStrategyLocation() {
        String configured = properties.getStrategyFile();
        if (configured == null || configured.isBlank()) {
            throw new AutomationException("Property atdl4j.automation.strategy-file is required");
        }
        String location = configured.trim();
        if (location.contains("://")) {
            return location;
        }
        Path path = Path.of(location).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) {
            throw new AutomationException("Strategy file not found: " + path);
        }
        return path.toString();
    }

    private static boolean isAtdl4jWindowOpen(AgentClient client) {
        for (WindowInfo window : client.windows()) {
            if (isAtdl4jMainWindow(window)) {
                return true;
            }
        }
        return false;
    }

    private Path resolveAgentJar() {
        String configured = properties.getAgentJar();
        if (configured == null || configured.isBlank()) {
            throw new AutomationException("Property atdl4j.automation.agent-jar is required");
        }
        Path path = Path.of(configured).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) {
            throw new AutomationException("Agent JAR not found: " + path);
        }
        return path;
    }

    private HealthInfo awaitHealth(AgentClient client, Duration timeout) {
        AtomicReference<HealthInfo> healthRef = new AtomicReference<>();
        await("automation agent health", timeout, () -> {
            HealthInfo health = client.health();
            if ("UP".equalsIgnoreCase(health.status())) {
                healthRef.set(health);
                return true;
            }
            return false;
        });
        return healthRef.get();
    }

    private WindowInfo awaitAtdl4jWindow(AgentClient client, Duration timeout) {
        AtomicReference<WindowInfo> windowRef = new AtomicReference<>();
        await("atdl4j GUI window", timeout, () -> {
            for (WindowInfo window : client.windows()) {
                if (isAtdl4jMainWindow(window)) {
                    windowRef.set(window);
                    return true;
                }
            }
            return false;
        });
        return windowRef.get();
    }

    private static boolean isAtdl4jMainWindow(WindowInfo window) {
        if (window == null || !window.showing() || window.title() == null) {
            return false;
        }
        String title = window.title();
        if (title.contains("控制台") || title.toLowerCase(Locale.ROOT).contains("console")) {
            return false;
        }
        return title.contains("atdl4j");
    }

    private Path saveScreenshot(AgentClient client, String windowId, Path target) {
        try {
            byte[] png = client.screenshot(windowId);
            Files.write(target, png);
            log.info("Saved GUI screenshot: {}", target);
            return target;
        } catch (IOException e) {
            throw new AutomationException("Failed to save screenshot " + target + ": " + e.getMessage(), e);
        }
    }

    private static ComponentInfo findComponent(Snapshot snapshot, String description, Predicate<ComponentInfo> predicate) {
        return snapshot.components().stream()
                .filter(predicate)
                .findFirst()
                .orElseThrow(() -> new AutomationException("GUI component not found: " + description));
    }

    private static void await(String description, Duration timeout, BooleanSupplier condition) {
        long deadline = System.nanoTime() + timeout.toNanos();
        Throwable lastError = null;
        while (System.nanoTime() < deadline) {
            try {
                if (condition.getAsBoolean()) {
                    return;
                }
                lastError = null;
            } catch (Throwable t) {
                lastError = t;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AutomationException("Interrupted while waiting for " + description, e);
            }
        }
        throw new AutomationException("Timed out after " + timeout.toMillis() + " ms waiting for " + description
                + (lastError != null ? ": " + lastError.getMessage() : ""), lastError);
    }

    private static String printableFixMessage(String fixMessage) {
        if (fixMessage == null) {
            return "";
        }
        return fixMessage.replace('\u0001', '|').replaceAll("[\\p{Cntrl}]", "?");
    }
}
