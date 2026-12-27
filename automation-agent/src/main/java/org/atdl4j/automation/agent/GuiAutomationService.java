package org.atdl4j.automation.agent;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.InvocationEvent;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.text.Format;
import java.text.NumberFormat;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.TitledBorder;
import javax.swing.text.JTextComponent;

final class GuiAutomationService {
    private static final class ComponentEntry {
        private final String id;
        private final Component component;
        private final String borderTitle;

        ComponentEntry(String id, Component component, String borderTitle) {
            this.id = id;
            this.component = component;
            this.borderTitle = borderTitle;
        }

        String id() {
            return id;
        }

        Component component() {
            return component;
        }

        String borderTitle() {
            return borderTitle;
        }
    }

    String listWindowsJson() {
        return onEdt(new ThrowingSupplier<String>() {
            @Override
            public String get() {
                List<Window> windows = displayableWindows();
                StringBuilder list = new StringBuilder("[");
                for (int i = 0; i < windows.size(); i++) {
                    if (i > 0) {
                        list.append(',');
                    }
                    list.append(windowJson(windows.get(i), "w" + i));
                }
                list.append(']');
                return new Json.ObjectBuilder().putRaw("windows", list.toString()).toString();
            }
        });
    }

    String snapshotJson(final String windowParam) {
        return onEdt(new ThrowingSupplier<String>() {
            @Override
            public String get() {
                Window window = resolveWindow(windowParam);
                List<ComponentEntry> entries = collectEntries(window);
                StringBuilder components = new StringBuilder("[");
                for (int i = 0; i < entries.size(); i++) {
                    if (i > 0) {
                        components.append(',');
                    }
                    components.append(componentJson(entries.get(i)));
                }
                components.append(']');
                return new Json.ObjectBuilder()
                        .putRaw("window", windowJson(window, windowId(window)))
                        .putRaw("components", components.toString())
                        .toString();
            }
        });
    }

    void click(final ComponentSelector selector) {
        onEdt(new ThrowingSupplier<Void>() {
            @Override
            public Void get() {
                Component component = findComponent(selector);
                if (!(component instanceof AbstractButton)) {
                    throw new ApiException(400, "Component is not clickable: " + component.getClass().getName());
                }
                AbstractButton button = (AbstractButton) component;
                if (!button.isEnabled()) {
                    throw new ApiException(409, "Component is disabled: " + describe(component));
                }
                button.doClick();
                return null;
            }
        });
    }

    void setText(final ComponentSelector selector, final String value) {
        onEdt(new ThrowingSupplier<Void>() {
            @Override
            public Void get() {
                Component component = findComponent(selector);
                if (!(component instanceof JTextComponent)) {
                    throw new ApiException(400, "Component is not a text component: " + component.getClass().getName());
                }
                ((JTextComponent) component).setText(value == null ? "" : value);
                return null;
            }
        });
    }

    void pressKey(final ComponentSelector selector, String keyName) {
        final int keyCode = resolveKeyCode(keyName);
        final char keyChar = keyChar(keyCode);
        onEdt(new ThrowingSupplier<Void>() {
            @Override
            public Void get() {
                Component component = findComponent(selector);
                if (!component.isEnabled()) {
                    throw new ApiException(409, "Component is disabled: " + describe(component));
                }
                long now = System.currentTimeMillis();
                KeyEvent pressed = new KeyEvent(component, KeyEvent.KEY_PRESSED, now, 0, keyCode, keyChar);
                KeyEvent released = new KeyEvent(component, KeyEvent.KEY_RELEASED, now + 1, 0, keyCode, keyChar);
                // Invoke listeners directly: dispatching a synthetic KeyEvent can block the EDT when the
                // attached GUI has no native keyboard focus owner.
                KeyListener[] keyListeners = component.getKeyListeners();
                for (int i = 0; i < keyListeners.length; i++) {
                    keyListeners[i].keyPressed(pressed);
                }
                for (int i = 0; i < keyListeners.length; i++) {
                    keyListeners[i].keyReleased(released);
                }
                return null;
            }
        });
    }

