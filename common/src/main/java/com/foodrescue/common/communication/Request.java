package com.foodrescue.common.communication;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public final class Request implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID requestId;
    private final RequestType type;
    private final Serializable payload;

    public Request(RequestType type, Serializable payload) {
        this(UUID.randomUUID(), type, payload);
    }

    public Request(UUID requestId, RequestType type, Serializable payload) {
        this.requestId = Objects.requireNonNull(requestId, "requestId");
        this.type = Objects.requireNonNull(type, "type");
        this.payload = payload;
    }

    public UUID getRequestId() { return requestId; }
    public RequestType getType() { return type; }
    public Serializable getPayload() { return payload; }
}
