package org.atdl4j.automation.fixtures;

import java.time.Duration;
import org.atdl4j.automation.agent.WindowInfo;
import org.atdl4j.automation.demo.AutomationException;

/**
 * Custom fixture for atdl4j top-level windows, which are Swing windows backed by
 * {@code java.awt.Window}/{@code java.awt.Frame}.
 */
public final class AwtWindowFixture {
    public static final String AWT_WINDOW_CLASS = "java.awt.Window";

    private final Atdl4jGuiFixture gui;

    public AwtWindowFixture(Atdl4jGuiFixture gui) {
        this.gui = gui;
    }

    public WindowInfo window() {
        return gui.snapshot().window();
    }

    public WindowInfo requireAwtWindow() {
        WindowInfo window = window();
        if (!AWT_WINDOW_CLASS.equals(window.awtType())) {
            throw new AutomationException("Expected an AWT Window base type but was " + window.awtType()
                    + " (" + window.className() + ")");
        }
        if (!window.showing()) {
            throw new AutomationException("Expected AWT window to be showing: " + window.title());
        }
        if (window.width() <= 0 || window.height() <= 0) {
            throw new AutomationException("Expected AWT window to have positive bounds but was "
                    + window.width() + "x" + window.height());
        }
        return window;
    }

    public AwtWindowFixture closeWithWindowEvent() {
        gui.agent().closeWindow(gui.window().id());
        gui.await("AWT WINDOW_CLOSING event to dispose the atdl4j window", Duration.ofSeconds(5),
                () -> !gui.isAtdl4jWindowOpen());
        return this;
    }
}
