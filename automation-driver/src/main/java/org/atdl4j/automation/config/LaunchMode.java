package org.atdl4j.automation.config;

import java.util.Locale;

public enum LaunchMode {
    DIRECT_JAVA,
    WEB_START,
    EXTERNAL_ATTACH;

    public static LaunchMode parse(String value) {
        if (value == null || value.trim().isEmpty()) {
            return DIRECT_JAVA;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        try {
            return LaunchMode.valueOf(normalized);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unsupported launch mode: " + value
                    + " (expected DIRECT_JAVA, WEB_START or EXTERNAL_ATTACH)", e);
        }
    }
}
