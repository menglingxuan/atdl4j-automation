package org.atdl4j.automation.fixtures;

import org.atdl4j.automation.agent.ComponentInfo;
import org.atdl4j.automation.agent.ComponentSelector;

/**
 * Custom fixture for AWT/Swing component operations such as AWT event dispatch
 * (action/item events), text input and background colour inspection.
 */
public final class AwtComponentFixture {
    private final Atdl4jGuiFixture gui;

    public AwtComponentFixture(Atdl4jGuiFixture gui) {
        this.gui = gui;
    }

    public ComponentInfo byName(String name) {
        return gui.find("component named '" + name + "'", component -> name.equals(component.name()));
    }

    public ComponentInfo byRole(String role) {
        return gui.find("component with role '" + role + "'", component -> role.equals(component.role()));
    }

    public ComponentInfo byRoleAndText(String role, String text) {
        return gui.find("component role='" + role + "' text='" + text + "'",
                component -> role.equals(component.role()) && text.equals(component.text()));
    }

    public ComponentInfo descendantByRoleContains(ComponentInfo ancestor, String roleContains) {
        String prefix = ancestor.id() + "/";
        return gui.find("descendant role containing '" + roleContains + "' of " + ancestor.id(),
                component -> component.id().startsWith(prefix) && component.role().contains(roleContains));
    }

    public ComponentInfo refresh(ComponentInfo component) {
        return gui.find("component " + component.id(), candidate -> component.id().equals(candidate.id()));
    }

    public AwtComponentFixture setSelected(ComponentInfo component, boolean selected) {
        gui.agent().setSelected(selector(component), selected);
        return this;
    }

    public AwtComponentFixture click(ComponentInfo component) {
        gui.agent().click(selector(component));
        return this;
    }

    public AwtComponentFixture setText(ComponentInfo component, String value) {
        gui.agent().setText(selector(component), value);
        return this;
    }

    private ComponentSelector selector(ComponentInfo component) {
        return new ComponentSelector().window(gui.window().id()).id(component.id());
    }
}
