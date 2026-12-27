package org.atdl4j.automation.fixtures;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import org.atdl4j.automation.agent.ComponentInfo;
import org.atdl4j.automation.agent.ComponentSelector;
import org.atdl4j.automation.demo.AutomationException;

/**
 * Custom component fixture for the JIDE enhanced spinner used by atdl4j Clock controls
 * ({@code com.jidesoft.spinner.DateSpinner extends javax.swing.JSpinner}).
 */
public final class JideDateSpinnerFixture {
    public static final String JIDE_DATE_SPINNER_CLASS = "com.jidesoft.spinner.DateSpinner";

    private final Atdl4jGuiFixture gui;
    private final String componentName;
    private final DateTimeFormatter valueFormatter;

    public JideDateSpinnerFixture(Atdl4jGuiFixture gui, String componentName, String formatPattern) {
        this.gui = gui;
        this.componentName = componentName;
        this.valueFormatter = DateTimeFormatter.ofPattern(formatPattern);
    }

    public String componentName() {
        return componentName;
    }

    public Optional<ComponentInfo> findOptional() {
        return gui.findOptional(candidate -> componentName.equals(candidate.name()));
    }

    public ComponentInfo verifyJideComponent(ComponentInfo component) {
        if (!JIDE_DATE_SPINNER_CLASS.equals(component.className())) {
            throw new AutomationException("Component '" + componentName + "' is not a JIDE DateSpinner; actual class: "
                    + component.className() + " (" + component.role() + ")");
        }
        return component;
    }

    public ComponentInfo requireJideComponent() {
        ComponentInfo component = findOptional()
                .orElseThrow(() -> new AutomationException("JIDE DateSpinner not found: " + componentName));
        return verifyJideComponent(component);
    }

    public String valueText() {
        return requireJideComponent().text();
    }

    public boolean isEnabled() {
        return requireJideComponent().enabled();
    }

    public void setFormattedValue(String formattedValue) {
        requireJideComponent();
        ComponentSelector selector = new ComponentSelector()
                .window(gui.window().id())
                .name(componentName)
                .className(JIDE_DATE_SPINNER_CLASS);
        gui.agent().setSpinnerValue(selector, formattedValue);
    }

    public JideDateSpinnerFixture setDate(LocalDate date) {
        setFormattedValue(valueFormatter.format(date));
        return this;
    }

    public JideDateSpinnerFixture setTime(LocalTime time) {
        setFormattedValue(valueFormatter.format(time));
        return this;
    }
}
