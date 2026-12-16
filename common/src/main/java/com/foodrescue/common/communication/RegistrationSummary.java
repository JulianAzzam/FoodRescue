package com.foodrescue.common.communication;

import com.foodrescue.common.Address;
import com.foodrescue.common.enums.UserRole;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

public final class RegistrationSummary implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID userId;
    private final String email;
    private final String name;
    private final String phoneNumber;
    private final Address address;
    private final UserRole role;
    private final LocalDateTime submittedAt;

    public RegistrationSummary(UUID userId, String email,
                               String name, String phoneNumber,
                               Address address, UserRole role,
                               LocalDateTime submittedAt) {
        this.userId = userId;
        this.email = email;
        this.name = name;
        this.phoneNumber = phoneNumber;
        this.address = address;
        this.role = role;
        this.submittedAt = submittedAt;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public String getName() {
        return name;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public Address getAddress() {
        return address;
    }

    public UserRole getRole() {
        return role;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }
}