package org.atdl4j.automation.agent;

import java.util.List;

public record ComponentInfo(
        String id,
        String role,
        String className,
        String text,
        String name,
        String borderTitle,
        String toolTip,
        boolean enabled,
        boolean visible,
        boolean showing,
        boolean selected,
        boolean editable,
        List<String> items,
        String layout,
        String awtType,
        int x,
        int y,
        int width,
        int height,
        String background) {
    public ComponentInfo {
        items = items == null ? List.of() : items;
    }
}
