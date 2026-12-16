package com.foodrescue.server.persistence;

import java.util.HashMap;
import java.util.Map;

public final class DatabaseConfiguration {
    private DatabaseConfiguration() { }

    public static Map<String, Object> fromEnvironment() {
        String host = required("DB_HOST");
        String port = required("DB_PORT");
        String database = required("DB_NAME");
        String username = required("DB_USERNAME");
        String password = required("DB_PASSWORD");
        if (!host.matches("[a-zA-Z0-9.-]+") || !database.matches("[a-zA-Z0-9_]+")) {
            throw new IllegalArgumentException("DB_HOST must be a hostname or IPv4 address; DB_NAME must contain letters, digits or underscores.");
        }
        int portNumber;
        try {
            portNumber = Integer.parseInt(port);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("DB_PORT must be an integer between 1 and 65535.");
        }
        if (portNumber < 1 || portNumber > 65535) {
            throw new IllegalArgumentException("DB_PORT must be between 1 and 65535.");
        }
        Map<String, Object> properties = new HashMap<>();
        properties.put("jakarta.persistence.jdbc.url",
                "jdbc:mysql://" + host + ":" + portNumber + "/" + database);
        properties.put("jakarta.persistence.jdbc.user", username);
        properties.put("jakarta.persistence.jdbc.password", password);
        return properties;
    }

    private static String required(String name) {
        String value = ServerConfiguration.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable is missing: " + name);
        }
        return value;
    }
}
