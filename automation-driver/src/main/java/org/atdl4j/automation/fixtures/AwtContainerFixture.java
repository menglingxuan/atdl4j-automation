package org.atdl4j.automation.fixtures;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.atdl4j.automation.agent.ComponentInfo;
import org.atdl4j.automation.agent.Snapshot;
import org.atdl4j.automation.demo.AutomationException;

/**
 * Custom fixture for inspecting AWT containers and their layout managers in the atdl4j GUI tree.
 */
public final class AwtContainerFixture {
    public static final String AWT_CONTAINER_CLASS = "java.awt.Container";
    public static final String GRID_BAG_LAYOUT = "java.awt.GridBagLayout";
    public static final String BORDER_LAYOUT = "java.awt.BorderLayout";
    public static final String GRID_LAYOUT = "java.awt.GridLayout";
    public static final String SPRING_LAYOUT = "javax.swing.SpringLayout";

    private final Atdl4jGuiFixture gui;

    public AwtContainerFixture(Atdl4jGuiFixture gui) {
        this.gui = gui;
    }

    public Snapshot snapshot() {
        return gui.snapshot();
    }

    public List<ComponentInfo> containers() {
        return snapshot().components().stream()
                .filter(component -> AWT_CONTAINER_CLASS.equals(component.awtType()))
                .toList();
    }

    public List<String> layoutManagers() {
        return containers().stream()
                .map(ComponentInfo::layout)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
    }

    public List<ComponentInfo> containersWithLayout(String layoutClassName) {
        return containers().stream()
                .filter(component -> layoutClassName.equals(component.layout()))
                .toList();
    }

    public AwtContainerFixture assertLayoutManagerPresent(String layoutClassName) {
        if (containersWithLayout(layoutClassName).isEmpty()) {
            throw new AutomationException("No AWT container with layout manager " + layoutClassName
                    + " found; available layouts: " + layoutManagers());
        }
        return this;
    }

    public ComponentInfo requireShowingContainerWithLayout(String layoutClassName) {
        return containersWithLayout(layoutClassName).stream()
                .filter(ComponentInfo::showing)
                .filter(component -> component.width() > 0 && component.height() > 0)
                .findFirst()
                .orElseThrow(() -> new AutomationException("No showing, laid-out AWT container with layout "
                        + layoutClassName + " found"));
    }

    public AwtContainerFixture assertLaidOut(ComponentInfo component) {
        if (!component.showing() || component.width() <= 0 || component.height() <= 0) {
            throw new AutomationException("Component is not laid out by AWT: " + describe(component)
                    + " showing=" + component.showing() + " bounds=" + component.width() + "x" + component.height());
        }
        return this;
    }

    public Optional<ComponentInfo> parentOf(ComponentInfo child) {
        int slash = child.id().lastIndexOf('/');
        if (slash <= 0) {
            return Optional.empty();
        }
        String parentId = child.id().substring(0, slash);
        return snapshot().components().stream()
                .filter(component -> parentId.equals(component.id()))
                .findFirst();
    }

    public AwtContainerFixture assertWithinParentBounds(ComponentInfo child) {
        Optional<ComponentInfo> parent = parentOf(child);
        if (parent.isEmpty()) {
            return this;
        }
        ComponentInfo parentComponent = parent.get();
        if (child.x() < 0 || child.y() < 0
                || child.x() + child.width() > parentComponent.width()
                || child.y() + child.height() > parentComponent.height()) {
            throw new AutomationException("Component " + describe(child) + " bounds "
                    + child.x() + "," + child.y() + " " + child.width() + "x" + child.height()
                    + " exceed parent " + describe(parentComponent) + " bounds " + parentComponent.width() + "x"
                    + parentComponent.height());
        }
        return this;
    }

    public static String describe(ComponentInfo component) {
        return component.role() + "(" + component.name() + ", id=" + component.id() + ")";
    }
}
