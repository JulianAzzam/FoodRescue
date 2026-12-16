package com.foodrescue.common.communication;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public final class AuthenticatedPayload implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID sessionId;
    private final Serializable data;

    public AuthenticatedPayload(UUID sessionId, Serializable data) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.data = data;
    }

    public AuthenticatedPayload(UUID sessionId) {
        this(sessionId, null);
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public Serializable getData() {
        return data;
    }
}