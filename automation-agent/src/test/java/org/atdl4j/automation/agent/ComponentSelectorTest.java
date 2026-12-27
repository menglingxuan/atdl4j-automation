package org.atdl4j.automation.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ComponentSelectorTest {
    @Test
    void requiresAtLeastOneComponentCriterion() {
        ApiException exception = assertThrows(ApiException.class, () -> ComponentSelector.fromQuery(Map.of("window", "w0")));
        assertEquals(400, exception.status());
    }

    @Test
    void parsesIndexAndRejectsNegativeIndex() {
        ComponentSelector selector = ComponentSelector.fromQuery(Map.of("role", "JButton", "index", "2"));
        assertEquals(2, selector.index());
        assertEquals("JButton", selector.role());

        ApiException exception = assertThrows(ApiException.class,
                () -> ComponentSelector.fromQuery(Map.of("role", "JButton", "index", "-1")));
        assertEquals(400, exception.status());
    }
}
