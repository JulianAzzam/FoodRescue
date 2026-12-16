import com.foodrescue.common.*;
import com.foodrescue.common.communication.AuthenticatedPayload;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.DonationSummary;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.Response;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RequestDispatcherTest {
    @Test
    void routesRequestsToTheExistingControllers() {
        UUID id = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        AtomicReference<String> called = new AtomicReference<>();
        AtomicReference<UUID> received = new AtomicReference<>();
        RequestDispatcher dispatcher = new RequestDispatcher(
                new MenuController() {
                    @Override public Menu getMenu(UUID value) {
                        called.set("menu"); received.set(value); return null;
                    }
                    @Override public MenuItem getMenuItem(UUID value) {
                        called.set("item"); received.set(value); return null;
                    }
                },
                new DonationController() {
                    @Override public Donation getDonation(UUID value) {
                        called.set("donation"); received.set(value);
                        Donation donation = Donation.draft(UUID.randomUUID());
                        donation.setId(value);
                        return donation;
                    }
                    @Override public List<DonationSummary> discoverDonations(DonationSearch search) {
                        called.set("donations"); received.set(search.organizationId()); return List.of();
                    }
                },
                new IncidentController(),
                new SettingsController() {
                    @Override public User getSettings(UUID value) {
                        called.set("settings"); received.set(value); return null;
                    }
                },
                new AdminController() {
                    @Override public List<User> getUsers() {
                        called.set("users"); return List.of();
                    }
                }, new AuthenticationController() {
                    @Override public User getSessionUser(UUID token) {
                        assertEquals(session, token);
                        return new Organization(id, null, null, "Test", null, null, null, null,
                                null, null, null, null, null, List.of());
                    }
                });
        for (var route : java.util.Map.of(
                RequestType.GET_MENU, "menu", RequestType.GET_MENU_ITEM, "item",
                RequestType.GET_DONATION, "donation",
                RequestType.GET_SETTINGS, "settings").entrySet()) {
            Request request = new Request(route.getKey(), route.getKey() == RequestType.GET_DONATION
                    ? new AuthenticatedPayload(session, id) : id);
            Response response = dispatcher.dispatch(request);
            assertTrue(response.isSuccess());
            assertEquals(request.getRequestId(), response.getRequestId());
            assertEquals(route.getValue(), called.get());
            assertEquals(id, received.get());
        }
        Response users = dispatcher.dispatch(new Request(RequestType.GET_USERS, null));
        assertTrue(users.isSuccess());
        assertEquals(List.of(), users.getPayload());
        assertEquals("users", called.get());

        assertFalse(dispatcher.dispatch(new Request(RequestType.GET_DONATIONS, null)).isSuccess());
        var search = new DonationSearch(id, DonationSearch.Mode.MATCHING);
        received.set(null);
        Response donations = dispatcher.dispatch(new Request(RequestType.GET_DONATIONS,
                new AuthenticatedPayload(session, search)));
        assertTrue(donations.isSuccess());
        assertEquals(List.of(), donations.getPayload());
        assertEquals("donations", called.get());
        assertEquals(id, received.get());
    }

    @Test
    void rejectsNonSerializableDomainResults() {
        RequestDispatcher dispatcher = new RequestDispatcher(new MenuController() {
            @Override public Menu getMenu(UUID id) {
                return new Menu(new java.util.ArrayList<>(), false, false);
            }
        }, new DonationController(), new IncidentController(), new SettingsController(), new AdminController());
        Response response = dispatcher.dispatch(new Request(RequestType.GET_MENU, UUID.randomUUID()));
        assertFalse(response.isSuccess());
        assertNull(response.getPayload());
        assertEquals("Request could not be completed.", response.getError());
    }

    @Test
    void rejectsMissingMalformedAndImpersonatingIncidentPayloads() {
        RequestDispatcher dispatcher = new RequestDispatcher();
        var actor = new Admin(UUID.randomUUID(), "admin@test.com", "private", "Admin", null, null,
                null, null, com.foodrescue.common.enums.AccountStatus.ACCEPTED);
        for (RequestType type : java.util.EnumSet.range(RequestType.REPORT_TRANSPORTATION_INCIDENT,
                RequestType.GET_DECISION_HISTORY)) {
            Request malformed = new Request(type, "pretend actor");
            assertEquals("Authentication required.", dispatcher.dispatch(malformed).getError());
            assertEquals("Invalid request payload.", dispatcher.dispatch(malformed, actor).getError());
            if (!List.of(RequestType.GET_REPLACEMENT_OFFERS, RequestType.GET_FOOD_SAFETY_REPORTS,
                    RequestType.GET_MY_HANDOVERS, RequestType.GET_INCIDENT_DONATIONS).contains(type)) {
                assertEquals("Invalid request payload.", dispatcher.dispatch(new Request(type, null), actor).getError());
            }
        }
        actor.setAccountStatus(com.foodrescue.common.enums.AccountStatus.BLOCKED);
        assertEquals("Authentication required.", dispatcher.dispatch(
                new Request(RequestType.GET_FOOD_SAFETY_REPORTS, null), actor).getError());
    }

    @Test
    void validatesNoPayloadRequests() {
        Response response = new RequestDispatcher().dispatch(new Request(RequestType.PING, "unexpected"));
        assertFalse(response.isSuccess());
        assertEquals("Invalid request payload.", response.getError());
    }
}
