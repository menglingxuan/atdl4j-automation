package org.atdl4j.automation.agent;

import java.util.List;

public record Snapshot(WindowInfo window, List<ComponentInfo> components) {
}
