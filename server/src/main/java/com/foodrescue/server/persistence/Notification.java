package com.foodrescue.server.persistence;

import jakarta.persistence.*;

import com.foodrescue.common.*;


import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.enums.NotificationType;

import java.util.UUID;

@Entity
@Table(name = "notifications")
public class Notification {
    protected Notification() { }

    @Id
    @Column(columnDefinition = "binary(16)")
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_user_id")
    private User to;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_user_id")
    private User from;
    @Column(name = "message_text")
    private String update;
    @Enumerated(EnumType.STRING)
    private DonationStatus stage;
    @Enumerated(EnumType.STRING)
    private NotificationType type;

    public Notification(UUID id, User to, User from, String update, DonationStatus stage, NotificationType type) {
        this.id = id;
        this.to = to;
        this.from = from;
        this.update = update;
        this.stage = stage;
        this.type = type;
    }

    @PrePersist
    protected void assignId() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public User getTo() { return to; }
    public void setTo(User to) { this.to = to; }
    public User getFrom() { return from; }
    public void setFrom(User from) { this.from = from; }
    public String getUpdate() { return update; }
    public void setUpdate(String update) { this.update = update; }
    public DonationStatus getStage() { return stage; }
    public void setStage(DonationStatus stage) { this.stage = stage; }
    public NotificationType getType() { return type; }
    public void setType(NotificationType type) { this.type = type; }
}
