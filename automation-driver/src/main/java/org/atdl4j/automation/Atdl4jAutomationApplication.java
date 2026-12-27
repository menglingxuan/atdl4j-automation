package org.atdl4j.automation;

import org.atdl4j.automation.config.AutomationProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
@EnableConfigurationProperties(AutomationProperties.class)
public class Atdl4jAutomationApplication {
    public static void main(String[] args) {
        int exitCode = 0;
        try {
            ConfigurableApplicationContext context = new SpringApplicationBuilder(Atdl4jAutomationApplication.class)
                    .web(WebApplicationType.NONE)
                    .run(args);
            exitCode = SpringApplication.exit(context, () -> 0);
        } catch (Throwable t) {
            System.err.println("[atdl4j-automation] Application failed: " + t.getMessage());
            t.printStackTrace(System.err);
            exitCode = 1;
        }
        System.exit(exitCode);
    }
}
