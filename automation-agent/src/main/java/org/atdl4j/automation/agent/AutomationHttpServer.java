package org.atdl4j.automation.agent;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.lang.instrument.Instrumentation;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class AutomationHttpServer {
    private final Instrumentation instrumentation;
    private final long attachedAt;
    private final GuiAutomationService service = new GuiAutomationService();
    private final HttpServer httpServer;
    private final ExecutorService executor;

    AutomationHttpServer(AgentOptions options, Instrumentation instrumentation, long attachedAt) throws IOException {
        this.instrumentation = instrumentation;
        this.attachedAt = attachedAt;
        this.httpServer = HttpServer.create(new InetSocketAddress(options.host(), options.port()), 0);
        this.executor = Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "atdl4j-agent-http");
            thread.setDaemon(true);
            return thread;
        });
        this.httpServer.setExecutor(executor);
        this.httpServer.createContext("/", this::handle);
    }

    int port() {
        return httpServer.getAddress().getPort();
    }

    void start() {
        httpServer.start();
    }

    void stop() {
        httpServer.stop(0);
        executor.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());

            if ("/health".equals(path)) {
                requireMethod(method, "GET");
                sendJson(exchange, 200, healthJson());
            } else if ("/agent/info".equals(path)) {
                requireMethod(method, "GET");
                sendJson(exchange, 200, agentInfoJson());
            } else if ("/windows".equals(path)) {
                requireMethod(method, "GET");
                sendJson(exchange, 200, service.listWindowsJson());
            } else if ("/snapshot".equals(path)) {
                requireMethod(method, "GET");
                sendJson(exchange, 200, service.snapshotJson(query.get("window")));
            } else if ("/screenshot".equals(path)) {
                requireMethod(method, "GET");
                sendBytes(exchange, 200, "image/png", service.screenshot(query.get("window")));
            } else if ("/click".equals(path)) {
                requireMethod(method, "POST");
                service.click(ComponentSelector.fromQuery(query));
                sendSuccess(exchange);
            } else if ("/setText".equals(path)) {
                requireMethod(method, "POST");
                if (!query.containsKey("value")) {
                    throw new ApiException(400, "Query parameter 'value' is required");
                }
                service.setText(ComponentSelector.fromQuery(query), query.get("value"));
                sendSuccess(exchange);
            } else if ("/pressKey".equals(path)) {
                requireMethod(method, "POST");
                service.pressKey(ComponentSelector.fromQuery(query), query.get("key"));
                sendSuccess(exchange);
            } else if ("/select".equals(path)) {
                requireMethod(method, "POST");
                service.setSelected(ComponentSelector.fromQuery(query), parseBoolean(query.get("selected"), true));
                sendSuccess(exchange);
            } else if ("/selectCombo".equals(path)) {
                requireMethod(method, "POST");
                service.selectCombo(ComponentSelector.fromQuery(query), query.get("value"), parseInteger(query.get("index")));
                sendSuccess(exchange);
            } else if ("/setSpinnerValue".equals(path)) {
                requireMethod(method, "POST");
                if (!query.containsKey("value")) {
                    throw new ApiException(400, "Query parameter 'value' is required");
                }
                service.setSpinnerValue(ComponentSelector.fromQuery(query), query.get("value"));
                sendSuccess(exchange);
            } else if ("/closeWindow".equals(path)) {
                requireMethod(method, "POST");
                service.closeWindow(query.get("window"));
                sendSuccess(exchange);
            } else if ("/exit".equals(path)) {
                requireMethod(method, "POST");
                Integer code = parseInteger(query.get("code"));
                sendSuccess(exchange);
                Atdl4jAutomationAgent.requestExit(code == null ? 0 : code.intValue());
            } else {
                throw new ApiException(404, "Unknown endpoint: " + path);
            }
        } catch (ApiException e) {
            sendJson(exchange, e.status(), errorJson(e.getMessage()));
        } catch (Throwable t) {
            System.err.println("[atdl4j-automation-agent] Request failed: " + t);
            t.printStackTrace();
            sendJson(exchange, 500, errorJson(t.getClass().getName() + ": " + t.getMessage()));
        } finally {
            exchange.close();
        }
    }

    private String healthJson() {
        return new Json.ObjectBuilder()
                .put("status", "UP")
                .put("agent", "atdl4j-automation-agent")
                .put("pid", Atdl4jAutomationAgent.currentPid())
                .put("port", port())
                .put("attachedAt", attachedAt)
                .toString();
    }

    private String agentInfoJson() {
        boolean instrumentationAvailable = instrumentation != null;
        boolean canRedefine = instrumentationAvailable && instrumentation.isRedefineClassesSupported();
        boolean canRetransform = instrumentationAvailable && instrumentation.isRetransformClassesSupported();
        int atdl4jLoadedClasses = 0;
        if (instrumentationAvailable) {
            try {
                for (Class<?> loadedClass : instrumentation.getAllLoadedClasses()) {
                    if (loadedClass.getName().startsWith("org.atdl4j.")) {
                        atdl4jLoadedClasses++;
                    }
                }
            } catch (Throwable ignored) {
                atdl4jLoadedClasses = -1;
            }
        }
        String instrumentationJson = new Json.ObjectBuilder()
                .put("available", instrumentationAvailable)
                .put("canRedefineClasses", canRedefine)
                .put("canRetransformClasses", canRetransform)
                .toString();
        return new Json.ObjectBuilder()
                .put("agent", "atdl4j-automation-agent")
                .put("pid", Atdl4jAutomationAgent.currentPid())
                .put("javaVersion", System.getProperty("java.version"))
                .put("javaVendor", System.getProperty("java.vendor"))
                .put("osName", System.getProperty("os.name"))
                .put("attachedAt", attachedAt)
                .put("atdl4jLoadedClassCount", atdl4jLoadedClasses)
                .putRaw("instrumentation", instrumentationJson)
                .toString();
    }

    private static void requireMethod(String actual, String expected) {
        if (!expected.equalsIgnoreCase(actual)) {
            throw new ApiException(405, "Method " + actual + " not allowed; expected " + expected);
        }
    }

    private static void sendSuccess(HttpExchange exchange) throws IOException {
        sendJson(exchange, 200, new Json.ObjectBuilder().put("success", true).toString());
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        sendBytes(exchange, status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private static String errorJson(String message) {
        return new Json.ObjectBuilder()
                .put("success", false)
                .put("error", message)
                .toString();
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> result = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return result;
        }
        try {
            for (String pair : rawQuery.split("&")) {
                if (pair.isEmpty()) {
                    continue;
                }
                int separator = pair.indexOf('=');
                String key = separator >= 0 ? pair.substring(0, separator) : pair;
                String value = separator >= 0 ? pair.substring(separator + 1) : "";
                result.put(decode(key), decode(value));
            }
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Invalid query string: " + rawQuery);
        }
        return result;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 not supported", e);
        }
    }

    private static boolean parseBoolean(String value, boolean defaultValue) {
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        if ("true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("false".equalsIgnoreCase(value)) {
            return false;
        }
        throw new ApiException(400, "Invalid boolean value: " + value);
    }

    private static Integer parseInteger(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            throw new ApiException(400, "Invalid integer value: " + value);
        }
    }
}
