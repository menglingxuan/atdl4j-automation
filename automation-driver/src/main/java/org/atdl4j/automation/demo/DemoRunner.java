package org.atdl4j.automation.demo;

import org.atdl4j.automation.config.AutomationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class DemoRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoRunner.class);

    private final AutomationProperties properties;
    private final GuiAutomationDemo demo;

    public DemoRunner(AutomationProperties properties, GuiAutomationDemo demo) {
        this.properties = properties;
        this.demo = demo;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isDemoEnabled()) {
            log.info("atdl4j GUI automation demo is disabled (atdl4j.automation.demo-enabled=false)");
            return;
        }
        DemoResult result = demo.run();
        log.info("=== atdl4j GUI automation demo PASSED ===");
        log.info("GUI PID: {}", result.guiPid());
        log.info("Strategy file: {}", result.strategyFile());
        log.info("Strategy: {}", result.strategyName());
        log.info("FIX message: {}", printable(result.fixMessage()));
        result.screenshots().forEach(path -> log.info("Screenshot: {}", path));
        log.info("Duration: {} ms", result.durationMillis());
    }

    private static String printable(String fixMessage) {
        return fixMessage == null ? "" : fixMessage.replace('\u0001', '|').replaceAll("[\\p{Cntrl}]", "?");
    }
}
