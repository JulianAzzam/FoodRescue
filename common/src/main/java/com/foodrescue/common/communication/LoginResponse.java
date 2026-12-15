package com.foodrescue.common.communication;

import com.foodrescue.common.enums.UserRole;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

public final class LoginResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID sessionId;
    private final UUID userId;
    private final String name;
    private final UserRole role;

    public LoginResponse(UUID sessionId, UUID userId,
                         String name, UserRole role) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.name = name;
        this.role = role;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public UserRole getRole() {
        return role;
    }
}