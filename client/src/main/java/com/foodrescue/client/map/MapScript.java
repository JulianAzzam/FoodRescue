package com.foodrescue.client.map;

import java.util.Locale;
import java.util.StringJoiner;

/**
 * Builds the JavaScript calls that MapService sends to map.html.
 * Every argument is encoded here, so a label typed by a user can never become code.
 */
final class MapScript {
    private MapScript() { }

    static boolean validCoordinates(double latitude, double longitude) {
        return Double.isFinite(latitude) && Double.isFinite(longitude)
                && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }

    static void requireCoordinates(double latitude, double longitude) {
        if (!validCoordinates(latitude, longitude)) {
            throw new IllegalArgumentException("Invalid coordinates: " + latitude + ", " + longitude);
        }
    }

    /** window.FoodRescueMap.name(arg1, arg2, ...) with each argument encoded as a JavaScript literal. */
    static String call(String function, Object... args) {
        StringJoiner joined = new StringJoiner(", ", "window.FoodRescueMap." + function + "(", ")");
        for (Object arg : args) joined.add(literal(arg));
        return joined.toString();
    }

    static String literal(Object value) {
        if (value == null) return "null";
        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (!Double.isFinite(d)) throw new IllegalArgumentException("Not a finite number");
            return number instanceof Integer || number instanceof Long
                    ? number.toString() : String.format(Locale.ROOT, "%.7f", d);
        }
        return string(value.toString());
    }

    /** A double-quoted JavaScript string; quotes, backslashes, line breaks and '<' are escaped. */
    static String string(String text) {
        StringBuilder out = new StringBuilder(text.length() + 2).append('"');
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c == '<' || c == '>' || c == '\u2028' || c == '\u2029') {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
