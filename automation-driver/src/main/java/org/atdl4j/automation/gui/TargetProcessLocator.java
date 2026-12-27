package org.atdl4j.automation.gui;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.atdl4j.automation.config.AutomationProperties;
import org.atdl4j.automation.demo.AutomationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Locates the atdl4j GUI JVM PID for WEB_START and EXTERNAL_ATTACH launch modes.
 */
public final class TargetProcessLocator {
    private static final Logger log = LoggerFactory.getLogger(TargetProcessLocator.class);
    private static final long POLL_INTERVAL_MILLIS = 200L;

    private TargetProcessLocator() {
    }

    public static Set<Long> currentPids() {
        return ProcessHandle.allProcesses().map(ProcessHandle::pid).collect(Collectors.toSet());
    }

    public static long resolveExternalPid(AutomationProperties properties) {
        if (properties.getTargetPid() != null) {
            long pid = properties.getTargetPid().longValue();
            if (!isAlive(pid)) {
                throw new AutomationException("Configured atdl4j.automation.target-pid is not alive: " + pid);
            }
            return pid;
        }
        List<String> patterns = effectivePatterns(properties, false);
        List<ProcessHandle> matches = findMatches(patterns, Collections.<Long>emptySet());
        if (matches.isEmpty()) {
            throw new AutomationException("No running target GUI JVM matched " + patterns
                    + ". Start the JWS application or configure atdl4j.automation.target-pid / atdl4j.automation.target-process-match.");
        }
        if (matches.size() > 1) {
            throw new AutomationException("Multiple target GUI JVMs matched " + patterns + ": " + describe(matches)
                    + ". Configure atdl4j.automation.target-pid to select one.");
        }
        return matches.get(0).pid();
    }

    public static long findWebStartTargetPid(AutomationProperties properties, Process launcherProcess,
            Set<Long> preExistingPids, Duration timeout) {
        if (properties.getTargetPid() != null) {
            long pid = properties.getTargetPid().longValue();
            waitAlive(pid, timeout, "configured atdl4j.automation.target-pid " + pid);
            return pid;
        }
        List<String> patterns = effectivePatterns(properties, true);
        log.info("Waiting for Java Web Start target JVM matching patterns {} (excluding pre-existing pids {})",
                patterns, preExistingPids);
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            List<ProcessHandle> matches = findMatches(patterns, preExistingPids);
            boolean hasNonLauncher = false;
            for (ProcessHandle match : matches) {
                if (match.pid() != launcherProcess.pid()) {
                    hasNonLauncher = true;
                    break;
                }
            }
            if (hasNonLauncher) {
                return chooseBestMatch(matches, launcherProcess.pid()).pid();
            }
            sleep(POLL_INTERVAL_MILLIS);
        }
        Integer exitCode = safeExitValue(launcherProcess);
        throw new AutomationException("Timed out after " + timeout.toMillis()
                + " ms waiting for Java Web Start target JVM matching " + patterns
                + (exitCode == null ? "" : " (launcher exited with code " + exitCode + ")")
                + ". Check JNLP/JWS logs and configure atdl4j.automation.target-process-match or atdl4j.automation.target-pid.");
    }

    static ProcessHandle chooseBestMatch(List<ProcessHandle> matches, long launcherPid) {
        ProcessHandle firstNonLauncher = null;
        for (ProcessHandle processHandle : matches) {
            if (processHandle.pid() != launcherPid) {
                if (firstNonLauncher == null) {
                    firstNonLauncher = processHandle;
                }
                String commandLine = commandLine(processHandle);
                if (commandLine != null && commandLine.contains("SwingAtdl4jTesterApp")) {
                    return processHandle;
                }
            }
        }
        if (firstNonLauncher != null) {
            return firstNonLauncher;
        }
        return matches.get(0);
    }

    static List<String> effectivePatterns(AutomationProperties properties, boolean includeJnlpUrl) {
        List<String> patterns = new ArrayList<>();
        if (properties.getTargetProcessMatch() != null) {
            for (String pattern : properties.getTargetProcessMatch()) {
                if (pattern != null && !pattern.trim().isEmpty()) {
                    patterns.add(pattern.trim());
                }
            }
        }
        if (patterns.isEmpty()) {
            patterns.add("SwingAtdl4jTesterApp");
            patterns.add("org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp");
        }
        if (includeJnlpUrl && properties.getJnlpUrl() != null && !properties.getJnlpUrl().trim().isEmpty()) {
            String jnlpUrl = properties.getJnlpUrl().trim();
            patterns.add(jnlpUrl);
            String base64 = Base64.getEncoder().encodeToString(jnlpUrl.getBytes(StandardCharsets.UTF_8));
            patterns.add(base64);
            patterns.add(base64.replace("=", ""));
            patterns.add("jp2launcher");
        }
        return new ArrayList<>(new LinkedHashSet<>(patterns));
    }

    public static boolean matchesCommandLine(String commandLine, List<String> patterns) {
        if (commandLine == null || patterns == null) {
            return false;
        }
        String lowerCommandLine = commandLine.toLowerCase(Locale.ROOT);
        for (String pattern : patterns) {
            if (pattern != null && !pattern.trim().isEmpty()
                    && lowerCommandLine.contains(pattern.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static List<ProcessHandle> findMatches(List<String> patterns, Set<Long> excludedPids) {
        List<ProcessHandle> matches = new ArrayList<>();
        ProcessHandle.allProcesses().forEach(processHandle -> {
            if (excludedPids.contains(processHandle.pid())) {
                return;
            }
            if (matchesCommandLine(commandLine(processHandle), patterns)) {
                matches.add(processHandle);
            }
        });
        return matches;
    }

    private static String commandLine(ProcessHandle processHandle) {
        ProcessHandle.Info info = processHandle.info();
        Optional<String> commandLine = info.commandLine();
        if (commandLine.isPresent()) {
            return commandLine.get();
        }
        Optional<String> command = info.command();
        Optional<String[]> arguments = info.arguments();
        if (!command.isPresent() && !arguments.isPresent()) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        if (command.isPresent()) {
            builder.append(command.get());
        }
        if (arguments.isPresent()) {
            for (String argument : arguments.get()) {
                if (builder.length() > 0) {
                    builder.append(' ');
                }
                builder.append(argument);
            }
        }
        return builder.toString();
    }

    private static String describe(List<ProcessHandle> matches) {
        StringBuilder builder = new StringBuilder();
        for (ProcessHandle processHandle : matches) {
            if (builder.length() > 0) {
                builder.append("; ");
            }
            builder.append("pid=").append(processHandle.pid()).append(" cmd=").append(commandLine(processHandle));
        }
        return builder.toString();
    }

    private static boolean isAlive(long pid) {
        return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
    }

    private static Integer safeExitValue(Process process) {
        try {
            return process.isAlive() ? null : Integer.valueOf(process.exitValue());
        } catch (IllegalThreadStateException e) {
            return null;
        }
    }

    private static void waitAlive(long pid, Duration timeout, String description) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (isAlive(pid)) {
                return;
            }
            sleep(POLL_INTERVAL_MILLIS);
        }
        throw new AutomationException("Timed out waiting for " + description + " to be alive");
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AutomationException("Interrupted while waiting for target GUI JVM", e);
        }
    }
}
