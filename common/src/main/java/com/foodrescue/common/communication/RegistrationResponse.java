package com.foodrescue.common.communication;

import com.foodrescue.common.enums.AccountStatus;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

public final class RegistrationResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID userId;
    private final AccountStatus status;

    public RegistrationResponse(UUID userId, AccountStatus status) {
        this.userId = userId;
        this.status = status;
    }

    public UUID getUserId() {
        return userId;
    }

    public AccountStatus getStatus() {
        return status;
    }
}