package com.foodrescue.client.views;

import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.communication.IncidentMessages.*;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.AuthenticatedPayload;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.enums.DonationStatus;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.foodrescue.common.communication.RequestType.*;
import static com.foodrescue.common.enums.DonationStatus.*;

public class IncidentView {
    @FXML private VBox workspace;
    @FXML private TabPane tabs;
    @FXML private HBox donationBar;
    @FXML private Label status, outgoingSummary, safetyReceipt;
    @FXML private TextField landmark, latitude, longitude, lookupId, problem;
    @FXML private ComboBox<DonationChoice> donation, cases;
    @FXML private ComboBox<PendingPickup> pickups;
    @FXML private Button delay;
    @FXML private TextArea breakdown, pickupInfo, progress, description, inspection, notes, history;
    @FXML private ListView<Offer> offers;
    @FXML private ComboBox<TransportDetails> incidents;
    @FXML private ComboBox<String> equipment;
    @FXML private ComboBox<Candidate> candidates;
    @FXML private ComboBox<Report> reports;
    @FXML private Button confirmOutgoing, confirmIncoming, accept, findCandidates, assign, publish;
    @FXML private Button reportTransport, withdraw;
    @FXML private Button review, resolve, block, unblock, closePermanently;

    private FoodRescueClient client;
    private Handover outgoing;
    private DonationReview inspected;
    private Report inspectedReport;
    private boolean busy;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss");

