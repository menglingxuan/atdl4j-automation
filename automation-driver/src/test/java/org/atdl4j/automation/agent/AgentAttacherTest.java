package org.atdl4j.automation.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.atdl4j.automation.config.AutomationProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AgentAttacherTest {
    @TempDir
    Path tempDir;

    @Test
    void resolvesConfiguredJava8JdkHome() throws IOException {
        Path java8Home = createFakeJdk8(tempDir.resolve("jdk1.8.0_202"));
        AutomationProperties properties = new AutomationProperties();
        properties.setJava8Home(java8Home.toString());

        AgentAttacher.Java8AttachContext context = AgentAttacher.resolveJava8AttachContext(properties,
                ProcessHandle.current().pid());

        assertNotNull(context);
        assertEquals(javaExecutable(java8Home), context.javaExecutable());
        assertEquals(java8Home.resolve("lib").resolve("tools.jar"), context.toolsJar());
    }

    @Test
    void resolvesJava8RuntimeFromJavawsExecutablePath() throws IOException {
        Path java8Home = createFakeJdk8(tempDir.resolve("jdk8"));
        Path jreHome = java8Home.resolve("jre");
        Files.createDirectories(jreHome.resolve("lib"));
        Files.writeString(jreHome.resolve("lib").resolve("rt.jar"), "stub");
        createJavaExecutable(jreHome, javaName());
        Path javaws = createJavaExecutable(jreHome, "javaws.exe");
        AutomationProperties properties = new AutomationProperties();
        properties.setJavawsExecutable(javaws.toString());

        AgentAttacher.Java8AttachContext context = AgentAttacher.resolveJava8AttachContext(properties,
                ProcessHandle.current().pid());

        assertNotNull(context);
        assertEquals(javaExecutable(jreHome), context.javaExecutable());
        assertEquals(java8Home.resolve("lib").resolve("tools.jar"), context.toolsJar());
    }

    @Test
    void resolvesJre8HomeWithSeparateToolsJar() throws IOException {
        Path jreHome = createFakeJre8(tempDir.resolve("jre1.8.0_202"));
        Path toolsJar = tempDir.resolve("jdk8-tools.jar");
        Files.writeString(toolsJar, "stub");
        AutomationProperties properties = new AutomationProperties();
        properties.setJava8Home(jreHome.toString());
        properties.setJava8ToolsJar(toolsJar.toString());

        AgentAttacher.Java8AttachContext context = AgentAttacher.resolveJava8AttachContext(properties,
                ProcessHandle.current().pid());

        assertNotNull(context);
        assertEquals(javaExecutable(jreHome), context.javaExecutable());
        assertEquals(toolsJar.toAbsolutePath().normalize(), context.toolsJar());
    }

    @Test
    void resolvesToolsJarFromConfiguredJdkDirectory() throws IOException {
        Path jreHome = createFakeJre8(tempDir.resolve("jre8"));
        Path jdkHome = createFakeJdk8(tempDir.resolve("jdk8"));
        AutomationProperties properties = new AutomationProperties();
        properties.setJava8Home(jreHome.toString());
        properties.setJava8ToolsJar(jdkHome.toString());

        AgentAttacher.Java8AttachContext context = AgentAttacher.resolveJava8AttachContext(properties,
                ProcessHandle.current().pid());

        assertNotNull(context);
        assertEquals(javaExecutable(jreHome), context.javaExecutable());
        assertEquals(jdkHome.resolve("lib").resolve("tools.jar"), context.toolsJar());
    }

    @Test
    void returnsNullForJreWithoutToolsJar() throws IOException {
        Path jreHome = createFakeJre8(tempDir.resolve("jre-no-tools"));
        AutomationProperties properties = new AutomationProperties();
        properties.setJava8Home(jreHome.toString());

        assertNull(AgentAttacher.resolveJava8AttachContext(properties, ProcessHandle.current().pid()));
    }

    @Test
    void embedsJava8AttachHelperJar() {
        assertNotNull(AgentAttacher.class.getResource("/java8-attach-helper.jar"));
    }

    private static Path createFakeJdk8(Path javaHome) throws IOException {
        Files.createDirectories(javaHome.resolve("lib"));
        Files.writeString(javaHome.resolve("lib").resolve("tools.jar"), "stub");
        createJavaExecutable(javaHome, javaName());
        return javaHome.toAbsolutePath().normalize();
    }

    private static Path createFakeJre8(Path javaHome) throws IOException {
        Files.createDirectories(javaHome.resolve("lib"));
        Files.writeString(javaHome.resolve("lib").resolve("rt.jar"), "stub");
        createJavaExecutable(javaHome, javaName());
        return javaHome.toAbsolutePath().normalize();
    }

    private static Path createJavaExecutable(Path home, String name) throws IOException {
        Path bin = home.resolve("bin");
        Files.createDirectories(bin);
        Path executable = bin.resolve(name);
        Files.writeString(executable, "stub");
        return executable.toAbsolutePath().normalize();
    }

    private static Path javaExecutable(Path home) {
        return home.resolve("bin").resolve(javaName()).toAbsolutePath().normalize();
    }

    private static String javaName() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java";
    }
}
