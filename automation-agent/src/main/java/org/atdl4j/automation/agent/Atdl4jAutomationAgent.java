package org.atdl4j.automation.agent;

import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Java agent injected into the atdl4j GUI JVM. Supports both dynamic attach
 * ({@code agentmain}) and startup injection ({@code premain}).
 * Compiled with Java 8 bytecode compatibility for Oracle Java Web Start targets.
 */
public final class Atdl4jAutomationAgent {
    private static final Object LOCK = new Object();
    private static AutomationHttpServer server;
    private static Instrumentation instrumentation;
    private static long attachedAt;

    private Atdl4jAutomationAgent() {
    }

    public static void premain(String agentArgs, Instrumentation inst) {
        start(agentArgs, inst);
    }

    public static void agentmain(String agentArgs, Instrumentation inst) {
        start(agentArgs, inst);
    }

    private static void start(String agentArgs, Instrumentation inst) {
        synchronized (LOCK) {
            if (server != null) {
                return;
            }
            instrumentation = inst;
            attachedAt = System.currentTimeMillis();

            AgentOptions options = AgentOptions.parse(agentArgs);
            try {
                AutomationHttpServer newServer = new AutomationHttpServer(options, inst, attachedAt);
                newServer.start();
                server = newServer;
                if (options.portFile() != null) {
                    writePortFile(options.portFile(), newServer.port());
                }
                System.out.printf("[atdl4j-automation-agent] injected into pid %d, control API listening on http://%s:%d%n",
                        currentPid(), options.host(), newServer.port());
            } catch (IOException e) {
                System.err.println("[atdl4j-automation-agent] Failed to start control server: " + e);
                e.printStackTrace();
            }
        }
    }

    static long currentPid() {
        String name = ManagementFactory.getRuntimeMXBean().getName();
        int at = name.indexOf('@');
        if (at > 0) {
            try {
                return Long.parseLong(name.substring(0, at));
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return 0L;
    }

    private static void writePortFile(Path portFile, int port) throws IOException {
        Path parent = portFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(portFile, Integer.toString(port).getBytes(StandardCharsets.UTF_8));
    }

    static Instrumentation instrumentation() {
        return instrumentation;
    }

    static long attachedAt() {
        return attachedAt;
    }

    static synchronized void requestExit(final int status) {
        final AutomationHttpServer current = server;
        Thread exitThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                if (current != null) {
                    current.stop();
                }
                System.exit(status);
            }
        }, "atdl4j-agent-exit");
        exitThread.setDaemon(false);
        exitThread.start();
    }
}
