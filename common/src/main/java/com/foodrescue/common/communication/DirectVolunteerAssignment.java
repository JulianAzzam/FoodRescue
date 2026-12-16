package com.foodrescue.common.communication;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public record DirectVolunteerAssignment(UUID donationId, UUID volunteerId) implements Serializable {
    public DirectVolunteerAssignment {
        Objects.requireNonNull(donationId);
        Objects.requireNonNull(volunteerId);
    }
}
