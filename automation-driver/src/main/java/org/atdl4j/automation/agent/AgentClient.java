package org.atdl4j.automation.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.atdl4j.automation.demo.AutomationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AgentClient {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger log = LoggerFactory.getLogger(AgentClient.class);

    private final HttpClient httpClient;
    private final String baseUri;
    private final Duration actionTimeout;
    private final Duration queryTimeout;
    private final Duration stepDelay;

    public AgentClient(String host, int port, Duration actionTimeout, Duration stepDelay) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        this.baseUri = "http://" + host + ":" + port;
        this.actionTimeout = actionTimeout;
        this.queryTimeout = actionTimeout.compareTo(Duration.ofSeconds(5)) > 0 ? Duration.ofSeconds(5) : actionTimeout;
        this.stepDelay = stepDelay == null ? Duration.ZERO : stepDelay;
    }

    public AgentClient(String host, int port, Duration actionTimeout) {
        this(host, port, actionTimeout, Duration.ZERO);
    }

    public Duration stepDelay() {
        return stepDelay;
    }

    public HealthInfo health() {
        String body = get("/health", Map.of(), queryTimeout);
        JsonNode node = parse(body);
        return new HealthInfo(
                text(node, "status"),
                text(node, "agent"),
                node.path("pid").asLong(),
                node.path("port").asInt(),
                node.path("attachedAt").asLong());
    }

    public AgentInfo agentInfo() {
        String body = get("/agent/info", Map.of(), queryTimeout);
        JsonNode node = parse(body);
        JsonNode instrumentation = node.path("instrumentation");
        return new AgentInfo(
                node.path("pid").asLong(),
                text(node, "javaVersion"),
                text(node, "javaVendor"),
                text(node, "osName"),
                node.path("attachedAt").asLong(),
                node.path("atdl4jLoadedClassCount").asInt(-1),
                instrumentation.path("available").asBoolean(false),
                instrumentation.path("canRedefineClasses").asBoolean(false),
                instrumentation.path("canRetransformClasses").asBoolean(false));
    }

    public List<WindowInfo> windows() {
        String body = get("/windows", Map.of(), queryTimeout);
        JsonNode node = parse(body);
        List<WindowInfo> result = new ArrayList<>();
        for (JsonNode item : node.path("windows")) {
            result.add(parseWindow(item));
        }
        return result;
    }

    public Snapshot snapshot(String window) {
        Map<String, String> params = new LinkedHashMap<>();
        if (window != null) {
            params.put("window", window);
        }
        String body = get("/snapshot", params, queryTimeout);
        JsonNode node = parse(body);
        List<ComponentInfo> components = new ArrayList<>();
        for (JsonNode item : node.path("components")) {
            components.add(parseComponent(item));
        }
        return new Snapshot(parseWindow(node.path("window")), components);
    }

    public byte[] screenshot(String window) {
        Map<String, String> params = new LinkedHashMap<>();
        if (window != null) {
            params.put("window", window);
        }
        URI uri = uri("/screenshot", params);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(actionTimeout)
                .header("Accept", "image/png")
                .GET()
                .build();
        try {
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() >= 400) {
                throw new AutomationException("Agent screenshot failed: " + errorMessage(response.body()));
            }
            return response.body();
        } catch (IOException e) {
            throw new AutomationException("Failed to call agent screenshot: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AutomationException("Interrupted while calling agent screenshot", e);
        }
    }

    public void click(ComponentSelector selector) {
        postAction("/click", selector.toQueryParameters());
    }

    public void setText(ComponentSelector selector, String value) {
        Map<String, String> params = selector.toQueryParameters();
        params.put("value", value);
        postAction("/setText", params);
    }

    public void pressKey(ComponentSelector selector, String key) {
        Map<String, String> params = selector.toQueryParameters();
        params.put("key", key);
        postAction("/pressKey", params);
    }

    public void setSelected(ComponentSelector selector, boolean selected) {
        Map<String, String> params = selector.toQueryParameters();
        params.put("selected", Boolean.toString(selected));
        postAction("/select", params);
    }

    public void selectComboByValue(ComponentSelector selector, String value) {
        Map<String, String> params = selector.toQueryParameters();
        params.put("value", value);
        postAction("/selectCombo", params);
    }

    public void setSpinnerValue(ComponentSelector selector, String value) {
        Map<String, String> params = selector.toQueryParameters();
        params.put("value", value);
        postAction("/setSpinnerValue", params);
    }

    public void closeWindow(String window) {
        Map<String, String> params = new LinkedHashMap<>();
        if (window != null) {
            params.put("window", window);
        }
        postAction("/closeWindow", params);
    }

    public void exit(int code) {
        postAction("/exit", Map.of("code", Integer.toString(code)));
    }

    private String get(String path, Map<String, String> params, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder(uri(path, params))
                .timeout(timeout)
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 400) {
                throw new AutomationException("Agent " + path + " failed: " + errorMessage(response.body()));
            }
            return response.body();
        } catch (IOException e) {
            throw new AutomationException("Failed to call agent " + path + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AutomationException("Interrupted while calling agent " + path, e);
        }
    }

    private void postAction(String path, Map<String, String> params) {
        HttpRequest request = HttpRequest.newBuilder(uri(path, params))
                .timeout(actionTimeout)
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 400) {
                throw new AutomationException("Agent " + path + " failed: " + errorMessage(response.body()));
            }
            JsonNode node = parse(response.body());
            if (!node.path("success").asBoolean(false)) {
                throw new AutomationException("Agent " + path + " did not report success: " + response.body());
            }
        } catch (IOException e) {
            throw new AutomationException("Failed to call agent " + path + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AutomationException("Interrupted while calling agent " + path, e);
        }
        pauseBetweenSteps(path, params);
    }

    private void pauseBetweenSteps(String path, Map<String, String> params) {
        if ("/exit".equals(path) || "/closeWindow".equals(path)) {
            return;
        }
        long delayMillis = stepDelay.toMillis();
        log.info("[automation-step] POST {} {} (next step in {} ms)", path, params, delayMillis);
        if (delayMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AutomationException("Interrupted while waiting between automation steps", e);
        }
    }

    private URI uri(String path, Map<String, String> params) {
        if (params.isEmpty()) {
            return URI.create(baseUri + path);
        }
        StringBuilder builder = new StringBuilder(baseUri).append(path).append('?');
        boolean first = true;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!first) {
                builder.append('&');
            }
            first = false;
            builder.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8));
        }
        return URI.create(builder.toString());
    }

    private static JsonNode parse(String body) {
        try {
            return MAPPER.readTree(body);
        } catch (IOException e) {
            throw new AutomationException("Invalid JSON from agent: " + body, e);
        }
    }

    private static String errorMessage(String body) {
        if (body != null && !body.isBlank()) {
            try {
                JsonNode node = MAPPER.readTree(body);
                if (node.hasNonNull("error")) {
                    return node.get("error").asText();
                }
            } catch (IOException ignored) {
                // fall back to raw body
            }
            return body;
        }
        return "empty response";
    }

    private static String errorMessage(byte[] body) {
        return errorMessage(body == null ? null : new String(body, StandardCharsets.UTF_8));
    }

    private static WindowInfo parseWindow(JsonNode node) {
        return new WindowInfo(
                text(node, "id"),
                text(node, "title"),
                text(node, "role"),
                text(node, "className"),
                node.path("visible").asBoolean(false),
                node.path("showing").asBoolean(false),
                node.path("x").asInt(),
                node.path("y").asInt(),
                node.path("width").asInt(),
                node.path("height").asInt(),
                text(node, "layout"),
                text(node, "awtType"));
    }

    private static ComponentInfo parseComponent(JsonNode node) {
        List<String> items = new ArrayList<>();
        JsonNode itemsNode = node.path("items");
        if (itemsNode.isArray()) {
            for (JsonNode item : itemsNode) {
                items.add(item.isNull() ? null : item.asText());
            }
        }
        return new ComponentInfo(
                text(node, "id"),
                text(node, "role"),
                text(node, "className"),
                text(node, "text"),
                text(node, "name"),
                text(node, "borderTitle"),
                text(node, "toolTip"),
                node.path("enabled").asBoolean(false),
                node.path("visible").asBoolean(false),
                node.path("showing").asBoolean(false),
                node.path("selected").asBoolean(false),
                node.path("editable").asBoolean(false),
                items,
                text(node, "layout"),
                text(node, "awtType"),
                node.path("x").asInt(),
                node.path("y").asInt(),
                node.path("width").asInt(),
                node.path("height").asInt(),
                text(node, "background"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }
}
