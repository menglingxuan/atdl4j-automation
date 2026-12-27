package org.atdl4j.automation.agent;

import com.sun.tools.attach.VirtualMachine;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.atdl4j.automation.config.AutomationProperties;
import org.atdl4j.automation.demo.AutomationException;
import org.atdl4j.automation.gui.GuiProcess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class AgentAttacher {
    private static final Logger log = LoggerFactory.getLogger(AgentAttacher.class);
    private static final String HELPER_CLASS = "org.atdl4j.automation.attach.Java8AttachHelper";
    private static final String HELPER_RESOURCE = "/java8-attach-helper.jar";
    private static final String HELPER_JAR_PROPERTY = "atdl4j.automation.java8-attach-helper-jar";
    private static volatile Path extractedHelperJar;

    public int attach(GuiProcess guiProcess, Path agentJar, Path portFile, Duration timeout) {
        return attach(guiProcess, agentJar, portFile, timeout, 0, null);
    }

    public int attach(GuiProcess guiProcess, Path agentJar, Path portFile, Duration timeout, int fixedPort) {
        return attach(guiProcess, agentJar, portFile, timeout, fixedPort, null);
    }

    public int attach(GuiProcess guiProcess, Path agentJar, Path portFile, Duration timeout, int fixedPort,
            AutomationProperties properties) {
        if (!Files.isRegularFile(agentJar)) {
            throw new AutomationException("Agent JAR not found: " + agentJar);
        }
        boolean useFixedPort = fixedPort > 0;
        if (!useFixedPort) {
            try {
                Files.deleteIfExists(portFile);
            } catch (IOException e) {
                throw new AutomationException("Failed to delete old agent port file " + portFile + ": " + e.getMessage(), e);
            }
        }

        long pid = guiProcess.pid();
        String agentArgs = useFixedPort
                ? "port=" + fixedPort
                : "port=0;portFile=" + portFile.toAbsolutePath();
        Path java8Home = resolveJava8AttachHome(properties, pid);
        Path java8HelperJar = java8Home == null ? null : resolveHelperJar();
        if (java8Home != null) {
            log.info("Using Java 8 attach helper from {} (JDK attach protocol workaround for Java 8 targets)", java8Home);
        }

        long deadline = System.nanoTime() + timeout.toNanos();
        Exception lastError = null;

        while (System.nanoTime() < deadline) {
            if (!guiProcess.isAlive()) {
                Integer exitCode = guiProcess.exitValue();
                throw new AutomationException("atdl4j GUI process exited before agent injection"
                        + (exitCode == null ? "" : " (exit code " + exitCode + ")"));
            }
            try {
                if (java8Home != null) {
                    log.info("Attaching automation agent {} to GUI pid {} via Java 8 attach helper with args '{}'",
                            agentJar.toAbsolutePath(), pid, agentArgs);
                    runJava8AttachHelper(java8Home, java8HelperJar, pid, agentJar, agentArgs);
                } else {
                    log.info("Attaching automation agent {} to GUI pid {} with JDK Attach API and args '{}'",
                            agentJar.toAbsolutePath(), pid, agentArgs);
                    VirtualMachine vm = VirtualMachine.attach(Long.toString(pid));
                    try {
                        vm.loadAgent(agentJar.toAbsolutePath().toString(), agentArgs);
                    } finally {
                        vm.detach();
                    }
                }

                if (useFixedPort) {
                    return fixedPort;
                }
                Integer port = waitForPortFile(portFile, deadline);
                if (port != null) {
                    return port;
                }
                lastError = new IllegalStateException("Agent was loaded but did not write port file: " + portFile);
            } catch (Exception e) {
                lastError = e;
                log.debug("Agent attach not ready yet: {}", e.toString());
            }
            sleep(250);
        }

        String hint = "";
        if (lastError != null && lastError.getMessage() != null
                && lastError.getMessage().contains("Failed to load agent library")) {
            hint = ". If the target is a Java 8 JVM, configure atdl4j.automation.java8-home to a JDK 8 home containing lib/tools.jar";
        }
        throw new AutomationException("Timed out after " + timeout.toMillis() + " ms injecting Java agent into GUI pid " + pid
                + (lastError != null ? ": " + lastError.getMessage() : "") + hint, lastError);
    }

    static Path resolveJava8AttachHome(AutomationProperties properties, long pid) {
        List<Path> candidates = new ArrayList<>();
        if (properties != null) {
            String configured = properties.getJava8Home();
            if (configured != null && !configured.trim().isEmpty()) {
                Path configuredPath = Path.of(configured.trim()).toAbsolutePath().normalize();
                Path home = deriveJava8Home(configuredPath);
                if (home != null) {
                    return home;
                }
                log.warn("Configured atdl4j.automation.java8-home does not contain a JDK 8 lib/tools.jar: {}", configuredPath);
            }
            String javaws = properties.getJavawsExecutable();
            if (javaws != null && !javaws.trim().isEmpty()) {
                Path javawsPath = Path.of(javaws.trim());
                if (Files.exists(javawsPath)) {
                    candidates.add(javawsPath);
                }
            }
            try {
                candidates.add(properties.javaExecutablePath());
            } catch (RuntimeException e) {
                log.debug("Unable to resolve configured Java executable: {}", e.getMessage());
            }
        }
        ProcessHandle.of(pid).flatMap(handle -> handle.info().command()).ifPresent(command -> {
            candidates.add(Path.of(command));
        });

        for (Path candidate : candidates) {
            Path home = deriveJava8Home(candidate);
            if (home != null) {
                return home;
            }
        }
        return null;
    }

    private static Path deriveJava8Home(Path path) {
        if (path == null) {
            return null;
        }
        Path normalized = path.toAbsolutePath().normalize();
        if (Files.isDirectory(normalized)) {
            if (isJava8AttachJdk(normalized)) {
                return normalized;
            }
            Path parent = normalized.getParent();
            return parent != null && isJava8AttachJdk(parent) ? parent : null;
        }
        Path current = normalized.getParent();
        for (int i = 0; i < 4 && current != null; i++) {
            if (isJava8AttachJdk(current)) {
                return current;
            }
            current = current.getParent();
        }
        return null;
    }

    private static boolean isJava8AttachJdk(Path directory) {
        return Files.isRegularFile(directory.resolve("lib").resolve("tools.jar"))
                && Files.isDirectory(directory.resolve("bin"));
    }

    private static void runJava8AttachHelper(Path java8Home, Path helperJar, long pid, Path agentJar, String agentArgs)
            throws IOException, InterruptedException {
        Path javaExecutable = java8Home.resolve("bin").resolve(isWindows() ? "java.exe" : "java");
        Path toolsJar = java8Home.resolve("lib").resolve("tools.jar");
        String classpath = helperJar.toAbsolutePath() + File.pathSeparator + toolsJar.toAbsolutePath();
        List<String> command = Arrays.asList(
                javaExecutable.toString(),
                "-cp", classpath,
                HELPER_CLASS,
                Long.toString(pid),
                agentJar.toAbsolutePath().toString(),
                agentArgs);
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(true);
        Process process = processBuilder.start();
        if (!process.waitFor(15, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException("Java 8 attach helper timed out");
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream input = process.getInputStream()) {
            byte[] buffer = new byte[1024];
            int read;
            while ((read = input.read(buffer)) > 0) {
                output.write(buffer, 0, read);
            }
        }
        String helperOutput = new String(output.toByteArray(), StandardCharsets.UTF_8).trim();
        if (process.exitValue() != 0) {
            throw new IOException("Java 8 attach helper failed (exit " + process.exitValue() + "): " + helperOutput);
        }
        if (!helperOutput.isEmpty()) {
            log.debug("Java 8 attach helper output: {}", helperOutput);
        }
    }

    private static Path resolveHelperJar() {
        String configured = System.getProperty(HELPER_JAR_PROPERTY);
        if (configured != null && !configured.trim().isEmpty()) {
            Path path = Path.of(configured.trim()).toAbsolutePath().normalize();
            if (Files.isRegularFile(path)) {
                return path;
            }
        }
        Path cached = extractedHelperJar;
        if (cached != null && Files.isRegularFile(cached)) {
            return cached;
        }
        synchronized (AgentAttacher.class) {
            if (extractedHelperJar != null && Files.isRegularFile(extractedHelperJar)) {
                return extractedHelperJar;
            }
            try (InputStream input = AgentAttacher.class.getResourceAsStream(HELPER_RESOURCE)) {
                if (input == null) {
                    throw new AutomationException("Embedded Java 8 attach helper not found: " + HELPER_RESOURCE);
                }
                Path temp = Files.createTempFile("atdl4j-java8-attach-helper-", ".jar");
                Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING);
                temp.toFile().deleteOnExit();
                extractedHelperJar = temp;
                return temp;
            } catch (IOException e) {
                throw new AutomationException("Failed to extract Java 8 attach helper: " + e.getMessage(), e);
            }
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static Integer waitForPortFile(Path portFile, long deadline) {
        while (System.nanoTime() < deadline) {
            if (Files.isRegularFile(portFile)) {
                try {
                    String value = Files.readString(portFile, StandardCharsets.UTF_8).trim();
                    if (!value.isEmpty()) {
                        return Integer.valueOf(value);
                    }
                } catch (Exception e) {
                    // The agent may still be writing the file; retry.
                }
            }
            sleep(100);
        }
        return null;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AutomationException("Interrupted while injecting agent", e);
        }
    }
}
