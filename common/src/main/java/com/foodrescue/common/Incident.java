package com.foodrescue.common;

import com.foodrescue.common.enums.IncidentType;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "incidents")
public class Incident {

    @Id
    @Column(columnDefinition = "binary(16)")
    private UUID id;

    @Column(name = "donation_id", nullable = false,
            columnDefinition = "binary(16)")
    private UUID donationId;

    @Column(name = "reporter_id", nullable = false,
            columnDefinition = "binary(16)")
    private UUID reporterId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentType type;

    @Column(nullable = false)
    private String problemType;

    @Lob
    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private LocalDateTime reportedAt;

    protected Incident() {
    }

    public Incident(UUID donationId, UUID reporterId,
                    IncidentType type, String problemType,
                    String description, LocalDateTime reportedAt) {

        this.id = UUID.randomUUID();
        this.donationId = Objects.requireNonNull(donationId);
        this.reporterId = Objects.requireNonNull(reporterId);
        this.type = Objects.requireNonNull(type);
        this.problemType = Objects.requireNonNull(problemType);
        this.description = Objects.requireNonNull(description);
        this.reportedAt = Objects.requireNonNull(reportedAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getDonationId() {
        return donationId;
    }

    public UUID getReporterId() {
        return reporterId;
    }

    public IncidentType getType() {
        return type;
    }

    public String getProblemType() {
        return problemType;
    }

    public String getDescription() {
        return description;
    }

    public LocalDateTime getReportedAt() {
        return reportedAt;
    }
}