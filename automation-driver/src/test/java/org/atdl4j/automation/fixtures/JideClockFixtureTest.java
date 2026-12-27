package org.atdl4j.automation.fixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URL;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.atdl4j.automation.agent.ComponentInfo;
import org.atdl4j.automation.agent.Snapshot;
import org.atdl4j.automation.config.AutomationProperties;
import org.junit.jupiter.api.Test;

class JideClockFixtureTest {
    private static final String STRATEGY_UI_REP = "JIDE Clock Fixture";

    @Test
    void operatesJideDateSpinnersThroughCustomClockFixture() throws Exception {
        AutomationProperties properties = TestAutomationProperties.fromSystemProperties();
        String strategyLocation = System.getProperty("atdl4j.automation.jide-strategy-location");
        if (strategyLocation == null || strategyLocation.isBlank()) {
            URL resource = getClass().getResource("/fixtures/jide-clock-strategy.xml");
            assertNotNull(resource, "jide-clock-strategy.xml test resource not found");
            strategyLocation = Path.of(resource.toURI()).toString();
        }
        LocalDate date = LocalDate.of(2026, 12, 27);
        LocalTime time = LocalTime.of(12, 34, 56);

        try (Atdl4jGuiFixture gui = Atdl4jGuiFixture.start(properties)) {
            Snapshot loaded = gui.loadStrategyLocation(strategyLocation, STRATEGY_UI_REP);
            ComponentInfo combo = gui.findIn(loaded, STRATEGY_UI_REP + " strategy combo",
                    component -> "JComboBox".equals(component.role())
                            && component.items().contains(STRATEGY_UI_REP));
            assertEquals(STRATEGY_UI_REP, combo.text());

            JideClockControlFixture dateClock = new JideClockControlFixture(gui, "c_FixtureDate");
            dateClock.verifyJideSpinners();
            assertTrue(dateClock.hasDateSpinner());
            assertFalse(dateClock.hasTimeSpinner());
            assertEquals(JideDateSpinnerFixture.JIDE_DATE_SPINNER_CLASS,
                    dateClock.dateSpinner().requireJideComponent().className());
            assertFalse(dateClock.dateSpinner().isEnabled(),
                    "JIDE date spinner should be disabled until the optional clock is enabled");
            dateClock.enable();
            assertTrue(dateClock.dateSpinner().isEnabled(),
                    "JIDE date spinner should be enabled after checking the enable button");
            dateClock.setDate(date);
            assertEquals("27.12.2026", dateClock.dateSpinner().valueText());

            JideClockControlFixture timeClock = new JideClockControlFixture(gui, "c_FixtureTime");
            timeClock.verifyJideSpinners();
            assertFalse(timeClock.hasDateSpinner());
            assertTrue(timeClock.hasTimeSpinner());
            assertEquals(JideDateSpinnerFixture.JIDE_DATE_SPINNER_CLASS,
                    timeClock.timeSpinner().requireJideComponent().className());
            assertFalse(timeClock.timeSpinner().isEnabled(),
                    "JIDE time spinner should be disabled until the optional clock is enabled");
            timeClock.enable();
            assertTrue(timeClock.timeSpinner().isEnabled(),
                    "JIDE time spinner should be enabled after checking the enable button");
            timeClock.setTime(time);
            assertEquals("12:34:56", timeClock.timeSpinner().valueText());

            gui.saveScreenshot("jide-clock-fixture-before-validate.png");

            String fixMessage = gui.validateOutput();
            String expectedDate = ZonedDateTime.of(date, LocalTime.MIDNIGHT, ZoneId.systemDefault())
                    .withZoneSameInstant(ZoneId.of("UTC"))
                    .format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            String expectedTime = ZonedDateTime.of(LocalDate.of(1970, 1, 1), time, ZoneId.systemDefault())
                    .withZoneSameInstant(ZoneId.of("UTC"))
                    .format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            assertTrue(fixMessage.contains("9992=" + expectedDate),
                    "Expected FIX message to contain 9992=" + expectedDate + " but was " + printable(fixMessage));
            assertTrue(fixMessage.contains("9991=" + expectedTime),
                    "Expected FIX message to contain 9991=" + expectedTime + " but was " + printable(fixMessage));
            gui.saveScreenshot("jide-clock-fixture-validated.png");
        }
    }

    private static String printable(String fixMessage) {
        return fixMessage == null ? "" : fixMessage.replace('\u0001', '|').replaceAll("[\\p{Cntrl}]", "?");
    }
}