    void setSelected(final ComponentSelector selector, final boolean selected) {
        onEdt(new ThrowingSupplier<Void>() {
            @Override
            public Void get() {
                Component component = findComponent(selector);
                if (!(component instanceof AbstractButton)) {
                    throw new ApiException(400, "Component is not a toggle button: " + component.getClass().getName());
                }
                AbstractButton button = (AbstractButton) component;
                if (!button.isEnabled()) {
                    throw new ApiException(409, "Component is disabled: " + describe(component));
                }
                if (button.isSelected() != selected) {
                    button.doClick();
                }
                return null;
            }
        });
    }

    void selectCombo(final ComponentSelector selector, final String value, final Integer index) {
        if (value == null && index == null) {
            throw new ApiException(400, "Either value or index is required");
        }
        onEdt(new ThrowingSupplier<Void>() {
            @Override
            public Void get() {
                Component component = findComponent(selector);
                if (!(component instanceof JComboBox)) {
                    throw new ApiException(400, "Component is not a combo box: " + component.getClass().getName());
                }
                JComboBox<?> comboBox = (JComboBox<?>) component;
                if (value != null) {
                    int found = -1;
                    for (int i = 0; i < comboBox.getItemCount(); i++) {
                        Object item = comboBox.getItemAt(i);
                        if (item != null && item.toString().equals(value)) {
                            found = i;
                            break;
                        }
                    }
                    if (found < 0) {
                        throw new ApiException(404, "Combo box item not found: " + value);
                    }
                    comboBox.setSelectedIndex(found);
                } else {
                    if (index.intValue() < 0 || index.intValue() >= comboBox.getItemCount()) {
                        throw new ApiException(404, "Combo box index out of range: " + index + " (item count " + comboBox.getItemCount() + ")");
                    }
                    comboBox.setSelectedIndex(index.intValue());
                }
                return null;
            }
        });
    }

    void setSpinnerValue(final ComponentSelector selector, final String value) {
        if (value == null) {
            throw new ApiException(400, "Spinner value is required");
        }
        onEdt(new ThrowingSupplier<Void>() {
            @Override
            public Void get() {
                Component component = findComponent(selector);
                if (!(component instanceof JSpinner)) {
                    throw new ApiException(400, "Component is not a JSpinner: " + component.getClass().getName());
                }
                JSpinner spinner = (JSpinner) component;
                if (!spinner.isEnabled()) {
                    throw new ApiException(409, "Component is disabled: " + describe(component));
                }
                spinner.setValue(parseSpinnerValue(spinner, value));
                return null;
            }
        });
    }

    private static Object parseSpinnerValue(JSpinner spinner, String value) {
        if (spinner.getEditor() instanceof JSpinner.DateEditor) {
            JSpinner.DateEditor dateEditor = (JSpinner.DateEditor) spinner.getEditor();
            try {
                return dateEditor.getFormat().parse(value);
            } catch (ParseException e) {
                throw new ApiException(400, "Invalid date/time value '" + value + "' for spinner format '"
                        + dateEditor.getFormat() + "'");
            }
        }
        if (spinner.getEditor() instanceof JSpinner.NumberEditor) {
            JSpinner.NumberEditor numberEditor = (JSpinner.NumberEditor) spinner.getEditor();
            Format format = numberEditor.getFormat();
            if (format instanceof NumberFormat) {
                NumberFormat numberFormat = (NumberFormat) format;
                try {
                    return numberFormat.parse(value);
                } catch (ParseException e) {
                    throw new ApiException(400, "Invalid numeric value '" + value + "' for spinner format '"
                            + numberFormat + "'");
                }
            }
        }
        Object currentValue = spinner.getValue();
        if (currentValue == null || currentValue instanceof String) {
            return value;
        }
        throw new ApiException(400, "Unsupported JSpinner value type: " + currentValue.getClass().getName());
    }

    byte[] screenshot(final String windowParam) {
        return onEdt(new ThrowingSupplier<byte[]>() {
            @Override
            public byte[] get() throws Exception {
                Window window = resolveWindow(windowParam);
                int width = window.getWidth();
                int height = window.getHeight();
                if (width <= 0 || height <= 0) {
                    Dimension preferred = window.getPreferredSize();
                    width = Math.max(1, preferred.width);
                    height = Math.max(1, preferred.height);
                    window.setSize(width, height);
                    window.validate();
                }
                BufferedImage bufferedImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = bufferedImage.createGraphics();
                try {
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(0, 0, width, height);
                    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    window.printAll(graphics);
                } finally {
                    graphics.dispose();
                }
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                try {
                    if (!ImageIO.write(bufferedImage, "png", output)) {
                        throw new IllegalStateException("No PNG ImageIO writer available");
                    }
                    return output.toByteArray();
                } catch (IOException e) {
                    throw new IllegalStateException("Failed to encode screenshot", e);
                } finally {
                    try {
                        output.close();
                    } catch (IOException ignored) {
                        // ignore
                    }
                }
            }
        });
    }

