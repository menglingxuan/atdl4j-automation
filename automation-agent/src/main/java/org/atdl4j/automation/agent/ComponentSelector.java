package org.atdl4j.automation.agent;

import java.util.Map;

final class ComponentSelector {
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
    private int index;

    static ComponentSelector fromQuery(Map<String, String> query) {
        ComponentSelector selector = new ComponentSelector();
        selector.id = query.get("id");
        selector.window = query.get("window");
        selector.role = query.get("role");
        selector.roleContains = query.get("roleContains");
        selector.className = query.get("className");
        selector.classNameContains = query.get("classNameContains");
        selector.text = query.get("text");
        selector.textContains = query.get("textContains");
        selector.name = query.get("name");
        selector.nameContains = query.get("nameContains");
        selector.borderTitle = query.get("borderTitle");
        selector.borderTitleContains = query.get("borderTitleContains");
        String indexValue = query.get("index");
        if (indexValue != null && !indexValue.trim().isEmpty()) {
            try {
                selector.index = Integer.parseInt(indexValue);
            } catch (NumberFormatException e) {
                throw new ApiException(400, "Invalid index: " + indexValue);
            }
            if (selector.index < 0) {
                throw new ApiException(400, "Index must be >= 0");
            }
        }
        if (selector.hasNoCriteria()) {
            throw new ApiException(400, "Selector requires at least one of: id, role, roleContains, className, classNameContains, text, textContains, name, nameContains, borderTitle, borderTitleContains");
        }
        return selector;
    }

    boolean hasNoCriteria() {
        return isBlank(id) && isBlank(role) && isBlank(roleContains) && isBlank(className) && isBlank(classNameContains)
                && isBlank(text) && isBlank(textContains) && isBlank(name) && isBlank(nameContains)
                && isBlank(borderTitle) && isBlank(borderTitleContains);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    String id() {
        return id;
    }

    String window() {
        return window;
    }

    String role() {
        return role;
    }

    String roleContains() {
        return roleContains;
    }

    String className() {
        return className;
    }

    String classNameContains() {
        return classNameContains;
    }

    String text() {
        return text;
    }

    String textContains() {
        return textContains;
    }

    String name() {
        return name;
    }

    String nameContains() {
        return nameContains;
    }

    String borderTitle() {
        return borderTitle;
    }

    String borderTitleContains() {
        return borderTitleContains;
    }

    int index() {
        return index;
    }

    @Override
    public String toString() {
        Json.ObjectBuilder builder = new Json.ObjectBuilder();
        if (id != null) builder.put("id", id);
        if (window != null) builder.put("window", window);
        if (role != null) builder.put("role", role);
        if (roleContains != null) builder.put("roleContains", roleContains);
        if (className != null) builder.put("className", className);
        if (classNameContains != null) builder.put("classNameContains", classNameContains);
        if (text != null) builder.put("text", text);
        if (textContains != null) builder.put("textContains", textContains);
        if (name != null) builder.put("name", name);
        if (nameContains != null) builder.put("nameContains", nameContains);
        if (borderTitle != null) builder.put("borderTitle", borderTitle);
        if (borderTitleContains != null) builder.put("borderTitleContains", borderTitleContains);
        builder.put("index", index);
        return builder.toString();
    }
}
