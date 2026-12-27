package com.foodrescue.common.communication;

import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.NotificationType;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A notification as it travels over OCSF from the server to a client.
 * The server-side Notification is a database entity; this is the light,
 * serializable copy that the client receives (pushed, without a request).
 * recipientId == null means a broadcast (for example a new donation for all organizations).
 */
public final class NotificationMessage implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final UUID recipientId;
    private final UUID senderId;
    private final NotificationType type;
    private final DonationStatus stage;
    private final String text;
    private final Instant createdAt;

    public NotificationMessage(UUID id, UUID recipientId, UUID senderId, NotificationType type,
                               DonationStatus stage, String text, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.recipientId = recipientId;
        this.senderId = senderId;
        this.type = Objects.requireNonNull(type, "type");
        this.stage = stage;
        this.text = text;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public UUID getId() { return id; }
    public UUID getRecipientId() { return recipientId; }
    public UUID getSenderId() { return senderId; }
    public NotificationType getType() { return type; }
    public DonationStatus getStage() { return stage; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isBroadcast() { return recipientId == null; }

    @Override
    public String toString() {
        return type + (stage == null ? "" : " [" + stage + "]") + (text == null ? "" : ": " + text);
    }
}
