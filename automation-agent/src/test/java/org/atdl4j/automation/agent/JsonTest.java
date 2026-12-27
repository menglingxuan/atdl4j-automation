package org.atdl4j.automation.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JsonTest {
    @Test
    void escapesControlCharactersInFixMessages() {
        String fixMessage = "847=1\u00016408=1\u0001";

        String json = Json.string(fixMessage);

        assertEquals("\"847=1\\u00016408=1\\u0001\"", json);
        assertTrue(json.indexOf('\u0001') < 0);
    }

    @Test
    void encodesNullAndQuotes() {
        assertEquals("null", Json.string(null));
        assertEquals("\"a\\\"b\\\\c\\n\"", Json.string("a\"b\\c\n"));
    }
}