    void closeWindow(final String windowParam) {
        onEdt(new ThrowingSupplier<Void>() {
            @Override
            public Void get() {
                Window window = resolveWindow(windowParam);
                window.dispatchEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSING));
                if (window.isDisplayable()) {
                    window.dispose();
                }
                return null;
            }
        });
    }

    private Component findComponent(ComponentSelector selector) {
        List<ComponentEntry> entries = new ArrayList<ComponentEntry>();
        if (!isBlank(selector.window())) {
            entries.addAll(collectEntries(resolveWindow(selector.window())));
        } else {
            for (Window window : displayableWindows()) {
                entries.addAll(collectEntries(window));
            }
        }

        List<ComponentEntry> matches = new ArrayList<ComponentEntry>();
        for (ComponentEntry entry : entries) {
            if (matches(entry, selector)) {
                matches.add(entry);
            }
        }
        if (matches.isEmpty()) {
            throw new ApiException(404, "No component matched selector " + selector);
        }
        if (selector.index() >= matches.size()) {
            throw new ApiException(404, "Selector matched " + matches.size() + " component(s), index " + selector.index()
                    + " is out of range: " + selector);
        }
        return matches.get(selector.index()).component();
    }

    private static boolean matches(ComponentEntry entry, ComponentSelector selector) {
        Component component = entry.component();
        String role = component.getClass().getSimpleName();
        if (selector.id() != null && !selector.id().equals(entry.id())) {
            return false;
        }
        if (selector.role() != null && !selector.role().equals(role)) {
            return false;
        }
        if (selector.roleContains() != null && !role.contains(selector.roleContains())) {
            return false;
        }
        String className = component.getClass().getName();
        if (selector.className() != null && !selector.className().equals(className)) {
            return false;
        }
        if (selector.classNameContains() != null && !className.contains(selector.classNameContains())) {
            return false;
        }
        if (selector.text() != null && !selector.text().equals(componentText(component))) {
            return false;
        }
        if (selector.textContains() != null) {
            String text = componentText(component);
            if (text == null || !text.contains(selector.textContains())) {
                return false;
            }
        }
        if (selector.name() != null && !selector.name().equals(component.getName())) {
            return false;
        }
        if (selector.nameContains() != null) {
            String name = component.getName();
            if (name == null || !name.contains(selector.nameContains())) {
                return false;
            }
        }
        if (selector.borderTitle() != null && !selector.borderTitle().equals(entry.borderTitle())) {
            return false;
        }
        if (selector.borderTitleContains() != null) {
            if (entry.borderTitle() == null || !entry.borderTitle().contains(selector.borderTitleContains())) {
                return false;
            }
        }
        return true;
    }

    private static List<Window> displayableWindows() {
        Window[] allWindows = Window.getWindows();
        List<Window> result = new ArrayList<Window>();
        for (int i = 0; i < allWindows.length; i++) {
            if (allWindows[i].isDisplayable()) {
                result.add(allWindows[i]);
            }
        }
        return result;
    }

    private static Window resolveWindow(String windowParam) {
        List<Window> windows = displayableWindows();
        if (windows.isEmpty()) {
            throw new ApiException(404, "No displayable GUI windows are open");
        }
        if (!isBlank(windowParam)) {
            if (windowParam.matches("w\\d+")) {
                int index = Integer.parseInt(windowParam.substring(1));
                if (index >= 0 && index < windows.size()) {
                    return windows.get(index);
                }
                throw new ApiException(404, "Window not found: " + windowParam);
            }
            for (Window window : windows) {
                if (windowParam.equals(windowTitle(window))) {
                    return window;
                }
            }
            for (Window window : windows) {
                String title = windowTitle(window);
                if (title != null && title.contains(windowParam)) {
                    return window;
                }
            }
            throw new ApiException(404, "Window not found: " + windowParam);
        }
        for (Window window : windows) {
            if (window instanceof Frame) {
                Frame frame = (Frame) window;
                if (frame.isShowing() && frame.getTitle() != null && !frame.getTitle().trim().isEmpty()) {
                    return window;
                }
            }
        }
        for (Window window : windows) {
            if (window.isShowing()) {
                return window;
            }
        }
        return windows.get(0);
    }

    private static String windowTitle(Window window) {
        if (window instanceof Frame) {
            return ((Frame) window).getTitle();
        }
        if (window instanceof Dialog) {
            return ((Dialog) window).getTitle();
        }
        return null;
    }

    private static String windowId(Window window) {
        List<Window> windows = displayableWindows();
        for (int i = 0; i < windows.size(); i++) {
            if (windows.get(i) == window) {
                return "w" + i;
            }
        }
        return "w-1";
    }

    private static List<ComponentEntry> collectEntries(Window window) {
        List<ComponentEntry> entries = new ArrayList<ComponentEntry>();
        collectEntries(window, windowId(window), entries);
        return entries;
    }

    private static void collectEntries(Container parent, String parentId, List<ComponentEntry> entries) {
        Component[] children = parent.getComponents();
        for (int i = 0; i < children.length; i++) {
            Component child = children[i];
            String id = parentId + "/" + i;
            entries.add(new ComponentEntry(id, child, nearestBorderTitle(child)));
            if (child instanceof Container) {
                collectEntries((Container) child, id, entries);
            }
        }
    }

    private static String nearestBorderTitle(Component component) {
        Component current = component;
        while (current != null) {
            if (current instanceof JComponent) {
                JComponent jComponent = (JComponent) current;
                String title = extractTitledBorderTitle(jComponent.getBorder());
                if (title != null && !title.trim().isEmpty()) {
                    return title;
                }
            }
            current = current.getParent();
        }
        return null;
    }

    private static String extractTitledBorderTitle(Border border) {
        if (border instanceof TitledBorder) {
            return ((TitledBorder) border).getTitle();
        }
        if (border instanceof CompoundBorder) {
            CompoundBorder compoundBorder = (CompoundBorder) border;
            String title = extractTitledBorderTitle(compoundBorder.getOutsideBorder());
            if (title != null && !title.trim().isEmpty()) {
                return title;
            }
            return extractTitledBorderTitle(compoundBorder.getInsideBorder());
        }
        return null;
    }

    private static String componentText(Component component) {
        if (component instanceof AbstractButton) {
            return ((AbstractButton) component).getText();
        }
        if (component instanceof JLabel) {
            return ((JLabel) component).getText();
        }
        if (component instanceof JTextComponent) {
            return ((JTextComponent) component).getText();
        }
        if (component instanceof JComboBox) {
            Object selected = ((JComboBox<?>) component).getSelectedItem();
            return selected == null ? null : selected.toString();
        }
        if (component instanceof JSpinner) {
            JSpinner spinner = (JSpinner) component;
            if (spinner.getEditor() instanceof JSpinner.DefaultEditor) {
                JSpinner.DefaultEditor defaultEditor = (JSpinner.DefaultEditor) spinner.getEditor();
                return defaultEditor.getTextField().getText();
            }
            Object value = spinner.getValue();
            return value == null ? null : value.toString();
        }
        if (component instanceof Frame) {
            return ((Frame) component).getTitle();
        }
        if (component instanceof Dialog) {
            return ((Dialog) component).getTitle();
        }
        return null;
    }

    private static String describe(Component component) {
        Json.ObjectBuilder builder = new Json.ObjectBuilder()
                .put("role", component.getClass().getSimpleName())
                .put("name", component.getName())
                .put("text", componentText(component));
        return builder.toString();
    }

    private static String componentJson(ComponentEntry entry) {
        Component component = entry.component();
        boolean isContainer = component instanceof Container;
        String layout = null;
        if (isContainer) {
            Container container = (Container) component;
            if (container.getLayout() != null) {
                layout = container.getLayout().getClass().getName();
            }
        }
        String toolTip = null;
        if (component instanceof JComponent) {
            toolTip = ((JComponent) component).getToolTipText();
        }
        boolean selected = component instanceof AbstractButton && ((AbstractButton) component).isSelected();
        boolean editable = false;
        if (component instanceof JTextComponent) {
            editable = ((JTextComponent) component).isEditable();
        } else if (component instanceof JComboBox) {
            editable = ((JComboBox<?>) component).isEditable();
        } else if (component instanceof JSpinner) {
            editable = component.isEnabled();
        }
        Json.ObjectBuilder builder = new Json.ObjectBuilder()
                .put("id", entry.id())
                .put("role", component.getClass().getSimpleName())
                .put("className", component.getClass().getName())
                .put("text", componentText(component))
                .put("name", component.getName())
                .put("borderTitle", entry.borderTitle())
                .put("toolTip", toolTip)
                .put("enabled", component.isEnabled())
                .put("visible", component.isVisible())
                .put("showing", component.isShowing())
                .put("layout", layout)
                .put("awtType", awtType(component))
                .put("x", component.getX())
                .put("y", component.getY())
                .put("width", component.getWidth())
                .put("height", component.getHeight())
                .put("background", colorHex(component.getBackground()))
                .put("selected", selected)
                .put("editable", editable);
        if (component instanceof JComboBox) {
            JComboBox<?> comboBox = (JComboBox<?>) component;
            List<String> items = new ArrayList<String>();
            for (int i = 0; i < comboBox.getItemCount(); i++) {
                Object item = comboBox.getItemAt(i);
                items.add(item == null ? null : item.toString());
            }
            builder.putRaw("items", Json.stringArray(items));
        } else if (component instanceof JList) {
            JList<?> list = (JList<?>) component;
            List<String> items = new ArrayList<String>();
            for (int i = 0; i < list.getModel().getSize(); i++) {
                Object item = list.getModel().getElementAt(i);
                items.add(item == null ? null : item.toString());
            }
            builder.putRaw("items", Json.stringArray(items));
        }
        return builder.toString();
    }

    private static String windowJson(Window window, String id) {
        return new Json.ObjectBuilder()
                .put("id", id)
                .put("title", windowTitle(window))
                .put("role", window.getClass().getSimpleName())
                .put("className", window.getClass().getName())
                .put("visible", window.isVisible())
                .put("showing", window.isShowing())
                .put("x", window.getX())
                .put("y", window.getY())
                .put("width", window.getWidth())
                .put("height", window.getHeight())
                .put("layout", window.getLayout() == null ? null : window.getLayout().getClass().getName())
                .put("awtType", awtType(window))
                .toString();
    }

    private static String awtType(Component component) {
        if (component instanceof Window) {
            return Window.class.getName();
        }
        if (component instanceof Container) {
            return Container.class.getName();
        }
        return Component.class.getName();
    }

    private static String colorHex(Color color) {
        return color == null ? null : String.format("#%06x", color.getRGB() & 0xFFFFFF);
    }

    private static int resolveKeyCode(String keyName) {
        if (keyName == null || keyName.trim().isEmpty()) {
            throw new ApiException(400, "Key is required");
        }
        String key = keyName.trim().toUpperCase();
        if ("ENTER".equals(key) || "RETURN".equals(key)) {
            return KeyEvent.VK_ENTER;
        } else if ("TAB".equals(key)) {
            return KeyEvent.VK_TAB;
        } else if ("ESCAPE".equals(key) || "ESC".equals(key)) {
            return KeyEvent.VK_ESCAPE;
        } else if ("SPACE".equals(key)) {
            return KeyEvent.VK_SPACE;
        } else if ("UP".equals(key)) {
            return KeyEvent.VK_UP;
        } else if ("DOWN".equals(key)) {
            return KeyEvent.VK_DOWN;
        } else if ("LEFT".equals(key)) {
            return KeyEvent.VK_LEFT;
        } else if ("RIGHT".equals(key)) {
            return KeyEvent.VK_RIGHT;
        } else if ("BACKSPACE".equals(key)) {
            return KeyEvent.VK_BACK_SPACE;
        }
        throw new ApiException(400, "Unsupported key: " + keyName);
    }

    private static char keyChar(int keyCode) {
        if (keyCode == KeyEvent.VK_ENTER) {
            return '\n';
        } else if (keyCode == KeyEvent.VK_TAB) {
            return '\t';
        } else if (keyCode == KeyEvent.VK_SPACE) {
            return ' ';
        } else if (keyCode == KeyEvent.VK_ESCAPE) {
            return (char) 27;
        } else if (keyCode == KeyEvent.VK_BACK_SPACE) {
            return '\b';
        }
        return KeyEvent.CHAR_UNDEFINED;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static <T> T onEdt(final ThrowingSupplier<T> action) {
        boolean hasAppContext = true;
        try {
            if (SwingUtilities.isEventDispatchThread()) {
                return invokeAction(action);
            }
        } catch (NullPointerException e) {
            // Java Web Start agent threads have no AWT AppContext; dispatch via the app's EventQueue.
            hasAppContext = false;
        } catch (SecurityException e) {
            hasAppContext = false;
        }
        if (hasAppContext) {
            return invokeAndWaitOnCurrentContext(action);
        }
        return invokeOnApplicationEventQueue(action);
    }

    private static <T> T invokeOnApplicationEventQueue(final ThrowingSupplier<T> action) {
        EventQueue queue = findApplicationEventQueue();
        if (queue == null) {
            throw new IllegalStateException("No atdl4j AWT EventQueue found");
        }
        return invokeOnEventQueue(queue, action);
    }

    private static EventQueue findApplicationEventQueue() {
        EventQueue cached = applicationEventQueue;
        if (cached != null) {
            return cached;
        }
        synchronized (GuiAutomationService.class) {
            if (applicationEventQueue != null) {
                return applicationEventQueue;
            }
            for (EventQueue queue : allEventQueues()) {
                List<String> titles;
                try {
                    titles = invokeOnEventQueue(queue, new ThrowingSupplier<List<String>>() {
                        @Override
                        public List<String> get() {
                            List<String> result = new ArrayList<String>();
                            for (Window window : displayableWindows()) {
                                result.add(windowTitle(window));
                            }
                            return result;
                        }
                    });
                } catch (RuntimeException e) {
                    continue;
                }
                for (String title : titles) {
                    if (title != null && title.contains("atdl4j")
                            && !title.contains("控制台")
                            && !title.toLowerCase().contains("console")) {
                        applicationEventQueue = queue;
                        return queue;
                    }
                }
            }
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<EventQueue> allEventQueues() {
        List<EventQueue> queues = new ArrayList<EventQueue>();
        try {
            Class<?> appContextClass = Class.forName("sun.awt.AppContext");
            Object eventQueueKey = appContextClass.getField("EVENT_QUEUE_KEY").get(null);
            Method getAppContexts = appContextClass.getMethod("getAppContexts");
            Method get = appContextClass.getMethod("get", Object.class);
            Object contexts = getAppContexts.invoke(null);
            if (contexts instanceof Iterable) {
                for (Object context : (Iterable<Object>) contexts) {
                    Object queue = get.invoke(context, eventQueueKey);
                    if (queue instanceof EventQueue) {
                        queues.add((EventQueue) queue);
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to enumerate AWT EventQueues: " + e, e);
        }
        return queues;
    }

    private static <T> T invokeOnEventQueue(EventQueue queue, final ThrowingSupplier<T> action) {
        final AtomicReference<T> result = new AtomicReference<T>();
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        final CountDownLatch latch = new CountDownLatch(1);
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                try {
                    result.set(action.get());
                } catch (Throwable t) {
                    failure.set(t);
                } finally {
                    latch.countDown();
                }
            }
        };
        queue.postEvent(new InvocationEvent(queue, runnable));
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Swing EDT", e);
        }
        Throwable throwable = failure.get();
        if (throwable != null) {
            throw rethrow(throwable);
        }
        return result.get();
    }

    private static <T> T invokeAndWaitOnCurrentContext(final ThrowingSupplier<T> action) {
        final AtomicReference<T> result = new AtomicReference<T>();
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        try {
            SwingUtilities.invokeAndWait(new Runnable() {
                @Override
                public void run() {
                    try {
                        result.set(action.get());
                    } catch (Throwable t) {
                        failure.set(t);
                    }
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Swing EDT", e);
        } catch (InvocationTargetException e) {
            failure.set(e.getCause());
        }
        Throwable throwable = failure.get();
        if (throwable != null) {
            throw rethrow(throwable);
        }
        return result.get();
    }

    private static <T> T invokeAction(ThrowingSupplier<T> action) {
        try {
            return action.get();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    private static RuntimeException rethrow(Throwable throwable) {
        if (throwable instanceof ApiException) {
            return (ApiException) throwable;
        }
        if (throwable instanceof RuntimeException) {
            return (RuntimeException) throwable;
        }
        return new IllegalStateException(throwable == null ? null : throwable.getMessage(), throwable);
    }

    private static volatile EventQueue applicationEventQueue;

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}
