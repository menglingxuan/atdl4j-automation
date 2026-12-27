package org.atdl4j.automation.agent;

public record HealthInfo(String status, String agent, long pid, int port, long attachedAt) {
}
