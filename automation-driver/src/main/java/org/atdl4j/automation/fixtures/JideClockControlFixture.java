package org.atdl4j.automation.fixtures;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.atdl4j.automation.agent.ComponentInfo;
import org.atdl4j.automation.agent.ComponentSelector;
import org.atdl4j.automation.demo.AutomationException;

public final class JideClockControlFixture {
    private final Atdl4jGuiFixture gui;
    private final String controlId;
    private final JideDateSpinnerFixture dateSpinner;
    private final JideDateSpinnerFixture timeSpinner;

    public JideClockControlFixture(Atdl4jGuiFixture gui, String controlId) {
        this.gui = gui;
        this.controlId = controlId;
        this.dateSpinner = new JideDateSpinnerFixture(gui, controlId + "/dateclock", "dd.MM.yyyy");
        this.timeSpinner = new JideDateSpinnerFixture(gui, controlId + "/timeclock", "HH:mm:ss");
    }

    public String controlId() {
        return controlId;
    }

    public JideDateSpinnerFixture dateSpinner() {
        return dateSpinner;
    }

    public JideDateSpinnerFixture timeSpinner() {
        return timeSpinner;
    }

    public boolean hasDateSpinner() {
        return dateSpinner.findOptional().isPresent();
    }

    public boolean hasTimeSpinner() {
        return timeSpinner.findOptional().isPresent();
    }

    public JideClockControlFixture enable() {
        gui.agent().setSelected(new ComponentSelector()
                .window(gui.window().id())
                .name(controlId + "/enablebutton"), true);
        return this;
    }

    public JideClockControlFixture disable() {
        gui.agent().setSelected(new ComponentSelector()
                .window(gui.window().id())
                .name(controlId + "/enablebutton"), false);
        return this;
    }

    public JideClockControlFixture setDate(LocalDate date) {
        dateSpinner.setDate(date);
        return this;
    }

    public JideClockControlFixture setTime(LocalTime time) {
        timeSpinner.setTime(time);
        return this;
    }

    public JideClockControlFixture verifyJideSpinners() {
        boolean found = false;
        for (JideDateSpinnerFixture spinner : List.of(dateSpinner, timeSpinner)) {
            Optional<ComponentInfo> existing = spinner.findOptional();
            if (existing.isPresent()) {
                spinner.verifyJideComponent(existing.get());
                found = true;
            }
        }
        if (!found) {
            throw new AutomationException("No JIDE DateSpinner found for clock control: " + controlId);
        }
        return this;
    }
}