    @FXML public void initialize() {
        workspace.setDisable(true);
        donationBar.managedProperty().bind(donationBar.visibleProperty());
        display(donation, IncidentView::choice);
        display(cases, IncidentView::choice);
        display(pickups, p -> (p.landmark() == null || p.landmark().isBlank() ? "Pickup" : p.landmark())
                + " • " + shortId(p.donationId()));
        cases.valueProperty().addListener((obs, old, value) -> clearReview());
        delay.disableProperty().bind(reportTransport.disableProperty());
        donation.valueProperty().addListener((obs, old, value) -> {
            if (old != null && value != null && old.id().equals(value.id())) return;
            outgoing = null;
            reportTransport.setDisable(false);
            confirmOutgoing.setDisable(true);
            outgoingSummary.setText("Refresh to check the current handover before confirming.");
            incidents.getItems().clear();
            incidents.setValue(null);
            safetyReceipt.setText("Your latest submission will appear here.");
            breakdown.clear();
            landmark.clear();
            latitude.clear();
            longitude.clear();
            problem.clear();
            description.clear();
            equipment.setValue(null);
        });
        pickups.valueProperty().addListener((obs, old, value) -> {
            pickupInfo.clear();
            confirmIncoming.setDisable(true);
        });
        confirmOutgoing.setDisable(true);
        confirmIncoming.setDisable(true);
        offers.setPlaceholder(new Label("No offers loaded"));
        offers.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(Offer offer, boolean empty) {
                super.updateItem(offer, empty);
                setWrapText(true);
                setPrefWidth(Math.max(120, list.getWidth() - 30));
                setText(empty || offer == null ? null : offer.weightKg() + " kg  •  "
                        + (offer.needsColdChain() ? "Refrigerated" : "Standard")
                        + "\n" + food(offer.food()) + "\nPickup: " + place(offer.pickup())
                        + "\nDeliver to: " + place(offer.dropoff()) + (offer.beforePickup() ? "\nCollect by " : "\nDeliver by ") + time(offer.deadline()));
            }
        });
        accept.disableProperty().bind(offers.getSelectionModel().selectedItemProperty().isNull());
        display(incidents, d -> time(d.report().reportedAt()) + " • " + d.report().problemType()
                + (d.handover() == null ? "" : " / " + shortId(d.handover().id())
                + (d.handover().withdrawnAt() == null ? "" : " (withdrawn)")));
        display(candidates, c -> c.name() + "  •  " + shortId(c.id()));
        display(reports, r -> time(r.reportedAt()) + "  •  " + r.problemType() + "  •  " + shortId(r.id()));
        equipment.getItems().setAll("Refrigeration required", "No refrigeration required");
        equipment.valueProperty().addListener((obs, old, value) -> clearCandidates());
        assign.disableProperty().bind(candidates.valueProperty().isNull());
        incidents.valueProperty().addListener((obs, old, value) -> showProgress(value));
        reports.managedProperty().bind(reports.visibleProperty());
        cases.managedProperty().bind(cases.visibleProperty());
        cases.setVisible(false);
        reports.valueProperty().addListener((obs, old, value) -> clearReview());
        showProgress(null);
        clearReview();
    }

    private UUID sessionId;

    public void setClient(FoodRescueClient client, LoginResponse session) {
        sessionId = session.getSessionId();
        var all = java.util.List.copyOf(tabs.getTabs());
        var offersTab = all.get(1);
        var adminTab = all.get(4);
        switch (session.getRole()) {
            case VOLUNTEER -> tabs.getTabs().setAll(all.get(0), offersTab, all.get(3));
            case ORGANIZATION -> tabs.getTabs().setAll(all.get(2), all.get(3));
            case ADMIN -> tabs.getTabs().setAll(adminTab);
            default -> throw new IllegalArgumentException("Unsupported role");
        }
        tabs.getSelectionModel().selectFirst();
        var selected = tabs.getSelectionModel().selectedItemProperty();
        donationBar.visibleProperty().bind(selected.isNotEqualTo(offersTab).and(selected.isNotEqualTo(adminTab)));
        this.client = client;
        workspace.setDisable(false);
        message("Signed in as " + session.getName() + ".");
    }

    public void dispose() {
        client = null;
    }

    @FXML private void act(ActionEvent event) {
        if (busy || client == null) return;
        String action = ((Button) event.getSource()).getId();
        try {
            switch (action) {
                case "loadDonations" -> list(GET_INCIDENT_DONATIONS, null, DonationChoice.class, rows -> {
                    donation.getItems().setAll(rows);
                    donation.setValue(null);
                    if (rows.size() == 1) donation.getSelectionModel().selectFirst();
                    message(rows.isEmpty() ? "No associated donations." : "Choose a donation to continue.");
                });
                case "delay" -> send(REPORT_TRANSPORTATION_DELAY,
                        new TransportReport(donationId(), required(breakdown, "Describe the delay.")),
                        Report.class, r -> {
                            breakdown.clear();
                            message("Delay recorded. Continue delivery under the original deadline.");
                        });
                case "reportTransport" -> interrupt();
                case "withdraw" -> send(WITHDRAW_REPLACEMENT, incidents.getValue().handover().id(),
                        Handover.class, h -> loadTransport(false, "Assignment withdrawn. Choose a new replacement."));
                case "loadOutgoing" -> loadTransport(true, "Handover refreshed.");
                case "confirmOutgoing" -> confirm(outgoing.id(), true);
                case "loadOffers" -> loadOffers();
                case "accept" -> acceptOffer();
                case "myPickups" -> list(GET_MY_HANDOVERS, null, PendingPickup.class, rows -> {
                    pickups.setValue(null);
                    pickups.getItems().setAll(rows);
                    if (rows.size() == 1) pickups.getSelectionModel().selectFirst();
                    message(rows.isEmpty() ? "No pending pickups." : "Choose an assignment and load details.");
                });
                case "loadPickup" -> loadPickup("Pickup details loaded.");
                case "confirmIncoming" -> confirm(pickups.getValue().handoverId(), false);
                case "loadOrganization" -> loadTransport(false, "Transportation history refreshed.");
                case "findCandidates" -> findCandidates();
                case "assign" -> assign();
                case "publish" -> publish();
                case "submitSafety" -> submitSafety();
                case "loadReports" -> loadReports();
                case "activeCases" -> loadCases(CaseList.ACTIVE);
                case "blockedCases" -> loadCases(CaseList.BLOCKED);
                case "lookup" -> {
                    UUID target = id(lookupId, "donation");
                    resetSearch();
                    inspect(target, null, "Donation loaded.");
                }
                case "inspect" -> inspectSelected();
                case "review" -> decide(REVIEW_INCIDENT);
                case "resolve" -> decide(RESOLVE_INCIDENT);
                case "block" -> decide(BLOCK_DONATION);
                case "unblock" -> decide(UNBLOCK_DONATION);
                case "closePermanently" -> decide(PERMANENTLY_CLOSE_DONATION);
                default -> throw new IllegalArgumentException("Unknown action.");
            }
        } catch (IllegalArgumentException invalid) {
            error(invalid.getMessage());
        }
    }

    // sendToServer can block even though FoodRescueClient returns a future.
    private <T> void send(RequestType type, Serializable data, Class<T> result, Consumer<T> success) {
        if (busy || client == null) return;
        var connection = client;
        busy = true;
        workspace.setDisable(true);
        message("Contacting the server…");
        Request request = new Request(type, new AuthenticatedPayload(sessionId, data));
        CompletableFuture.supplyAsync(() -> connection.send(request)).thenCompose(Function.identity())
                .whenCompleteAsync((response, failure) -> {
                    if (client != connection) return;
                    busy = false;
                    workspace.setDisable(false);
                    if (failure != null || response == null) {
                        error("Connection interrupted. Refresh before retrying.");
                    } else if (!response.isSuccess()) {
                        error(response.getError());
                    } else if (!request.getRequestId().equals(response.getRequestId())
                            || !result.isInstance(response.getPayload())) {
                        error("Unexpected server response. Refresh to check the current state.");
                    } else {
                        success.accept(result.cast(response.getPayload()));
                    }
                }, Platform::runLater);
    }

    private <T> void list(RequestType type, Serializable data, Class<T> element, Consumer<List<T>> success) {
        send(type, data, List.class, values -> {
            List<?> rows = values;
            if (rows.stream().allMatch(element::isInstance)) {
                success.accept(rows.stream().map(element::cast).toList());
            } else {
                error("Unexpected list returned by the server.");
            }
        });
    }

    private void interrupt() {
        UUID id = donationId();
        String reason = required(breakdown, "Describe the interruption.");
        DonationChoice selected = donation.getValue();
        boolean before = selected.status() == RESERVED;
        Point point = before ? null : new Point(coordinate(latitude, 90), coordinate(longitude, 180),
                landmark.getText().strip(), null, null, null, null, null);
        send(REPORT_TRANSPORTATION_INCIDENT, new Interruption(id, selected.attemptId(), reason, point),
                Report.class, r -> {
                    breakdown.clear();
                    landmark.clear();
                    latitude.clear();
                    longitude.clear();
                    confirmOutgoing.setDisable(true);
                    if (before) {
                        reportTransport.setDisable(true);
                        outgoingSummary.setText("The organization can now reassign collection.");
                        message("Interruption reported. No physical transfer required.");
                    } else {
                        loadTransport(true, "Interruption reported. Pickup point saved.");
                    }
                });
    }

    private void loadTransport(boolean volunteer, String success) {
        UUID target = donationId();
        if (volunteer) {
            confirmOutgoing.setDisable(true);
            outgoingSummary.setText("");
        } else {
            incidents.getItems().clear();
            incidents.setValue(null);
        }
        list(GET_TRANSPORTATION_INCIDENTS, target, TransportDetails.class, rows -> {
            if (rows.isEmpty()) {
                if (volunteer) {
                    reportTransport.setDisable(false);
                }
                message("No transportation reports found for this donation.");
                return;
            }
            TransportDetails latest = rows.getFirst();
            if (latest.status() == ON_HOLD || latest.status() == RESERVED) {
                latest = rows.stream().filter(IncidentView::isCurrentAttempt).findFirst().orElse(latest);
            }
            updateChoice(latest.status(), latest.currentAttemptId());
            if (volunteer) {
                showOutgoing(isCurrentAttempt(latest) ? latest.handover() : null, latest.status());
                if (latest.report().type() == com.foodrescue.common.enums.IncidentType.TRANSPORTATION_DELAY) {
                    outgoingSummary.setText(latest.status() + " • Delay reported: " + latest.report().description());
                }
            } else {
                incidents.getItems().setAll(rows);
                incidents.setValue(latest);
            }
            message(success);
        });
    }

    private static boolean isCurrentAttempt(TransportDetails details) {
        return details != null && details.handover() != null
                && details.handover().id().equals(details.currentAttemptId());
    }

    private void updateChoice(DonationStatus state, UUID attemptId) {
        DonationChoice selected = donation.getValue();
        if (selected == null || (selected.status() == state && java.util.Objects.equals(selected.attemptId(), attemptId))) return;
        int index = donation.getItems().indexOf(selected);
        if (index >= 0) {
            DonationChoice updated = new DonationChoice(selected.id(), state, selected.food(), selected.pickup(), attemptId, selected.storage());
            donation.getItems().set(index, updated);
            donation.setValue(updated);
        }
    }

    private void showOutgoing(Handover h, DonationStatus state) {
        outgoing = h;
        reportTransport.setDisable(state != IN_TRANSIT && state != RESERVED);
        outgoingSummary.setText(state + "  •  " + handoverText(h));
        confirmOutgoing.setDisable(state != ON_HOLD || h == null || h.replacementId() == null
                || h.withdrawnAt() != null || h.outgoingConfirmedAt() != null);
    }

    private static String handoverText(Handover h) {
        if (h == null) return "No pickup point reported.";
        return (h.beforePickup() ? "Before pickup " : "Handover ") + h.id()
                + "\nOffered: " + time(h.offeredAt()) + "  Offer withdrawn: " + time(h.offerWithdrawnAt())
                + "\nAssigned: " + time(h.assignedAt())
                + (h.withdrawnAt() == null ? "" : "\nWithdrawn: " + time(h.withdrawnAt()) + " by " + h.withdrawnBy()) + "\nPickup: " + place(h.pickup())
                + "\nReplacement: " + (h.replacementId() != null ? h.replacementId()
                : h.offeredAt() != null ? "Open offer" : "Awaiting assignment")
                + "\nOutgoing confirmation: " + time(h.outgoingConfirmedAt())
                + "\nIncoming confirmation: " + time(h.replacementConfirmedAt());
    }

    private void loadOffers() {
        offers.getItems().clear();
        list(GET_REPLACEMENT_OFFERS, null, Offer.class, rows -> {
            offers.getItems().setAll(rows);
            message(rows.isEmpty() ? "No eligible offers available." : "Select an offer to accept it.");
        });
    }

    private void acceptOffer() {
        Offer offer = offers.getSelectionModel().getSelectedItem();
        if (offer == null) return;
        send(ACCEPT_REPLACEMENT, offer.handoverId(), Handover.class, h -> {
            offers.getItems().clear();
            if (h.beforePickup()) {
                message("Collection assigned. Refresh My donations to see the reservation.");
                return;
            }
            pickups.getItems().setAll(new PendingPickup(h.id(), h.donationId(), h.pickup().label(), false));
            pickups.getSelectionModel().selectFirst();
            loadPickup("Offer accepted. Check the pickup details before confirming.");
        });
    }

    private void loadPickup(String success) {
        PendingPickup pending = pickups.getValue();
        if (pending == null) throw new IllegalArgumentException("Select a pending assignment.");
        UUID target = pending.handoverId();
        confirmIncoming.setDisable(true);
        pickupInfo.clear();
        send(GET_HANDOVER_INFO, target, PickupDetails.class, p -> {
            pickupInfo.setText("Donation " + p.donationId() + "\nContact: " + p.outgoingName()
                    + "  " + p.outgoingPhone() + "\nPickup: " + place(p.pickup()) + "\nDeliver to: "
                    + place(p.dropoff()) + "\n" + p.weightKg() + " kg  •  "
                    + (p.needsColdChain() ? "Refrigerated" : "Standard")
                    + "\nTime left at refresh: " + p.remaining().toMinutes() + " min "
                    + p.remaining().toSecondsPart() + " sec");
            boolean confirmed = pending.confirmed();
            confirmIncoming.setDisable(confirmed);
            message(confirmed ? "Your confirmation was saved. Waiting for the other volunteer." : success);
        });
    }

    private void confirm(UUID target, boolean volunteer) {
        send(CONFIRM_HANDOVER, target, DonationStatus.class, state -> {
            String result = switch (state) {
                case ON_HOLD -> "Confirmation saved. Waiting for the other volunteer.";
                case IN_TRANSIT -> "Both confirmed. Responsibility transferred.";
                case INCOMPLETE -> "Delivery time exceeded. The donation is incomplete.";
                default -> "Donation status: " + state;
            };
            if (volunteer) {
                updateChoice(state, target);
                confirmOutgoing.setDisable(true);
                reportTransport.setDisable(state != IN_TRANSIT && state != RESERVED);
                outgoingSummary.setText(result);
            } else {
                PendingPickup p = pickups.getValue();
                if (state == ON_HOLD) {
                    pickups.getItems().setAll(new PendingPickup(target, p.donationId(), p.landmark(), true));
                    pickups.getSelectionModel().selectFirst();
                } else {
                    pickups.getItems().clear();
                }
                confirmIncoming.setDisable(true);
                if (state != ON_HOLD) pickupInfo.clear();
                pickupInfo.appendText("\n" + result);
            }
            message(result);
        });
    }

    private void clearCandidates() {
        candidates.getItems().clear();
        candidates.setValue(null);
    }

    private void showProgress(TransportDetails d) {
        clearCandidates();
        Handover h = d == null ? null : d.handover();
        boolean active = isCurrentAttempt(d) && h.withdrawnAt() == null
                && d.status() == (h.beforePickup() ? RESERVED : ON_HOLD)
                && (h.outgoingConfirmedAt() == null || h.replacementConfirmedAt() == null);
        withdraw.setDisable(!active || h.beforePickup() || h.replacementId() == null);
        boolean unavailable = !active || h.replacementId() != null;
        boolean offered = h != null && h.offeredAt() != null;
        publish.setDisable(unavailable || offered);
        findCandidates.setDisable(unavailable);
        var storage = donation.getValue() == null ? null : donation.getValue().storage();
        equipment.setDisable(unavailable || storage != null || h.needsColdChain() != null);
        if (storage != null) equipment.getSelectionModel().select(
                storage == com.foodrescue.common.enums.StorageRequirement.AMBIENT ? 1 : 0);
        if (h != null && h.needsColdChain() != null) equipment.getSelectionModel().select(Boolean.TRUE.equals(h.needsColdChain()) ? 0 : 1);
        assign.setText(offered && !unavailable ? "Replace open offer with direct assignment" : "Assign selected volunteer");
        progress.setText(d == null ? "" : d.status() + "\n" + d.report().description()
                + "\nOutgoing: " + d.report().reporterId()
                + (d.report().type() == com.foodrescue.common.enums.IncidentType.TRANSPORTATION_DELAY
                ? "\nDelay only. No handover requested." : "\n" + handoverText(h)));
    }

    private Requirements requirements() {
        if (equipment.getValue() == null) throw new IllegalArgumentException("Choose the refrigeration requirement.");
        return new Requirements(incidents.getValue().handover().id(),
                equipment.getSelectionModel().getSelectedIndex() == 0);
    }

    private void findCandidates() {
        clearCandidates();
        list(GET_SUITABLE_REPLACEMENTS, requirements(), Candidate.class, rows -> {
            candidates.getItems().setAll(rows);
            message(rows.isEmpty() ? "No suitable volunteers available." : "Select an eligible volunteer.");
        });
    }

    private void assign() {
        Requirements req = requirements();
        send(ASSIGN_REPLACEMENT, new Assignment(req.handoverId(), candidates.getValue().id(),
                req.needsColdChain()), Handover.class, h -> {
            loadTransport(false, h.beforePickup() ? "Collection reassigned. No handover needed."
                    : "Replacement assigned. Both volunteers must confirm.");
        });
    }

    private void publish() {
        list(OFFER_REPLACEMENT, requirements(), UUID.class, recipients ->
                loadTransport(false, recipients.isEmpty() ? "No eligible volunteers. No offer was opened."
                        : "Offer opened for " + recipients.size() + " eligible volunteers."));
    }

    private void submitSafety() {
        SafetyReport data = new SafetyReport(donationId(), required(problem, "Enter a problem type."),
                required(description, "Describe the food safety concern."));
        send(REPORT_FOOD_SAFETY_INCIDENT, data, Report.class, r -> {
            problem.clear();
            description.clear();
            safetyReceipt.setText("Reported " + time(r.reportedAt()) + "\n" + r.problemType() + "\nReport " + r.id());
            message("Safety report submitted for review.");
        });
    }

    private void clearReview() {
        inspected = null;
        inspection.clear();
        history.clear();
        notes.clear();
        for (Button b : List.of(review, resolve, block, unblock, closePermanently)) b.setDisable(true);
    }

    private void loadReports() {
        resetSearch();
        cases.setVisible(false);
        reports.setVisible(true);
        list(GET_FOOD_SAFETY_REPORTS, null, Report.class, rows -> {
            reports.getItems().setAll(rows);
            message(rows.isEmpty() ? "No safety reports found." : "Choose a report and inspect it.");
        });
    }

    private void resetSearch() {
        clearReview();
        reports.getItems().clear();
        reports.setValue(null);
        cases.getItems().clear();
        cases.setValue(null);
        lookupId.clear();
    }

    private void loadCases(CaseList filter) {
        resetSearch();
        reports.setVisible(false);
        cases.setVisible(true);
        list(GET_ADMIN_DONATIONS, filter, DonationChoice.class, rows -> {
            cases.getItems().setAll(rows);
            message(rows.isEmpty() ? "No matching donations." : "Select a donation and choose Inspect.");
        });
    }

    private void inspectSelected() {
        if (reports.getValue() != null) {
            inspect(reports.getValue().donationId(), reports.getValue().id(), "Report loaded.");
        } else if (cases.getValue() != null) {
            inspect(cases.getValue().id(), null, "Donation loaded.");
        } else {
            throw new IllegalArgumentException("Select a donation or report first.");
        }
    }

    private void inspect(UUID donationId, UUID selected, String success) {
        clearReview();
        send(GET_DONATION_REVIEW, donationId, DonationReview.class, d -> {
            inspected = d;
            inspectedReport = d.reports().stream().filter(r -> r.id().equals(selected)).findFirst().orElse(null);
            DonationChoice item = d.donation();
            var declared = d.declarations();
            StringBuilder summary = new StringBuilder(choice(item))
                    .append("\nStorage: ").append(displayValue(item.storage()))
                    .append("\nHandling: ").append(displayValue(declared.handling()))
                    .append("\nPackaging: ").append(displayValue(declared.packaging()))
                    .append("\nCondition: ").append(displayValue(declared.condition()))
                    .append("\nFreshness: ").append(displayValue(declared.freshness()));
            if (d.currentBlock() != null) {
                summary.append("\nBlock reason: ").append(d.currentBlock().reason());
            }
            summary.append("\nDonation: ").append(item.id()).append("\nRestaurant: ").append(displayValue(d.restaurantId()))
                    .append("\nOrganization: ").append(displayValue(d.organizationId())).append("\nVolunteer: ").append(displayValue(d.volunteerId()))
                    .append("\nPickup: ").append(time(item.pickup())).append("\nLatest pickup: ").append(time(d.latestPickupAt()))
                    .append("\nExpires: ").append(time(d.expiresAt())).append("\nDelivery deadline: ")
                    .append(time(item.pickup() == null || d.maxDeliveryDuration() == null ? null
                            : effectiveDeadline(item.pickup().plus(d.maxDeliveryDuration()), d.expiresAt())))
                    .append("\nTransporter confirmation: ").append(time(d.transporterConfirmedAt()))
                    .append("\nOrganization confirmation: ").append(time(d.organizationConfirmedAt()));
            for (Report r : d.reports()) {
                String entry = "\n\n" + time(r.reportedAt()) + " • " + r.problemType() + "\n" + r.description()
                        + "\nReporter: " + r.reporterId() + "\nReport: " + r.id();
                if (r == inspectedReport) summary.insert(0, "Selected report" + entry + "\n\n");
                else summary.append(entry);
            }
            inspection.setText(summary.toString());
            review.setDisable(inspectedReport == null);
            resolve.setDisable(inspectedReport == null);
            block.setDisable(switch (item.status()) {
                case AVAILABLE, PENDING_ASSIGNMENT, RESERVED, IN_TRANSIT, AWAITING_CONFIRMATION -> false;
                default -> true;
            });
            unblock.setDisable(d.currentBlock() == null);
            closePermanently.setDisable(d.currentBlock() == null);
            StringBuilder text = new StringBuilder();
            for (TransportDetails event : d.transportation()) {
                Report report = event.report();
                text.append(time(report.reportedAt())).append("  ").append(report.problemType())
                        .append("\nReport ").append(report.id()).append(" by ").append(report.reporterId())
                        .append("\n").append(report.description()).append("\n");
                if (event.handover() != null) text.append(handoverText(event.handover())).append("\n");
                text.append("\n");
            }
            for (Decision entry : d.history()) {
                text.append(time(entry.decidedAt())).append("  •  ").append(entry.action())
                        .append("  •  ").append(entry.previousStatus()).append(" → ")
                        .append(entry.resultingStatus()).append("\n").append(entry.reason())
                        .append("\nAdministrator ").append(entry.administratorId());
                if (entry.incidentId() != null) text.append("  •  Report ").append(entry.incidentId());
                text.append("\n\n");
            }
            history.setText(text.isEmpty() ? "No decisions recorded." : text.toString());
            history.positionCaret(0);
            message(success);
        });
    }

    private void decide(RequestType action) {
        String reason = required(notes, "Enter administrative notes or a reason first.");
        UUID target = inspected.donation().id();
        UUID reportId = inspectedReport == null ? null : inspectedReport.id();
        if (action == PERMANENTLY_CLOSE_DONATION) {
            ButtonType close = new ButtonType("Permanently close", ButtonBar.ButtonData.OK_DONE);
            Alert dialog = new Alert(Alert.AlertType.CONFIRMATION,
                    "This cannot be undone. The donation cannot be reopened or reassigned.\n\nReason: " + reason,
                    ButtonType.CANCEL, close);
            dialog.initOwner(workspace.getScene().getWindow());
            dialog.setTitle("Permanent closure");
            dialog.setHeaderText("Permanently close donation " + target + "?");
            ((Button) dialog.getDialogPane().lookupButton(close)).setDefaultButton(false);
            ((Button) dialog.getDialogPane().lookupButton(ButtonType.CANCEL)).setDefaultButton(true);
            if (dialog.showAndWait().orElse(ButtonType.CANCEL) != close || client == null) return;
        }
        if (action == REVIEW_INCIDENT || action == RESOLVE_INCIDENT) {
            send(action, new Explanation(reportId, reason), UUID.class,
                    id -> inspect(target, id, "Decision recorded."));
        } else {
            boolean directBlock = action == BLOCK_DONATION && reportId == null;
            Serializable data = action == BLOCK_DONATION ? new Explanation(directBlock ? target : reportId, reason)
                    : new BlockDecision(target, inspected.currentBlock().id(), reason);
            send(directBlock ? BLOCK_BY_DONATION : action, data, Decision.class, d -> {
                cases.getItems().clear();
                inspect(target, reportId, "Decision recorded. Donation status: " + d.resultingStatus());
            });
        }
    }

    private static String food(List<FoodLine> items) {
        return items.isEmpty() ? "No item details" : items.stream().map(i -> i.quantity() + " × " + i.name())
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static String choice(DonationChoice item) {
        return item.status() + " • " + food(item.food()) + " • " + shortId(item.id());
    }

    private UUID donationId() {
        if (donation.getValue() == null) throw new IllegalArgumentException("Load and select one of your donations.");
        return donation.getValue().id();
    }

    private static UUID id(TextField field, String name) {
        String value = field.getText().strip();
        try {
            UUID uuid = UUID.fromString(value);
            if (uuid.toString().equalsIgnoreCase(value)) return uuid;
        } catch (IllegalArgumentException ignored) {
            // Use the same hint for malformed and abbreviated UUIDs.
        }
        throw new IllegalArgumentException("Enter a valid " + name + " ID.");
    }

    private static String required(TextInputControl field, String hint) {
        if (field.getText().isBlank()) throw new IllegalArgumentException(hint);
        return field.getText().strip();
    }

    private static double coordinate(TextField input, int limit) {
        try {
            double value = Double.parseDouble(input.getText().strip());
            if (Double.isFinite(value) && Math.abs(value) <= limit) return value;
        } catch (NumberFormatException ignored) {
            // Include valid range in the feedback.
        }
        throw new IllegalArgumentException("Enter " + (limit == 90 ? "latitude" : "longitude")
                + " between −" + limit + " and " + limit + ".");
    }

    private static LocalDateTime effectiveDeadline(LocalDateTime deadline, LocalDateTime expiry) {
        return expiry != null && expiry.isBefore(deadline) ? expiry : deadline;
    }

    private static String displayValue(Object value) {
        return value == null || value.toString().isBlank() ? "Not provided" : value.toString();
    }

    private static String time(LocalDateTime value) {
        return value == null ? "—" : TIME.format(value);
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    private static String place(Point point) {
        if (point == null) return "Not provided";
        return java.util.stream.Stream.of(point.label(), point.street(), point.city(), point.region(),
                point.postcode(), point.country(), Double.isFinite(point.latitude()) && Double.isFinite(point.longitude())
                        ? point.latitude() + ", " + point.longitude() : null)
                .filter(value -> value != null && !value.isBlank()).collect(java.util.stream.Collectors.joining(", "));
    }

    private static <T> void display(ComboBox<T> box, Function<T, String> format) {
        box.setConverter(new StringConverter<>() {
            @Override public String toString(T value) { return value == null ? "" : format.apply(value); }
            @Override public T fromString(String value) { throw new UnsupportedOperationException(); }
        });
    }

    private void message(String text) {
        status.getStyleClass().remove("error");
        status.setText(text);
    }

    private void error(String text) {
        message(text);
        status.getStyleClass().add("error");
    }
}
