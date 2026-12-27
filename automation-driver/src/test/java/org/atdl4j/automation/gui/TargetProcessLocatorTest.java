package org.atdl4j.automation.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.atdl4j.automation.config.AutomationProperties;
import org.junit.jupiter.api.Test;

class TargetProcessLocatorTest {
    @Test
    void matchesCommandLineCaseInsensitivelyAndIgnoresBlankPatterns() {
        assertTrue(TargetProcessLocator.matchesCommandLine(
                "javaw -cp app.jar org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp",
                Arrays.asList("  ", "swingatdl4jtesterapp")));
        assertTrue(TargetProcessLocator.matchesCommandLine(
                "javaws http://localhost:8080/atdl4j/atdl4j.jnlp",
                Arrays.asList("http://localhost:8080/ATDL4J/ATDL4J.JNLP")));
        assertFalse(TargetProcessLocator.matchesCommandLine(null, Collections.singletonList("atdl4j")));
        assertFalse(TargetProcessLocator.matchesCommandLine("java -jar other.jar", Collections.emptyList()));
    }

    @Test
    void effectivePatternsUseConfiguredPatternsOrDefaultsPlusJnlp() {
        AutomationProperties properties = new AutomationProperties();
        assertEquals(Arrays.asList("SwingAtdl4jTesterApp", "org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp"),
                TargetProcessLocator.effectivePatterns(properties, false));

        properties.setJnlpUrl("http://localhost/atdl4j.jnlp");
        assertEquals(Arrays.asList("SwingAtdl4jTesterApp", "org.atdl4j.ui.swing.app.impl.SwingAtdl4jTesterApp",
                        "http://localhost/atdl4j.jnlp",
                        "aHR0cDovL2xvY2FsaG9zdC9hdGRsNGouam5scA==",
                        "aHR0cDovL2xvY2FsaG9zdC9hdGRsNGouam5scA",
                        "jp2launcher"),
                TargetProcessLocator.effectivePatterns(properties, true));

        properties.setTargetProcessMatch(Arrays.asList(" custom-app ", "SwingAtdl4jTesterApp", "custom-app"));
        assertEquals(Arrays.asList("custom-app", "SwingAtdl4jTesterApp"),
                TargetProcessLocator.effectivePatterns(properties, false));
    }

    @Test
    void resolveExternalPidAcceptsLiveConfiguredPid() {
        AutomationProperties properties = new AutomationProperties();
        long currentPid = ProcessHandle.current().pid();
        properties.setTargetPid(currentPid);
        assertEquals(currentPid, TargetProcessLocator.resolveExternalPid(properties));
    }
}
