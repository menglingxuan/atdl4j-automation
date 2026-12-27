package org.atdl4j.automation.demo;

import java.nio.file.Path;
import java.util.List;

public record DemoResult(
        long guiPid,
        String strategyFile,
        String strategyName,
        String fixMessage,
        List<Path> screenshots,
        long durationMillis) {
}
