package org.atdl4j.automation.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.atdl4j.automation.config.AutomationProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AgentAttacherTest {
    @TempDir
    Path tempDir;

    @Test
    void resolvesConfiguredJava8Home() throws IOException {
        Path java8Home = createFakeJdk8(tempDir.resolve("jdk1.8.0_202"));
        AutomationProperties properties = new AutomationProperties();
        properties.setJava8Home(java8Home.toString());

        assertEquals(java8Home.toAbsolutePath().normalize(),
                AgentAttacher.resolveJava8AttachHome(properties, ProcessHandle.current().pid()));
    }

    @Test
    void resolvesJava8HomeFromJavawsExecutablePath() throws IOException {
        Path java8Home = createFakeJdk8(tempDir.resolve("jdk8"));
        Path javaws = java8Home.resolve("jre").resolve("bin").resolve("javaws.exe");
        Files.createDirectories(javaws.getParent());
        Files.writeString(javaws, "stub");
        AutomationProperties properties = new AutomationProperties();
        properties.setJavawsExecutable(javaws.toString());

        assertEquals(java8Home.toAbsolutePath().normalize(),
                AgentAttacher.resolveJava8AttachHome(properties, ProcessHandle.current().pid()));
    }

    @Test
    void embedsJava8AttachHelperJar() {
        assertNotNull(AgentAttacher.class.getResource("/java8-attach-helper.jar"));
    }

    private static Path createFakeJdk8(Path javaHome) throws IOException {
        Files.createDirectories(javaHome.resolve("bin"));
        Files.createDirectories(javaHome.resolve("lib"));
        Files.writeString(javaHome.resolve("lib").resolve("tools.jar"), "stub");
        return javaHome.toAbsolutePath().normalize();
    }
}
