package org.atdl4j.automation.agent;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ComponentSelector {
    private String id;
    private String window;
    private String role;
    private String roleContains;
    private String className;
    private String classNameContains;
    private String text;
    private String textContains;
    private String name;
    private String nameContains;
    private String borderTitle;
    private String borderTitleContains;
    private Integer index;

    public ComponentSelector id(String id) {
        this.id = id;
        return this;
    }

    public ComponentSelector window(String window) {
        this.window = window;
        return this;
    }

    public ComponentSelector role(String role) {
        this.role = role;
        return this;
    }

    public ComponentSelector roleContains(String roleContains) {
        this.roleContains = roleContains;
        return this;
    }

    public ComponentSelector className(String className) {
        this.className = className;
        return this;
    }

    public ComponentSelector classNameContains(String classNameContains) {
        this.classNameContains = classNameContains;
        return this;
    }

    public ComponentSelector text(String text) {
        this.text = text;
        return this;
    }

    public ComponentSelector textContains(String textContains) {
        this.textContains = textContains;
        return this;
    }

    public ComponentSelector name(String name) {
        this.name = name;
        return this;
    }

    public ComponentSelector nameContains(String nameContains) {
        this.nameContains = nameContains;
        return this;
    }

    public ComponentSelector borderTitle(String borderTitle) {
        this.borderTitle = borderTitle;
        return this;
    }

    public ComponentSelector borderTitleContains(String borderTitleContains) {
        this.borderTitleContains = borderTitleContains;
        return this;
    }

    public ComponentSelector index(Integer index) {
        this.index = index;
        return this;
    }

    Map<String, String> toQueryParameters() {
        Map<String, String> params = new LinkedHashMap<>();
        putIfNotNull(params, "id", id);
        putIfNotNull(params, "window", window);
        putIfNotNull(params, "role", role);
        putIfNotNull(params, "roleContains", roleContains);
        putIfNotNull(params, "className", className);
        putIfNotNull(params, "classNameContains", classNameContains);
        putIfNotNull(params, "text", text);
        putIfNotNull(params, "textContains", textContains);
        putIfNotNull(params, "name", name);
        putIfNotNull(params, "nameContains", nameContains);
        putIfNotNull(params, "borderTitle", borderTitle);
        putIfNotNull(params, "borderTitleContains", borderTitleContains);
        if (index != null) {
            params.put("index", Integer.toString(index));
        }
        return params;
    }

    private static void putIfNotNull(Map<String, String> params, String key, String value) {
        if (value != null) {
            params.put(key, value);
        }
    }

    @Override
    public String toString() {
        return toQueryParameters().toString();
    }
}
