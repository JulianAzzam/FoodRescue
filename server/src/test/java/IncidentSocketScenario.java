import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.*;
import com.foodrescue.common.communication.*;
import com.foodrescue.common.communication.IncidentMessages.*;
import com.foodrescue.common.enums.DonationStatus;

import java.io.Serializable;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.foodrescue.common.communication.RequestType.*;
import static org.junit.jupiter.api.Assertions.*;

/** Runs inside DatabaseAdapterIntegrationTest's H2 lifecycle. Only the test server sets identities. */
public final class IncidentSocketScenario {
    private final AtomicReference<User> session = new AtomicReference<>();
    private FoodRescueClient client;

    public static void run(UUID donation, Volunteer driver, Organization owner, Volunteer next, Admin admin)
            throws Exception {
        new IncidentSocketScenario().exercise(donation, driver, owner, next, admin);
    }

    private Response send(User user, RequestType type, Serializable data) throws Exception {
        session.set(user);
        Request request = new Request(type, data);
        Response response = client.send(request).get(5, TimeUnit.SECONDS);
        assertEquals(request.getRequestId(), response.getRequestId());
        return response;
    }

    private Object ok(User user, RequestType type, Serializable data) throws Exception {
        Response response = send(user, type, data);
        assertTrue(response.isSuccess(), () -> type + " failed: " + response.getError());
        return response.getPayload();
    }

