package org.atdl4j.automation.agent;

import java.nio.file.Path;
import java.nio.file.Paths;

final class AgentOptions {
    static final int DEFAULT_PORT = 18650;
    static final String DEFAULT_HOST = "127.0.0.1";

    private final int port;
    private final String host;
    private final Path portFile;

    AgentOptions(int port, String host, Path portFile) {
        this.port = port;
        this.host = host;
        this.portFile = portFile;
    }

    int port() {
        return port;
    }

    String host() {
        return host;
    }

    Path portFile() {
        return portFile;
    }

    static AgentOptions parse(String agentArgs) {
        int port = DEFAULT_PORT;
        String host = DEFAULT_HOST;
        Path portFile = null;
        if (agentArgs != null && !agentArgs.trim().isEmpty()) {
            for (String token : agentArgs.split(";")) {
                int separator = token.indexOf('=');
                if (separator <= 0) {
                    continue;
                }
                String key = token.substring(0, separator).trim();
                String value = token.substring(separator + 1).trim();
                if ("port".equals(key)) {
                    port = Integer.parseInt(value);
                } else if ("host".equals(key)) {
                    host = value;
                } else if ("portFile".equals(key)) {
                    portFile = Paths.get(value);
                } else {
                    System.err.println("[atdl4j-automation-agent] Ignoring unknown agent option: " + key);
                }
            }
        }
        return new AgentOptions(port, host, portFile);
    }
}
