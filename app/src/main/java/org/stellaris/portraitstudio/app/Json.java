package org.stellaris.portraitstudio.app;

import java.util.Collection;
import java.util.Map;

/**
 * Минимальная сборка JSON: ответы у нас простые, а лишняя зависимость утянула бы за собой
 * половину модулей в jlink-образ.
 */
public final class Json {
    private final StringBuilder out = new StringBuilder();
    private boolean firstInScope = true;

    public static Json object() {
        Json json = new Json();
        json.out.append('{');
        return json;
    }

    public Json field(String name, String value) {
        separator();
        quote(name).out.append(':');
        if (value == null) {
            out.append("null");
        } else {
            quote(value);
        }
        return this;
    }

    public Json field(String name, long value) {
        separator();
        quote(name).out.append(':').append(value);
        return this;
    }

    public Json field(String name, boolean value) {
        separator();
        quote(name).out.append(':').append(value);
        return this;
    }

    /** Готовый фрагмент — объект или массив, собранный отдельно. */
    public Json raw(String name, String json) {
        separator();
        quote(name).out.append(':').append(json);
        return this;
    }

    public Json strings(String name, Collection<String> values) {
        return raw(name, arrayOfStrings(values));
    }

    public String end() {
        out.append('}');
        return out.toString();
    }

    public static String arrayOfStrings(Collection<String> values) {
        StringBuilder array = new StringBuilder("[");
        boolean first = true;
        for (String value : values) {
            if (!first) {
                array.append(',');
            }
            first = false;
            array.append(escaped(value));
        }
        return array.append(']').toString();
    }

    public static String array(Collection<String> jsonItems) {
        return "[" + String.join(",", jsonItems) + "]";
    }

    public static String escaped(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder escaped = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': escaped.append("\\\""); break;
                case '\\': escaped.append("\\\\"); break;
                case '\n': escaped.append("\\n"); break;
                case '\r': escaped.append("\\r"); break;
                case '\t': escaped.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) c));
                    } else {
                        escaped.append(c);
                    }
            }
        }
        return escaped.append('"').toString();
    }

    /** Разбор query-строки: параметры передаются только так, тела запросов нам не нужны. */
    public static Map<String, String> query(String rawQuery) {
        Map<String, String> params = new java.util.LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return params;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            params.put(decode(key), decode(value));
        }
        return params;
    }

    private static String decode(String value) {
        try {
            return java.net.URLDecoder.decode(value, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }

    private void separator() {
        if (!firstInScope) {
            out.append(',');
        }
        firstInScope = false;
    }

    private Json quote(String value) {
        out.append(escaped(value));
        return this;
    }
}
