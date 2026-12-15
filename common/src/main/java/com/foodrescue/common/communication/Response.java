package com.foodrescue.common.communication;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public final class Response implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID requestId;
    private final boolean success;
    private final Serializable payload;
    private final String error;

    private Response(UUID requestId, boolean success, Serializable payload, String error) {
        this.requestId = Objects.requireNonNull(requestId, "requestId");
        this.success = success;
        this.payload = payload;
        this.error = error;
    }

    public static Response success(UUID requestId, Serializable payload) {
        return new Response(requestId, true, payload, null);
    }

    public static Response failure(UUID requestId, String error) {
        return new Response(requestId, false, null, Objects.requireNonNull(error, "error"));
    }

    public UUID getRequestId() { return requestId; }
    public boolean isSuccess() { return success; }
    public Serializable getPayload() { return payload; }
    public String getError() { return error; }
}
