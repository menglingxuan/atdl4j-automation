package org.atdl4j.automation.config;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "atdl4j.automation")
public class AutomationProperties {
    private boolean demoEnabled = true;
    private String launchMode = LaunchMode.DIRECT_JAVA.name();
    private String jnlpUrl;
    private String javawsExecutable = "javaws";
    private List<String> javawsArguments = new ArrayList<>();
    private Long targetPid;
    private List<String> targetProcessMatch = new ArrayList<>();
    private int agentPort;
    private Boolean exitOnClose;
    private String java8Home;
    private String java8ToolsJar;
    private String atdl4jHome;
    private String guiClasspath;
    private String guiRuntimeDir = "build/gui-runtime";
    private String agentJar;
    private String strategyFile;
    private String outputDir = "build/demo-output";
    private String javaExecutable;
    private int startupTimeoutSeconds = 30;
    private int actionTimeoutSeconds = 20;
    private long stepDelayMillis = 500;

    public boolean isDemoEnabled() {
        return demoEnabled;
    }

    public void setDemoEnabled(boolean demoEnabled) {
        this.demoEnabled = demoEnabled;
    }

    public String getLaunchMode() {
        return launchMode;
    }

    public void setLaunchMode(String launchMode) {
        this.launchMode = launchMode;
    }

    public LaunchMode resolvedLaunchMode() {
        return LaunchMode.parse(launchMode);
    }

    public String getJnlpUrl() {
        return jnlpUrl;
    }

    public void setJnlpUrl(String jnlpUrl) {
        this.jnlpUrl = jnlpUrl;
    }

    public String getJavawsExecutable() {
        return javawsExecutable;
    }

    public void setJavawsExecutable(String javawsExecutable) {
        this.javawsExecutable = javawsExecutable;
    }

    public List<String> getJavawsArguments() {
        return javawsArguments;
    }

    public void setJavawsArguments(List<String> javawsArguments) {
        this.javawsArguments = javawsArguments == null ? new ArrayList<>() : javawsArguments;
    }

    public Long getTargetPid() {
        return targetPid;
    }

    public void setTargetPid(Long targetPid) {
        this.targetPid = targetPid;
    }

    public List<String> getTargetProcessMatch() {
        return targetProcessMatch;
    }

    public void setTargetProcessMatch(List<String> targetProcessMatch) {
        this.targetProcessMatch = targetProcessMatch == null ? new ArrayList<>() : targetProcessMatch;
    }

    public int getAgentPort() {
        return agentPort;
    }

    public void setAgentPort(int agentPort) {
        this.agentPort = agentPort;
    }

    public Boolean getExitOnClose() {
        return exitOnClose;
    }

    public void setExitOnClose(Boolean exitOnClose) {
        this.exitOnClose = exitOnClose;
    }

    public boolean isExitOnCloseEffective() {
        if (exitOnClose != null) {
            return exitOnClose.booleanValue();
        }
        return resolvedLaunchMode() != LaunchMode.EXTERNAL_ATTACH;
    }

    public String getJava8Home() {
        return java8Home;
    }

    public void setJava8Home(String java8Home) {
        this.java8Home = java8Home;
    }

    public String getJava8ToolsJar() {
        return java8ToolsJar;
    }

    public void setJava8ToolsJar(String java8ToolsJar) {
        this.java8ToolsJar = java8ToolsJar;
    }

    public String getAtdl4jHome() {
        return atdl4jHome;
    }

    public void setAtdl4jHome(String atdl4jHome) {
        this.atdl4jHome = atdl4jHome;
    }

    public String getGuiClasspath() {
        return guiClasspath;
    }

    public void setGuiClasspath(String guiClasspath) {
        this.guiClasspath = guiClasspath;
    }

    public String getGuiRuntimeDir() {
        return guiRuntimeDir;
    }

    public void setGuiRuntimeDir(String guiRuntimeDir) {
        this.guiRuntimeDir = guiRuntimeDir;
    }

    public String getAgentJar() {
        return agentJar;
    }

    public void setAgentJar(String agentJar) {
        this.agentJar = agentJar;
    }

    public String getStrategyFile() {
        return strategyFile;
    }

    public void setStrategyFile(String strategyFile) {
        this.strategyFile = strategyFile;
    }

    public String getOutputDir() {
        return outputDir;
    }

    public void setOutputDir(String outputDir) {
        this.outputDir = outputDir;
    }

    public String getJavaExecutable() {
        return javaExecutable;
    }

    public void setJavaExecutable(String javaExecutable) {
        this.javaExecutable = javaExecutable;
    }

    public int getStartupTimeoutSeconds() {
        return startupTimeoutSeconds;
    }

    public void setStartupTimeoutSeconds(int startupTimeoutSeconds) {
        this.startupTimeoutSeconds = startupTimeoutSeconds;
    }

    public int getActionTimeoutSeconds() {
        return actionTimeoutSeconds;
    }

    public void setActionTimeoutSeconds(int actionTimeoutSeconds) {
        this.actionTimeoutSeconds = actionTimeoutSeconds;
    }

    public long getStepDelayMillis() {
        return stepDelayMillis;
    }

    public void setStepDelayMillis(long stepDelayMillis) {
        this.stepDelayMillis = stepDelayMillis;
    }

    public Path javaExecutablePath() {
        if (javaExecutable != null && !javaExecutable.isBlank()) {
            return Path.of(javaExecutable);
        }
        String executable = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", executable);
    }
}
