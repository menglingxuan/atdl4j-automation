package org.atdl4j.automation.fixtures;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.atdl4j.automation.agent.ComponentInfo;
import org.atdl4j.automation.agent.WindowInfo;
import org.atdl4j.automation.config.AutomationProperties;
import org.junit.jupiter.api.Test;

class AwtFixtureTest {
    private static final String CHECK_BOX_STRATEGY = "CheckBoxList Tests";

    @Test
    void awtWindowContainerLayoutsAndWindowEvent() {
        AutomationProperties properties = TestAutomationProperties.fromSystemProperties();
        String strategyLocation = TestAutomationProperties.strategyLocation();

        try (Atdl4jGuiFixture gui = Atdl4jGuiFixture.start(properties)) {
            gui.loadStrategyLocation(strategyLocation, CHECK_BOX_STRATEGY);

            WindowInfo window = new AwtWindowFixture(gui).requireAwtWindow();
            assertTrue(window.showing(), "atdl4j JFrame should be a showing AWT Window");
            assertTrue(window.width() > 0 && window.height() > 0, "AWT window should have positive bounds");

            AwtContainerFixture containers = new AwtContainerFixture(gui);
            List<String> layouts = containers.layoutManagers();
            assertTrue(layouts.contains(AwtContainerFixture.GRID_BAG_LAYOUT),
                    "atdl4j should use AWT GridBagLayout; found layouts: " + layouts);
            assertTrue(layouts.contains(AwtContainerFixture.BORDER_LAYOUT),
                    "atdl4j should use AWT BorderLayout; found layouts: " + layouts);

            ComponentInfo gridBagContainer = containers.requireShowingContainerWithLayout(AwtContainerFixture.GRID_BAG_LAYOUT);
            ComponentInfo borderContainer = containers.requireShowingContainerWithLayout(AwtContainerFixture.BORDER_LAYOUT);
            containers.assertLaidOut(gridBagContainer).assertLaidOut(borderContainer);

            AwtComponentFixture components = new AwtComponentFixture(gui);
            ComponentInfo validateButton = components.byRoleAndText("JButton", "Validate Output");
            ComponentInfo strategyCombo = components.byRole("JComboBox");
            ComponentInfo fileField = gui.find("file selection text field",
                    component -> component.role().contains("TextField")
                            && "Load FIXatdl XML File".equals(component.borderTitle()));
            containers.assertLaidOut(validateButton)
                    .assertWithinParentBounds(validateButton)
                    .assertLaidOut(strategyCombo)
                    .assertWithinParentBounds(strategyCombo)
                    .assertLaidOut(fileField)
                    .assertWithinParentBounds(fileField);
            gui.saveScreenshot("awt-window-layout.png");

            new AwtWindowFixture(gui).closeWithWindowEvent();
            assertFalse(gui.isAtdl4jWindowOpen(),
                    "AWT WINDOW_CLOSING event should dispose the atdl4j JFrame");
        }
    }

    @Test
    void awtItemEventTogglesWidgetEnablement() {
        AutomationProperties properties = TestAutomationProperties.fromSystemProperties();
        String strategyLocation = TestAutomationProperties.strategyLocation();

        try (Atdl4jGuiFixture gui = Atdl4jGuiFixture.start(properties)) {
            gui.loadStrategyLocation(strategyLocation, CHECK_BOX_STRATEGY);
            AwtComponentFixture components = new AwtComponentFixture(gui);

            ComponentInfo openCheckBox = components.byName("c_OpenClose/button/e_Open");
            ComponentInfo enableDisableCheckBox = components.byRoleAndText("JCheckBox", "Enable/disable");
            ComponentInfo strategyCombo = components.byRole("JComboBox");
            assertTrue(openCheckBox.enabled(), "CheckBoxList widget should start enabled");
            assertTrue(strategyCombo.enabled(), "Strategy combo should start enabled");
            assertFalse(enableDisableCheckBox.selected(), "Enable/disable checkbox should start unselected");

            components.setSelected(enableDisableCheckBox, true);
            assertTrue(components.refresh(enableDisableCheckBox).selected(),
                    "AWT ItemEvent should select the Enable/disable checkbox");
            assertFalse(components.refresh(openCheckBox).enabled(),
                    "AWT ItemListener should disable atdl4j widgets when Enable/disable is selected");
            assertFalse(components.refresh(strategyCombo).enabled(),
                    "AWT ItemListener should disable the strategy combo when Enable/disable is selected");
            gui.saveScreenshot("awt-item-event-widgets-disabled.png");

            components.setSelected(enableDisableCheckBox, false);
            assertFalse(components.refresh(enableDisableCheckBox).selected(),
                    "AWT ItemEvent should deselect the Enable/disable checkbox");
            assertTrue(components.refresh(openCheckBox).enabled(),
                    "AWT ItemListener should re-enable atdl4j widgets when Enable/disable is cleared");
            assertTrue(components.refresh(strategyCombo).enabled(),
                    "AWT ItemListener should re-enable the strategy combo when Enable/disable is cleared");
            gui.saveScreenshot("awt-item-event-widgets-enabled.png");
        }
    }

}
