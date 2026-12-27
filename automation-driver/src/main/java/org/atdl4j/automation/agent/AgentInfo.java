package org.atdl4j.automation.agent;

public record AgentInfo(
        long pid,
        String javaVersion,
        String javaVendor,
        String osName,
        long attachedAt,
        int atdl4jLoadedClassCount,
        boolean instrumentationAvailable,
        boolean canRedefineClasses,
        boolean canRetransformClasses) {
}
