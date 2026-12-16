package com.foodrescue.server.persistence;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class ServerConfiguration {
    private static final Map<String, String> BUNDLED_VALUES = loadBundledValues();

    private ServerConfiguration() { }

    public static String get(String name) {
        String value = System.getenv(name);
        return value != null ? value : BUNDLED_VALUES.get(name);
    }

    public static String getOrDefault(String name, String defaultValue) {
        String value = get(name);
        return value != null ? value : defaultValue;
    }

    private static Map<String, String> loadBundledValues() {
        Map<String, String> values = new HashMap<>();
        try (var stream = ServerConfiguration.class.getResourceAsStream("/.env")) {
            if (stream == null) return Map.of();
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.strip();
                    if (line.startsWith("\uFEFF")) line = line.substring(1).strip();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    if (line.startsWith("export ")) line = line.substring(7).strip();
                    int separator = line.indexOf('=');
                    if (separator < 1) {
                        throw new IllegalStateException("Bundled .env must contain KEY=VALUE entries.");
                    }
                    String name = line.substring(0, separator).strip();
                    String value = line.substring(separator + 1).strip();
                    if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                        throw new IllegalStateException("Bundled .env contains an invalid variable name.");
                    }
                    if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                            || (value.startsWith("'") && value.endsWith("'")))) {
                        value = value.substring(1, value.length() - 1);
                    }
                    values.put(name, value);
                }
            }
            return Map.copyOf(values);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not read bundled .env.", failure);
        }
    }
}
