package org.atdl4j.automation.attach;

import com.sun.tools.attach.VirtualMachine;

/**
 * Standalone Java 8 helper for attaching the automation agent to Java 8 JVMs.
 * JDK 9+ Attach API clients fail with "Failed to load agent library" against
 * some Java 8 targets, so this class is compiled separately with Java 8 bytecode.
 */
public final class Java8AttachHelper {
    private Java8AttachHelper() {
    }

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: Java8AttachHelper <pid> <agentJar> [agentArgs]");
            System.exit(2);
        }
        try {
            VirtualMachine vm = VirtualMachine.attach(args[0]);
            try {
                vm.loadAgent(args[1], args.length > 2 ? args[2] : null);
            } finally {
                vm.detach();
            }
            System.out.println("AGENT_LOADED");
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.exit(1);
        }
    }
}
