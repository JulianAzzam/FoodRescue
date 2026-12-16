package com.foodrescue.common;

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;
import java.io.Serial;
import java.io.Serializable;

public class RegistrationForm implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
    private String email;
    private String password;
    private String name;
    private String phoneNumber;
    private Address address;
    private String requestedRole;
    private String organizationCode;
    private LocalDateTime submittedAt;

    public RegistrationForm(String email, String password, String name, String phoneNumber, Address address, String requestedRole, String organizationCode, LocalDateTime submittedAt) {
        this.email = email;
        this.password = password;
        this.name = name;
        this.phoneNumber = phoneNumber;
        this.address = address;
        this.requestedRole = requestedRole;
        this.organizationCode = organizationCode;
        this.submittedAt = submittedAt;
    }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public Address getAddress() { return address; }
    public void setAddress(Address address) { this.address = address; }
    public String getRequestedRole() { return requestedRole; }
    public void setRequestedRole(String requestedRole) { this.requestedRole = requestedRole; }
    public String getOrganizationCode() { return organizationCode; }
    public void setOrganizationCode(String organizationCode) { this.organizationCode = organizationCode; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }
    public boolean validate() {
        if (email == null || email.isBlank() || !email.contains("@")) {
            return false;
        }

        if (password == null || password.isBlank()) {
            return false;
        }

        if (name == null || name.isBlank()) {
            return false;
        }

        if (phoneNumber == null || phoneNumber.isBlank()) {
            return false;
        }

        if (address == null) {
            return false;
        }

        if (requestedRole == null) {
            return false;
        }

        return switch (requestedRole) {
            case "RESTAURANT", "ORGANIZATION", "VOLUNTEER" -> true;
            default -> false;
        };
    }
}
