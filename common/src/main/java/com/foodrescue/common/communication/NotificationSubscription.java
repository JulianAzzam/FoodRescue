package com.foodrescue.common.communication;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * Payload of a SUBSCRIBE_NOTIFICATIONS request: "send me the notifications for this user".
 * TODO(DEV-01): once login exists, the server should take the user from the logged-in
 * session instead of trusting the id the client sends.
 */
public final class NotificationSubscription implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID userId;
    private final SubscriberRole role;

    public NotificationSubscription(UUID userId, SubscriberRole role) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.role = Objects.requireNonNull(role, "role");
    }

    public UUID getUserId() { return userId; }
    public SubscriberRole getRole() { return role; }
}
