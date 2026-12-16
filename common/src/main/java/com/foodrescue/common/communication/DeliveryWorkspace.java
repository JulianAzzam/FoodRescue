package com.foodrescue.common.communication;

import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.enums.DonationStatus;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Active deliveries and assignment choices visible to the signed-in user. */
public record DeliveryWorkspace(List<Job> jobs, List<Contact> contacts) implements Serializable {
    public record Job(UUID id, DonationStatus status, AssignmentMode mode, LocalDateTime latestPickup,
                      String pickup, String destination, boolean arrived, boolean received) implements Serializable { }

    public record Contact(UUID id, String name) implements Serializable { }
}
