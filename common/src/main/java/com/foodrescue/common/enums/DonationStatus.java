package com.foodrescue.common.enums;

public enum DonationStatus {
    AVAILABLE,
    PENDING_ASSIGNMENT,
    RESERVED,
    IN_TRANSIT,
    ON_HOLD,
    AWAITING_CONFIRMATION,
    DELIVERED,
    CANCELLED,
    EXPIRED,
    INCOMPLETE,
    BLOCKED,
    PERMANENTLY_CLOSED // this could be covered by the previous 4 Statuses
}
