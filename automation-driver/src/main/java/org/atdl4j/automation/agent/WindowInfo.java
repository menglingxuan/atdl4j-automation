package org.atdl4j.automation.agent;

public record WindowInfo(
        String id,
        String title,
        String role,
        String className,
        boolean visible,
        boolean showing,
        int x,
        int y,
        int width,
        int height,
        String layout,
        String awtType) {
}