    private void exercise(UUID donation, Volunteer driver, Organization owner, Volunteer next, Admin admin)
            throws Exception {
        RequestDispatcher dispatcher = new RequestDispatcher() {
            @Override public Response dispatch(Request request) {
                return dispatch(request, session.get());
            }
        };
        try (var server = new FoodRescueServer("127.0.0.1", 0, dispatcher)) {
            server.listen();
            try (var connection = new FoodRescueClient("127.0.0.1", server.getPort())) {
                client = connection;
                client.connect();
                assertEquals(List.of(), ok(next, GET_INCIDENT_DONATIONS, null));
                assertEquals(donation, ((DonationChoice) ((List<?>) ok(driver, GET_INCIDENT_DONATIONS, null)).getFirst()).id());
                assertEquals("Access denied.", send(next, GET_ADMIN_DONATIONS, CaseList.ACTIVE).getError());
                assertEquals("Access denied.", send(owner, GET_DONATION_REVIEW, donation).getError());
                assertEquals("Access denied.", send(owner, BLOCK_BY_DONATION, new Explanation(donation, "hold")).getError());
                var independent = (Decision) ok(admin, BLOCK_BY_DONATION, new Explanation(donation, "Check"));
                assertNull(independent.incidentId());
                var blocked = (DonationReview) ok(admin, GET_DONATION_REVIEW, donation);
                assertTrue(blocked.reports().isEmpty());
                assertEquals(independent.id(), blocked.currentBlock().id());
                assertEquals(1, ((List<?>) ok(admin, GET_ADMIN_DONATIONS, CaseList.BLOCKED)).size());
                ok(admin, UNBLOCK_DONATION, new BlockDecision(donation, independent.id(), "Ready"));
                ok(driver, REPORT_TRANSPORTATION_DELAY, new TransportReport(donation, "Slow traffic"));
                var point = new Point(32, 35, "Station", "Main", "City", null, null, null);
                var breakdown = new Interruption(donation, null, "Breakdown", point);
                assertFalse(send(next, REPORT_TRANSPORTATION_INCIDENT, breakdown).isSuccess());
                Report report = (Report) ok(driver, REPORT_TRANSPORTATION_INCIDENT, breakdown);
                assertEquals(driver.getId(), report.reporterId());
                Handover h = ((TransportDetails) ((List<?>) ok(driver, GET_TRANSPORTATION_INCIDENTS,
                        donation)).getFirst()).handover();
                var details = (List<?>) ok(owner, GET_TRANSPORTATION_INCIDENTS, donation);
                Handover stored = ((TransportDetails) details.getFirst()).handover();
                assertEquals(h.id(), stored.id());
                assertEquals(report.id(), stored.incidentId());
                assertEquals(point, stored.pickup());
                // H2 persists timestamps at microsecond precision.
                assertTrue(java.time.Duration.between(h.createdAt(), stored.createdAt()).abs().toNanos() < 1000);
                var needs = new Requirements(h.id(), true);
                assertEquals(List.of(new Candidate(next.getId(), next.getName())),
                        ok(owner, GET_SUITABLE_REPLACEMENTS, needs));
                assertEquals(List.of(next.getId()), ok(owner, OFFER_REPLACEMENT, needs));
                List<?> offers = (List<?>) ok(next, GET_REPLACEMENT_OFFERS, null);
                Offer offer = (Offer) offers.getFirst();
                assertEquals(h.id(), offer.handoverId());
                assertEquals(point, offer.pickup());
                assertEquals(List.of(new FoodLine("Rice", 2)), offer.food());
                assertEquals(List.of(), ok(driver, GET_REPLACEMENT_OFFERS, null));
                ok(next, ACCEPT_REPLACEMENT, h.id());
                assertFalse(send(driver, GET_HANDOVER_INFO, h.id()).isSuccess());
                PickupDetails pickup = (PickupDetails) ok(next, GET_HANDOVER_INFO, h.id());
                assertEquals(driver.getPhoneNumber(), pickup.outgoingPhone());
                assertEquals(point, pickup.pickup());
                assertEquals(DonationStatus.ON_HOLD, ok(next, CONFIRM_HANDOVER, h.id()));
                assertEquals(DonationStatus.ON_HOLD, ok(next, CONFIRM_HANDOVER, h.id()));
                assertFalse(send(owner, CONFIRM_HANDOVER, h.id()).isSuccess());
                assertEquals(DonationStatus.IN_TRANSIT, ok(driver, CONFIRM_HANDOVER, h.id()));

                assertFalse(send(next, REPORT_TRANSPORTATION_INCIDENT, breakdown).isSuccess());
                ok(next, REPORT_TRANSPORTATION_INCIDENT, new Interruption(donation, h.id(), "Second", point));
                Handover second = ((TransportDetails) ((List<?>) ok(next, GET_TRANSPORTATION_INCIDENTS,
                        donation)).getFirst()).handover();
                DonationReview inspection = (DonationReview) ok(admin, GET_DONATION_REVIEW, donation);
                assertEquals(3, inspection.transportation().size());
                assertTrue(inspection.transportation().stream().anyMatch(t -> t.handover() != null
                        && t.handover().replacementConfirmedAt() != null));
                var direct = new Assignment(second.id(), driver.getId(), true);
                assertFalse(send(next, ASSIGN_REPLACEMENT, direct).isSuccess());
                assertEquals(driver.getId(), ((Handover) ok(owner, ASSIGN_REPLACEMENT, direct)).replacementId());

                var concern = new SafetyReport(donation, "Seal", "Broken packaging");
                Report safety = (Report) ok(owner, REPORT_FOOD_SAFETY_INCIDENT, concern);
                assertEquals("Access denied.", send(driver, GET_FOOD_SAFETY_REPORTS, null).getError());
                assertEquals(1, ((List<?>) ok(admin, GET_FOOD_SAFETY_REPORTS, null)).size());
                ReviewDetails review = (ReviewDetails) ok(admin, GET_FOOD_SAFETY_INCIDENT, safety.id());
                assertEquals(donation, review.report().donationId());
                assertEquals(DonationStatus.ON_HOLD, review.status());
                var note = new Explanation(safety.id(), "Inspect");
                ok(admin, REVIEW_INCIDENT, note);
                assertEquals("Access denied.", send(next, BLOCK_DONATION, note).getError());
                assertFalse(send(admin, BLOCK_DONATION, note).isSuccess());
                assertEquals(List.of(), ok(next, GET_MY_HANDOVERS, null));
                assertEquals(second.id(), ((PendingPickup) ((List<?>) ok(driver, GET_MY_HANDOVERS, null)).getFirst()).handoverId());
                ok(next, CONFIRM_HANDOVER, second.id());
                ok(driver, CONFIRM_HANDOVER, second.id());
                Decision first = (Decision) ok(admin, BLOCK_DONATION, note);
                assertEquals(DonationStatus.BLOCKED, first.resultingStatus());
                assertFalse(send(next, CONFIRM_HANDOVER, second.id()).isSuccess());
                assertEquals(DonationStatus.IN_TRANSIT, ((Decision) ok(admin, UNBLOCK_DONATION,
                        new BlockDecision(donation, first.id(), "Cleared"))).resultingStatus());
                Decision current = (Decision) ok(admin, BLOCK_DONATION, note);
                assertFalse(send(admin, PERMANENTLY_CLOSE_DONATION, new BlockDecision(donation, first.id(), "Stale")).isSuccess());
                ok(admin, PERMANENTLY_CLOSE_DONATION, new BlockDecision(donation, current.id(), "Contaminated"));
                ok(admin, RESOLVE_INCIDENT, new Explanation(safety.id(), "Closed"));
                List<?> decisions = (List<?>) ok(admin, GET_DECISION_HISTORY, donation);
                assertEquals(8, decisions.size());
                assertEquals(admin.getId(), ((Decision) decisions.getLast()).administratorId());
            }
        }
    }
}
