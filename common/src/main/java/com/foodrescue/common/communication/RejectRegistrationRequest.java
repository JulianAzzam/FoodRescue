package com.foodrescue.common.communication;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

public final class RejectRegistrationRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID userId;
    private final String reason;

    public RejectRegistrationRequest(UUID userId, String reason) {
        this.userId = userId;
        this.reason = reason;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getReason() {
        return reason;
    }
}