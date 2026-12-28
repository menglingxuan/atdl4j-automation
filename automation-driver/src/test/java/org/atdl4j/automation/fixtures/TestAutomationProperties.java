package org.atdl4j.automation.fixtures;

import java.util.ArrayList;
import java.util.List;
import org.atdl4j.automation.config.AutomationProperties;

/**
 * Builds AutomationProperties from Gradle-provided system properties for GUI tests.
 */
final class TestAutomationProperties {
    private TestAutomationProperties() {
    }

    static AutomationProperties fromSystemProperties() {
        AutomationProperties properties = new AutomationProperties();
        properties.setLaunchMode(optional("atdl4j.automation.launch-mode", "DIRECT_JAVA"));
        setIfPresent("atdl4j.automation.atdl4j-home", properties::setAtdl4jHome);
        setIfPresent("atdl4j.automation.gui-classpath", properties::setGuiClasspath);
        setIfPresent("atdl4j.automation.jnlp-url", properties::setJnlpUrl);
        setIfPresent("atdl4j.automation.javaws-executable", properties::setJavawsExecutable);
        properties.setJavawsArguments(listProperty("atdl4j.automation.javaws-arguments"));
        String targetPid = optional("atdl4j.automation.target-pid", null);
        if (targetPid != null) {
            properties.setTargetPid(Long.valueOf(targetPid));
        }
        properties.setTargetProcessMatch(listProperty("atdl4j.automation.target-process-match"));
        setIfPresent("atdl4j.automation.java8-home", properties::setJava8Home);
        setIfPresent("atdl4j.automation.java8-tools-jar", properties::setJava8ToolsJar);
        properties.setAgentPort(Integer.parseInt(optional("atdl4j.automation.agent-port", "0")));
        String exitOnClose = optional("atdl4j.automation.exit-on-close", null);
        if (exitOnClose != null) {
            properties.setExitOnClose(Boolean.valueOf(exitOnClose));
        }
        properties.setAgentJar(required("atdl4j.automation.agent-jar"));
        properties.setOutputDir(System.getProperty("atdl4j.automation.output-dir", "build/test-output"));
        properties.setStartupTimeoutSeconds(30);
        properties.setActionTimeoutSeconds(20);
        properties.setStepDelayMillis(Long.parseLong(System.getProperty("atdl4j.automation.step-delay-millis", "0")));
        return properties;
    }

    static String strategyLocation() {
        return required("atdl4j.automation.strategy-file");
    }

    private static List<String> listProperty(String name) {
        List<String> values = new ArrayList<>();
        String raw = System.getProperty(name);
        if (raw == null || raw.isBlank()) {
            return values;
        }
        for (String part : raw.split(",")) {
            if (!part.trim().isEmpty()) {
                values.add(part.trim());
            }
        }
        return values;
    }

    private static String required(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing test system property: " + name);
        }
        return value;
    }

    private static String optional(String name, String defaultValue) {
        String value = System.getProperty(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static void setIfPresent(String name, java.util.function.Consumer<String> setter) {
        String value = optional(name, null);
        if (value != null) {
            setter.accept(value);
        }
    }
}
