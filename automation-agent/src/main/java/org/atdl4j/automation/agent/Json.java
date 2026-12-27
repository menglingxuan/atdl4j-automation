package org.atdl4j.automation.agent;

import java.util.List;

final class Json {
    private Json() {
    }

    static String string(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        return sb.append('"').toString();
    }

    static String stringArray(List<String> values) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(string(values.get(i)));
        }
        return sb.append(']').toString();
    }

    static final class ObjectBuilder {
        private final StringBuilder sb = new StringBuilder("{");
        private boolean first = true;

        ObjectBuilder put(String key, String value) {
            return putRaw(key, string(value));
        }

        ObjectBuilder put(String key, boolean value) {
            return putRaw(key, Boolean.toString(value));
        }

        ObjectBuilder put(String key, int value) {
            return putRaw(key, Integer.toString(value));
        }

        ObjectBuilder put(String key, long value) {
            return putRaw(key, Long.toString(value));
        }

        ObjectBuilder putNull(String key) {
            return putRaw(key, "null");
        }

        ObjectBuilder putRaw(String key, String rawJson) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(string(key)).append(':').append(rawJson);
            return this;
        }

        @Override
        public String toString() {
            return sb.toString() + "}";
        }
    }
}
