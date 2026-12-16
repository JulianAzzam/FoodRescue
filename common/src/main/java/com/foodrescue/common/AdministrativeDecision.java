package com.foodrescue.common;

import com.foodrescue.common.enums.DonationStatus;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.UUID;

/** Append-only audit entry. The generated key orders decisions even at identical timestamps. */
@Entity
@Table(name = "administrative_decisions")
public class AdministrativeDecision {
    public enum Action { REVIEW, RESOLVE, BLOCK, UNBLOCK, PERMANENTLY_CLOSE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "binary(16)")
    private UUID donationId;
    // An administrator can initiate a safety block without a submitted report.
    @Column(columnDefinition = "binary(16)")
    private UUID incidentId;
    @Column(nullable = false, columnDefinition = "binary(16)")
    private UUID administratorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Action action;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DonationStatus previousStatus;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DonationStatus resultingStatus;

    @Lob
    @Column(nullable = false)
    private String reason;
    @Column(nullable = false)
    private LocalDateTime decidedAt;

    protected AdministrativeDecision() { }

    public AdministrativeDecision(UUID donationId, UUID incidentId, UUID administratorId,
                                  Action action, DonationStatus previousStatus,
                                  DonationStatus resultingStatus, String reason, LocalDateTime decidedAt) {
        this.donationId = donationId;
        this.incidentId = incidentId;
        this.administratorId = administratorId;
        this.action = action;
        this.previousStatus = previousStatus;
        this.resultingStatus = resultingStatus;
        this.reason = reason;
        this.decidedAt = decidedAt;
    }

    public Long getId() { return id; }
    public UUID getDonationId() { return donationId; }
    public UUID getIncidentId() { return incidentId; }
    public UUID getAdministratorId() { return administratorId; }
    public Action getAction() { return action; }
    public DonationStatus getPreviousStatus() { return previousStatus; }
    public DonationStatus getResultingStatus() { return resultingStatus; }
    public String getReason() { return reason; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
}
