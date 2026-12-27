package org.atdl4j.automation.gui;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Handle to the target atdl4j GUI JVM. Supports driver-started processes
 * (direct Java or a managed Java Web Start launcher) and externally started JWS processes
 * (never forcibly terminated by this handle).
 */
public final class GuiProcess {
    private final long pid;
    private final Process managedProcess;
    private final boolean external;

    private GuiProcess(long pid, Process managedProcess, boolean external) {
        this.pid = pid;
        this.managedProcess = managedProcess;
        this.external = external;
    }

    static GuiProcess direct(Process process) {
        return new GuiProcess(process.pid(), process, false);
    }

    static GuiProcess managed(long targetPid, Process launcherProcess) {
        return new GuiProcess(targetPid, launcherProcess, false);
    }

    static GuiProcess external(long targetPid) {
        return new GuiProcess(targetPid, null, true);
    }

    public long pid() {
        return pid;
    }

    public boolean isExternal() {
        return external;
    }

    public Process managedProcess() {
        return managedProcess;
    }

    public boolean isAlive() {
        if (managedProcess != null && managedProcess.pid() == pid) {
            return managedProcess.isAlive();
        }
        return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
    }

    public Integer exitValue() {
        if (managedProcess != null && !managedProcess.isAlive()) {
            return managedProcess.exitValue();
        }
        return null;
    }

    public boolean waitForExit(Duration timeout) {
        if (managedProcess != null && managedProcess.pid() == pid) {
            try {
                return managedProcess.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (!isAlive()) {
                return true;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return !isAlive();
    }

    public void close() {
        if (external) {
            return;
        }
        if (managedProcess != null && managedProcess.isAlive()) {
            destroyTree(managedProcess);
        }
        if (isAlive()) {
            ProcessHandle.of(pid).ifPresent(handle -> {
                handle.descendants().forEach(ProcessHandle::destroyForcibly);
                handle.destroyForcibly();
            });
        }
    }

    private static void destroyTree(Process process) {
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
        try {
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }
}
