import com.foodrescue.common.Address;
import com.foodrescue.common.Admin;
import com.foodrescue.common.RegistrationForm;
import com.foodrescue.common.communication.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DEV-05 + DEV-04: a restaurant registers, is approved, logs in, and manages its own menu
 * through the same requests the menu screen sends (real controllers, H2 database).
 */
class MenuRequestIntegrationTest {

    private static final String PASSWORD = "Rescue123";
    private static final String ADMIN_EMAIL = "menu-admin@example.com";

    private static DatabaseAdapter database;
    private static RequestDispatcher dispatcher;
    private static UUID adminSession;

    @BeforeAll
    static void setup() throws Exception {
        EntityManagerFactory factory = Persistence.createEntityManagerFactory("foodrescue", Map.of(
                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                "jakarta.persistence.jdbc.url",
                "jdbc:h2:mem:menu_requests_" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE",
                "jakarta.persistence.jdbc.user", "sa",
                "jakarta.persistence.jdbc.password", "",
                "hibernate.dialect", "org.hibernate.dialect.H2Dialect",
                "hibernate.hbm2ddl.auto", "create-drop"));
        var constructor = DatabaseAdapter.class.getDeclaredConstructor(EntityManagerFactory.class);
        constructor.setAccessible(true);
        database = constructor.newInstance(factory);

        dispatcher = new RequestDispatcher(
                new MenuController(database),
                new DonationController(),
                new IncidentController(),
                new SettingsController(),
                new AdminController(database),
                new AuthenticationController(database));

        LocalDateTime now = LocalDateTime.now();
        database.create(new Admin(UUID.randomUUID(), ADMIN_EMAIL, PasswordHasher.hashPassword(PASSWORD),
                "Admin", now, now, "0501234567", address(), AccountStatus.ACCEPTED));
        adminSession = login(ADMIN_EMAIL).getSessionId();
    }

    @AfterAll
    static void cleanup() {
        if (database != null) {
            database.close();
        }
    }

    @Test
    void approvedRestaurantManagesItsMenu() {
        UUID session = approvedRestaurantSession();

        // A new restaurant starts with an empty menu
        assertEquals(List.of(), menu(session));

        // Add
        MenuItemData added = data(send(RequestType.ADD_MENU_ITEM, new AuthenticatedPayload(session,
                new MenuItemData(null, " Falafel ", "Vegan", true, true,
                        List.of("sesame"), List.of("chickpeas")))));
        assertNotNull(added.getId(), "the server gives the new item an id");
        assertEquals("Falafel", added.getName(), "the name is trimmed by MenuController");
        assertEquals(List.of(added.getId()), menu(session).stream().map(MenuItemData::getId).toList());

        // Update
        MenuItemData updated = data(send(RequestType.UPDATE_MENU_ITEM, new AuthenticatedPayload(session,
                new MenuItemData(added.getId(), "Falafel plate", "Vegan", true, false,
                        List.of(), List.of("chickpeas", "tahini")))));
        assertEquals(added.getId(), updated.getId());
        assertEquals("Falafel plate", menu(session).get(0).getName());
        assertFalse(menu(session).get(0).isHalal());

        // Remove
        assertTrue(send(RequestType.REMOVE_MENU_ITEM,
                new AuthenticatedPayload(session, added.getId())).isSuccess());
        assertEquals(List.of(), menu(session));
    }

    @Test
    void businessRuleErrorsReachTheScreen() {
        UUID session = approvedRestaurantSession();
        Serializable shawarma = new AuthenticatedPayload(session,
                new MenuItemData(null, "Shawarma", "Meat", false, true, List.of(), List.of()));
        assertTrue(send(RequestType.ADD_MENU_ITEM, shawarma).isSuccess());

        Response duplicate = send(RequestType.ADD_MENU_ITEM, shawarma);
        assertFalse(duplicate.isSuccess());
        assertEquals("The menu already has an item named Shawarma", duplicate.getError());
    }

    @Test
    void restaurantsOnlySeeTheirOwnMenu() {
        UUID first = approvedRestaurantSession();
        UUID second = approvedRestaurantSession();
        MenuItemData item = data(send(RequestType.ADD_MENU_ITEM, new AuthenticatedPayload(first,
                new MenuItemData(null, "Soup", "", false, false, List.of(), List.of()))));

        assertEquals(List.of(), menu(second));
        Response steal = send(RequestType.REMOVE_MENU_ITEM, new AuthenticatedPayload(second, item.getId()));
        assertFalse(steal.isSuccess());
        assertEquals(1, menu(first).size());
    }

    @Test
    void onlyLoggedInRestaurantsCanUseTheMenu() {
        Response admin = send(RequestType.GET_MY_MENU, new AuthenticatedPayload(adminSession));
        assertFalse(admin.isSuccess());
        assertEquals("You do not have permission to perform this operation.", admin.getError());

        Response stranger = send(RequestType.GET_MY_MENU, new AuthenticatedPayload(UUID.randomUUID()));
        assertFalse(stranger.isSuccess());

        Response noSession = send(RequestType.GET_MY_MENU, null);
        assertFalse(noSession.isSuccess());
    }

    // ---------- helpers ----------

    /** Registers a restaurant, approves it as the admin, logs it in, and returns its session id. */
    private static UUID approvedRestaurantSession() {
        String email = UUID.randomUUID() + "@restaurant.com";
        Response registration = send(RequestType.REGISTER, new RegistrationForm(email, PASSWORD,
                "Test Restaurant", "0501234567", address(), "RESTAURANT", null, LocalDateTime.now()));
        assertTrue(registration.isSuccess(), registration.getError());
        UUID userId = ((RegistrationResponse) registration.getPayload()).getUserId();

        Response approval = send(RequestType.APPROVE_REGISTRATION, new AuthenticatedPayload(adminSession, userId));
        assertTrue(approval.isSuccess(), approval.getError());
        return login(email).getSessionId();
    }

    private static LoginResponse login(String email) {
        Response response = send(RequestType.LOGIN, new LoginRequest(email, PASSWORD));
        assertTrue(response.isSuccess(), response.getError());
        return (LoginResponse) response.getPayload();
    }

    @SuppressWarnings("unchecked")
    private static List<MenuItemData> menu(UUID session) {
        return (List<MenuItemData>) send(RequestType.GET_MY_MENU, new AuthenticatedPayload(session)).getPayload();
    }

    private static MenuItemData data(Response response) {
        assertTrue(response.isSuccess(), response.getError());
        return (MenuItemData) response.getPayload();
    }

    /** Sends one request and checks the reply could really travel over OCSF (Serializable). */
    private static Response send(RequestType type, Serializable payload) {
        Request request = new Request(type, payload);
        Response response = dispatcher.dispatch(request);
        assertEquals(request.getRequestId(), response.getRequestId());
        try (ObjectOutputStream out = new ObjectOutputStream(new ByteArrayOutputStream())) {
            out.writeObject(response);
        } catch (IOException failure) {
            fail("The response cannot be sent over OCSF: " + failure);
        }
        return response;
    }

    private static Address address() {
        return new Address("Test Street", "Haifa", "North", "1234567", "Israel");
    }
}
