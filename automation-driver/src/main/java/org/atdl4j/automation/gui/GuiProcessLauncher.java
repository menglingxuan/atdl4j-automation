package org.atdl4j.automation.gui;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.atdl4j.automation.config.AutomationProperties;
import org.atdl4j.automation.config.LaunchMode;
import org.atdl4j.automation.demo.AutomationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class GuiProcessLauncher {
    private static final Logger log = LoggerFactory.getLogger(GuiProcessLauncher.class);
    private static final String GUI_MAIN_CLASS = "org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp";

    private final AutomationProperties properties;

    public GuiProcessLauncher(AutomationProperties properties) {
        this.properties = properties;
    }

    public GuiProcess launch() {
        LaunchMode launchMode = properties.resolvedLaunchMode();
        log.info("Target GUI launch mode: {}", launchMode);
        switch (launchMode) {
            case EXTERNAL_ATTACH:
                return launchExternalAttach();
            case WEB_START:
                return launchWebStart();
            case DIRECT_JAVA:
            default:
                return launchDirectJava();
        }
    }

    private GuiProcess launchDirectJava() {
        Path javaExecutable = properties.javaExecutablePath();
        if (!Files.isRegularFile(javaExecutable)) {
            throw new AutomationException("Java executable not found: " + javaExecutable);
        }
        String classpath = resolveGuiClasspath();

        List<String> command = new ArrayList<>();
        command.add(javaExecutable.toString());
        // The injected agent uses the JDK HTTP server module.
        command.add("--add-modules");
        command.add("jdk.httpserver");
        command.add("-Dfile.encoding=UTF-8");
        Path log4jConfig = resolveLog4jConfig();
        if (log4jConfig != null) {
            command.add("-Dlog4j.configurationFile=" + log4jConfig.toUri());
        }
        command.add("-cp");
        command.add(classpath);
        command.add(GUI_MAIN_CLASS);

        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(true);
        processBuilder.inheritIO();
        Path atdl4jHome = resolveAtdl4jHome();
        if (atdl4jHome != null) {
            processBuilder.directory(atdl4jHome.toFile());
        }

        log.info("Starting atdl4j Swing GUI: {}", String.join(" ", command));
        try {
            Process process = processBuilder.start();
            installShutdownHook(process);
            return GuiProcess.direct(process);
        } catch (IOException e) {
            throw new AutomationException("Failed to start atdl4j GUI process: " + e.getMessage(), e);
        }
    }

    private GuiProcess launchWebStart() {
        String jnlpUrl = requireNonBlank(properties.getJnlpUrl(), "atdl4j.automation.jnlp-url");
        List<String> command = new ArrayList<>();
        command.add(resolveJavawsExecutable());
        if (properties.getJavawsArguments() != null) {
            for (String argument : properties.getJavawsArguments()) {
                if (argument != null && !argument.trim().isEmpty()) {
                    command.add(argument.trim());
                }
            }
        }
        command.add(jnlpUrl);

        Set<Long> preExistingPids = TargetProcessLocator.currentPids();
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(true);
        processBuilder.inheritIO();
        Path atdl4jHome = resolveAtdl4jHome();
        if (atdl4jHome != null) {
            processBuilder.directory(atdl4jHome.toFile());
        }

        log.info("Starting atdl4j GUI via Java Web Start: {}", String.join(" ", command));
        Process launcherProcess;
        try {
            launcherProcess = processBuilder.start();
        } catch (IOException e) {
            throw new AutomationException("Failed to start Java Web Start command '" + command.get(0) + "': "
                    + e.getMessage(), e);
        }
        installShutdownHook(launcherProcess);
        try {
            long targetPid = TargetProcessLocator.findWebStartTargetPid(properties, launcherProcess, preExistingPids,
                    Duration.ofSeconds(properties.getStartupTimeoutSeconds()));
            log.info("Java Web Start target GUI JVM discovered: pid={} (launcher pid={})",
                    targetPid, launcherProcess.pid());
            return GuiProcess.managed(targetPid, launcherProcess);
        } catch (RuntimeException e) {
            log.warn("Cleaning up Java Web Start launcher after target discovery failure");
            destroyManagedTree(launcherProcess);
            throw e;
        }
    }

    private GuiProcess launchExternalAttach() {
        long targetPid = TargetProcessLocator.resolveExternalPid(properties);
        log.info("Attaching to externally launched atdl4j GUI JVM: pid={} (process will not be forcibly terminated)", targetPid);
        return GuiProcess.external(targetPid);
    }

    private String resolveJavawsExecutable() {
        String configured = properties.getJavawsExecutable();
        if (configured == null || configured.trim().isEmpty()) {
            configured = "javaws";
        }
        Path path = Path.of(configured);
        if (Files.isRegularFile(path)) {
            return path.toAbsolutePath().normalize().toString();
        }
        return configured;
    }

    private String resolveGuiClasspath() {
        String configured = properties.getGuiClasspath();
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        Path runtimeDir = Path.of(properties.getGuiRuntimeDir()).toAbsolutePath().normalize();
        if (!Files.isDirectory(runtimeDir)) {
            throw new AutomationException("GUI runtime classpath is not configured and directory does not exist: " + runtimeDir);
        }
        try (Stream<Path> files = Files.list(runtimeDir)) {
            List<String> jars = files
                    .filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .map(path -> path.toAbsolutePath().toString())
                    .toList();
            if (jars.isEmpty()) {
                throw new AutomationException("No JAR files found in GUI runtime directory: " + runtimeDir);
            }
            return String.join(File.pathSeparator, jars);
        } catch (IOException e) {
            throw new AutomationException("Failed to scan GUI runtime directory " + runtimeDir + ": " + e.getMessage(), e);
        }
    }

    private Path resolveAtdl4jHome() {
        String home = properties.getAtdl4jHome();
        if (home == null || home.isBlank()) {
            return null;
        }
        Path path = Path.of(home).toAbsolutePath().normalize();
        return Files.isDirectory(path) ? path : null;
    }

    private Path resolveLog4jConfig() {
        try (InputStream input = GuiProcessLauncher.class.getResourceAsStream("/log4j2-atdl4j-gui.xml")) {
            if (input == null) {
                return null;
            }
            Path config = Files.createTempFile("atdl4j-gui-log4j2-", ".xml");
            Files.copy(input, config, StandardCopyOption.REPLACE_EXISTING);
            config.toFile().deleteOnExit();
            return config;
        } catch (IOException e) {
            log.warn("Unable to prepare GUI log4j2 configuration: {}", e.getMessage());
            return null;
        }
    }

    private static String requireNonBlank(String value, String propertyName) {
        if (value == null || value.trim().isEmpty()) {
            throw new AutomationException("Property " + propertyName + " is required for WEB_START launch mode");
        }
        return value.trim();
    }

    private void installShutdownHook(Process process) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (process.isAlive()) {
                destroyManagedTree(process);
            }
        }, "atdl4j-gui-shutdown"));
    }

    private static void destroyManagedTree(Process process) {
        if (!process.isAlive()) {
            return;
        }
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }
}
