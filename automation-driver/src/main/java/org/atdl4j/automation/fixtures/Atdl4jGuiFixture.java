package org.atdl4j.automation.fixtures;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
import org.atdl4j.automation.demo.AutomationException;
import org.atdl4j.automation.gui.GuiProcess;
import org.atdl4j.automation.gui.GuiProcessLauncher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Custom test fixture that owns the full lifecycle of an atdl4j GUI process:
 * process launch, Java agent injection, window discovery, strategy loading and cleanup.
 */
public final class Atdl4jGuiFixture implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(Atdl4jGuiFixture.class);
    private static final String FILE_SELECTION_BORDER = "Load FIXatdl XML File";
    private static final String VALIDATION_BORDER = "Validation";
    private static final String ATDL4J_WINDOW_TITLE = "atdl4j";

    private final Duration startupTimeout;
    private final Duration actionTimeout;
    private final Path outputDir;
    private final GuiProcess guiProcess;
    private final AgentClient agent;
    private final WindowInfo window;
    private final boolean exitOnClose;
    private boolean closed;

    private Atdl4jGuiFixture(Duration startupTimeout, Duration actionTimeout,
            Path outputDir, GuiProcess guiProcess, AgentClient agent, WindowInfo window, boolean exitOnClose) {
        this.startupTimeout = startupTimeout;
        this.actionTimeout = actionTimeout;
        this.outputDir = outputDir;
        this.guiProcess = guiProcess;
        this.agent = agent;
        this.window = window;
        this.exitOnClose = exitOnClose;
    }

    public static Atdl4jGuiFixture start(AutomationProperties properties) {
        Duration startupTimeout = Duration.ofSeconds(properties.getStartupTimeoutSeconds());
        Duration actionTimeout = Duration.ofSeconds(properties.getActionTimeoutSeconds());
        Path outputDir = Path.of(properties.getOutputDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(outputDir);
        } catch (IOException e) {
            throw new AutomationException("Failed to create output directory " + outputDir + ": " + e.getMessage(), e);
        }
        Path agentJar = resolveAgentJar(properties);

        GuiProcess guiProcess = new GuiProcessLauncher(properties).launch();
        log.info("atdl4j GUI process started: pid={}, external={}", guiProcess.pid(), guiProcess.isExternal());
        try {
            int agentPort = new AgentAttacher().attach(guiProcess, agentJar, outputDir.resolve("agent-port.txt"),
                    startupTimeout, properties.getAgentPort(), properties);
            log.info("Automation step delay: {} ms", properties.getStepDelayMillis());
            AgentClient agent = new AgentClient("127.0.0.1", agentPort, actionTimeout,
                    Duration.ofMillis(properties.getStepDelayMillis()));

            HealthInfo health = awaitHealth(agent, startupTimeout);
            log.info("Automation agent is healthy: pid={}, port={}, status={}", health.pid(), health.port(), health.status());
            AgentInfo agentInfo = agent.agentInfo();
            log.info("Agent info: java={}, atdl4jLoadedClasses={}, instrumentationAvailable={}, canRetransformClasses={}",
                    agentInfo.javaVersion(), agentInfo.atdl4jLoadedClassCount(),
                    agentInfo.instrumentationAvailable(), agentInfo.canRetransformClasses());

            WindowInfo window = awaitAtdl4jWindow(agent, startupTimeout);
            log.info("Found atdl4j window: id={}, title='{}', showing={}, size={}x{}",
                    window.id(), window.title(), window.showing(), window.width(), window.height());
            return new Atdl4jGuiFixture(startupTimeout, actionTimeout, outputDir, guiProcess, agent, window,
                    properties.isExitOnCloseEffective());
        } catch (RuntimeException e) {
            guiProcess.close();
            throw e;
        }
    }

    public long guiPid() {
        return guiProcess.pid();
    }

    public AgentClient agent() {
        return agent;
    }

    public WindowInfo window() {
        return window;
    }

    public Path outputDir() {
        return outputDir;
    }

    public Snapshot snapshot() {
        return agent.snapshot(window.id());
    }

    public ComponentInfo find(String description, Predicate<ComponentInfo> predicate) {
        return findIn(snapshot(), description, predicate);
    }

    public ComponentInfo findIn(Snapshot snapshot, String description, Predicate<ComponentInfo> predicate) {
        return snapshot.components().stream()
                .filter(predicate)
                .findFirst()
                .orElseThrow(() -> new AutomationException("GUI component not found: " + description));
    }

    public Optional<ComponentInfo> findOptional(Predicate<ComponentInfo> predicate) {
        return snapshot().components().stream().filter(predicate).findFirst();
    }

    public Snapshot loadStrategy(Path strategyFile, String expectedStrategyName) {
        Path file = strategyFile.toAbsolutePath().normalize();
        if (!Files.isRegularFile(file)) {
            throw new AutomationException("Strategy file not found: " + file);
        }
        return loadStrategyLocation(file.toString(), expectedStrategyName);
    }

    public Snapshot loadStrategyLocation(String strategyLocation, String expectedStrategyName) {
        if (strategyLocation == null || strategyLocation.trim().isEmpty()) {
            throw new AutomationException("Strategy location must not be blank");
        }
        String location = strategyLocation.trim();
        boolean remoteOrUrl = location.contains("://");
        if (!remoteOrUrl) {
            Path file = Path.of(location).toAbsolutePath().normalize();
            if (!Files.isRegularFile(file)) {
                throw new AutomationException("Strategy file not found: " + file);
            }
            location = file.toString();
        }
        ComponentSelector fileField = new ComponentSelector()
                .window(window.id())
                .roleContains("TextField")
                .borderTitle(FILE_SELECTION_BORDER);
        find("file selection text field", component -> component.role().contains("TextField")
                && FILE_SELECTION_BORDER.equals(component.borderTitle()));
        log.info("Loading FIXatdl strategy location: {}", location);
        agent.setText(fileField, location);
        agent.pressKey(fileField, "ENTER");

        AtomicReference<Snapshot> loadedRef = new AtomicReference<>();
        await("strategy '" + expectedStrategyName + "' to load", startupTimeout, () -> {
            Snapshot snapshot = snapshot();
            boolean comboLoaded = snapshot.components().stream()
                    .anyMatch(component -> "JComboBox".equals(component.role())
                            && component.items().contains(expectedStrategyName));
            if (comboLoaded) {
                loadedRef.set(snapshot);
                return true;
            }
            return false;
        });

        Snapshot loaded = loadedRef.get();
        ComponentInfo strategyCombo = findIn(loaded, "strategy combo box", component ->
                "JComboBox".equals(component.role()) && component.items().contains(expectedStrategyName));
        if (!expectedStrategyName.equals(strategyCombo.text())) {
            agent.selectComboByValue(new ComponentSelector().window(window.id()).role("JComboBox"), expectedStrategyName);
            loaded = snapshot();
        }
        log.info("Strategy loaded: '{}'", expectedStrategyName);
        return loaded;
    }

    public String validateOutput() {
        agent.click(new ComponentSelector().window(window.id()).role("JButton").text("Validate Output"));
        Snapshot validated = snapshot();
        ComponentInfo outputField = findIn(validated, "validation output field", component ->
                component.role().contains("TextField") && VALIDATION_BORDER.equals(component.borderTitle()));
        return outputField.text() == null ? "" : outputField.text();
    }

    public Path saveScreenshot(String fileName) {
        Path target = outputDir.resolve(fileName);
        try {
            Files.write(target, agent.screenshot(window.id()));
            log.info("Saved GUI screenshot: {}", target);
            return target;
        } catch (IOException e) {
            throw new AutomationException("Failed to save screenshot " + target + ": " + e.getMessage(), e);
        }
    }

    public boolean isAtdl4jWindowOpen() {
        List<WindowInfo> windows = agent.windows();
        return windows.stream().anyMatch(Atdl4jGuiFixture::isAtdl4jWindow);
    }

    public void closeWindowViaCancel() {
        if (isAtdl4jWindowOpen()) {
            agent.click(new ComponentSelector().window(window.id()).role("JButton").text("Cancel"));
            await("atdl4j window to close after clicking Cancel", Duration.ofSeconds(5),
                    () -> !isAtdl4jWindowOpen());
            log.info("atdl4j GUI window closed via the Cancel button");
        }
    }

    public void await(String description, Duration timeout, BooleanSupplier condition) {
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

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            if (exitOnClose && agent != null && guiProcess.isAlive()) {
                try {
                    agent.exit(0);
                } catch (RuntimeException e) {
                    log.debug("Agent exit request failed: {}", e.getMessage());
                }
            }
            if (exitOnClose && guiProcess.isAlive() && !guiProcess.waitForExit(Duration.ofSeconds(5))) {
                log.warn("atdl4j GUI process did not exit after agent /exit");
            }
        } finally {
            if (guiProcess.isAlive()) {
                if (guiProcess.isExternal()) {
                    log.info("Leaving externally launched atdl4j GUI process running: pid={}", guiProcess.pid());
                } else {
                    guiProcess.close();
                }
            }
        }
    }

    private static Path resolveAgentJar(AutomationProperties properties) {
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

    private static HealthInfo awaitHealth(AgentClient client, Duration timeout) {
        AtomicReference<HealthInfo> healthRef = new AtomicReference<>();
        awaitCondition("automation agent health", timeout, () -> {
            HealthInfo health = client.health();
            if ("UP".equalsIgnoreCase(health.status())) {
                healthRef.set(health);
                return true;
            }
            return false;
        });
        return healthRef.get();
    }

    private static WindowInfo awaitAtdl4jWindow(AgentClient client, Duration timeout) {
        AtomicReference<WindowInfo> windowRef = new AtomicReference<>();
        awaitCondition("atdl4j GUI window", timeout, () -> {
            for (WindowInfo window : client.windows()) {
                if (isAtdl4jWindow(window)) {
                    windowRef.set(window);
                    return true;
                }
            }
            return false;
        });
        return windowRef.get();
    }

    private static boolean isAtdl4jWindow(WindowInfo window) {
        if (window == null || !window.showing() || window.title() == null) {
            return false;
        }
        String title = window.title();
        if (title.contains("控制台") || title.toLowerCase(Locale.ROOT).contains("console")) {
            return false;
        }
        return title.contains(ATDL4J_WINDOW_TITLE);
    }

    private static void awaitCondition(String description, Duration timeout, BooleanSupplier condition) {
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
}
