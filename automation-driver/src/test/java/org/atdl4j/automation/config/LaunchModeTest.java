package org.atdl4j.automation.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class LaunchModeTest {
    @Test
    void parsesAliasesAndDefaultsToDirectJava() {
        assertEquals(LaunchMode.DIRECT_JAVA, LaunchMode.parse(null));
        assertEquals(LaunchMode.DIRECT_JAVA, LaunchMode.parse(" "));
        assertEquals(LaunchMode.WEB_START, LaunchMode.parse("web-start"));
        assertEquals(LaunchMode.EXTERNAL_ATTACH, LaunchMode.parse("EXTERNAL_ATTACH"));
        assertThrows(IllegalArgumentException.class, () -> LaunchMode.parse("remote"));
    }

    @Test
    void exitOnCloseDefaultsByLaunchMode() {
        AutomationProperties properties = new AutomationProperties();
        properties.setLaunchMode("EXTERNAL_ATTACH");
        assertEquals(false, properties.isExitOnCloseEffective());
        properties.setLaunchMode("WEB_START");
        assertEquals(true, properties.isExitOnCloseEffective());
        properties.setExitOnClose(Boolean.FALSE);
        assertEquals(false, properties.isExitOnCloseEffective());
    }
}
