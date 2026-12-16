package com.foodrescue.common;

import jakarta.persistence.*;

import com.foodrescue.common.enums.AccountStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

@Entity
@Table(name = "admins")
@DiscriminatorValue("ADMIN")
public class Admin extends User {
    protected Admin() { }

    public Admin(UUID id, String email, String passwordHash, String name, LocalDateTime createdAt, LocalDateTime updatedAt, String phoneNumber, Address address, AccountStatus accountStatus) {
        super(id, email, passwordHash, name, createdAt, updatedAt, phoneNumber, address, accountStatus);
    }

}
