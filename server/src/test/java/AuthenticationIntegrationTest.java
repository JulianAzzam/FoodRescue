import com.foodrescue.common.*;
import com.foodrescue.common.communication.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.UserRole;
import com.foodrescue.server.persistence.DatabaseAdapter;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.*;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuthenticationIntegrationTest {

    private static DatabaseAdapter database;
    private static RequestDispatcher dispatcher;

    private static final String PASSWORD = "Rescue123";
    private static final String ADMIN_EMAIL = "admin@example.com";

    private static UUID adminSessionId;

    @BeforeAll
    static void setup() throws Exception {
        EntityManagerFactory factory =
                Persistence.createEntityManagerFactory(
                        "foodrescue",
                        Map.of(
                                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                                "jakarta.persistence.jdbc.url",
                                "jdbc:h2:mem:auth_integration_" + UUID.randomUUID()
                                        + ";NON_KEYWORDS=VALUE",
                                "jakarta.persistence.jdbc.user", "sa",
                                "jakarta.persistence.jdbc.password", "",
                                "hibernate.dialect",
                                "org.hibernate.dialect.H2Dialect",
                                "hibernate.hbm2ddl.auto", "create-drop"
                        )
                );

        var constructor = DatabaseAdapter.class
                .getDeclaredConstructor(EntityManagerFactory.class);

        constructor.setAccessible(true);
        database = constructor.newInstance(factory);

        dispatcher = new RequestDispatcher(
                new MenuController(),
                new DonationController(),
                new IncidentController(),
                new SettingsController(),
                new AdminController(database),
                new AuthenticationController(database)
        );

        createAdmin();

        Response response = send(
                RequestType.LOGIN,
                new LoginRequest(ADMIN_EMAIL, PASSWORD)
        );

        assertTrue(response.isSuccess(), response.getError());

        LoginResponse login = assertInstanceOf(
                LoginResponse.class,
                response.getPayload()
        );

        adminSessionId = login.getSessionId();
    }

    @AfterAll
    static void cleanup() {
        if (database != null) {
            database.close();
        }
    }

    private static void createAdmin() {
        LocalDateTime now = LocalDateTime.now();

        Admin admin = new Admin(
                UUID.randomUUID(),
                ADMIN_EMAIL,
                PasswordHasher.hashPassword(PASSWORD),
                "Test Administrator",
                now,
                now,
                "0501234567",
                createAddress(),
                AccountStatus.ACCEPTED
        );

        database.create(admin);
    }

    private static Address createAddress() {
        return new Address(
                "Test Street",
                "Haifa",
                "North",
                "1234567",
                "Israel"
        );
    }

    private static Response send(
            RequestType type, Serializable payload) {

        Request request = new Request(type, payload);

        Response response = dispatcher.dispatch(request);

        assertNotNull(response);
        assertEquals(request.getRequestId(), response.getRequestId());

        return response;
    }

    private RegistrationForm createForm(String role) {
        return new RegistrationForm(
                UUID.randomUUID() + "@example.com",
                PASSWORD,
                "Test User",
                "0501234567",
                createAddress(),
                role,
                null,
                LocalDateTime.now()
        );
    }

    @Test
    void completeAccountLifecycle() {
        RegistrationForm form = createForm("RESTAURANT");

        // Register
        Response registration = send(RequestType.REGISTER, form);

        assertTrue(registration.isSuccess(), registration.getError());

        RegistrationResponse registered = assertInstanceOf(
                RegistrationResponse.class,
                registration.getPayload()
        );

        UUID userId = registered.getUserId();

        assertEquals(AccountStatus.IN_PROGRESS, registered.getStatus());

        // Attempt login before approval
        Response pendingLogin = send(
                RequestType.LOGIN,
                new LoginRequest(form.getEmail(), PASSWORD)
        );

        assertFalse(pendingLogin.isSuccess());

        assertEquals(
                "Your account is awaiting administrator approval.",
                pendingLogin.getError()
        );

        // Retrieve pending registrations
        Response pendingResponse = send(
                RequestType.GET_REGISTRATION_REQUESTS,
                new AuthenticatedPayload(adminSessionId)
        );

        assertTrue(pendingResponse.isSuccess(), pendingResponse.getError());

        List<?> pending = assertInstanceOf(
                List.class,
                pendingResponse.getPayload()
        );

        assertTrue(pending.stream().anyMatch(item ->
                item instanceof RegistrationSummary summary
                        && summary.getUserId().equals(userId)
        ));

        // Approve registration
        Response approval = send(
                RequestType.APPROVE_REGISTRATION,
                new AuthenticatedPayload(adminSessionId, userId)
        );

        assertTrue(approval.isSuccess(), approval.getError());

        // Login after approval
        Response login = send(
                RequestType.LOGIN,
                new LoginRequest(form.getEmail(), PASSWORD)
        );

        assertTrue(login.isSuccess(), login.getError());

        LoginResponse loggedIn = assertInstanceOf(
                LoginResponse.class,
                login.getPayload()
        );

        assertEquals(userId, loggedIn.getUserId());
        assertEquals(UserRole.RESTAURANT, loggedIn.getRole());
        assertEquals(form.getName(), loggedIn.getName());
        assertNotNull(loggedIn.getSessionId());

        // Logout
        Response logout = send(
                RequestType.LOGOUT,
                new AuthenticatedPayload(loggedIn.getSessionId())
        );

        assertTrue(logout.isSuccess(), logout.getError());

        // Attempt to reuse the terminated session
        Response secondLogout = send(
                RequestType.LOGOUT,
                new AuthenticatedPayload(loggedIn.getSessionId())
        );

        assertFalse(secondLogout.isSuccess());
    }

    @Test
    void rejectedRegistrationCannotLogin() {
        RegistrationForm form = createForm("VOLUNTEER");

        Response registration = send(RequestType.REGISTER, form);

        assertTrue(registration.isSuccess(), registration.getError());

        RegistrationResponse registered = assertInstanceOf(
                RegistrationResponse.class,
                registration.getPayload()
        );

        Response rejection = send(
                RequestType.REJECT_REGISTRATION,
                new AuthenticatedPayload(
                        adminSessionId,
                        new RejectRegistrationRequest(
                                registered.getUserId(),
                                "Invalid registration details."
                        )
                )
        );

        assertTrue(rejection.isSuccess(), rejection.getError());

        Response login = send(
                RequestType.LOGIN,
                new LoginRequest(form.getEmail(), PASSWORD)
        );

        assertFalse(login.isSuccess());

        assertEquals(
                "Your registration has been rejected.",
                login.getError()
        );
    }

    @Test
    void duplicateRegistrationReturnsFailure() {
        RegistrationForm form = createForm("ORGANIZATION");

        Response first = send(RequestType.REGISTER, form);

        assertTrue(first.isSuccess(), first.getError());

        Response second = send(RequestType.REGISTER, form);

        assertFalse(second.isSuccess());

        assertEquals(
                "Email already registered.",
                second.getError()
        );
    }

    private UUID createAuthenticatedUser(String role) {
        RegistrationForm form = createForm(role);

        Response registration = send(RequestType.REGISTER, form);

        assertTrue(registration.isSuccess(), registration.getError());

        RegistrationResponse registered = assertInstanceOf(
                RegistrationResponse.class,
                registration.getPayload()
        );

        Response approval = send(
                RequestType.APPROVE_REGISTRATION,
                new AuthenticatedPayload(
                        adminSessionId,
                        registered.getUserId()
                )
        );

        assertTrue(approval.isSuccess(), approval.getError());

        Response login = send(
                RequestType.LOGIN,
                new LoginRequest(form.getEmail(), PASSWORD)
        );

        assertTrue(login.isSuccess(), login.getError());

        LoginResponse loggedIn = assertInstanceOf(
                LoginResponse.class,
                login.getPayload()
        );

        return loggedIn.getSessionId();
    }

    @Test
    void restaurantCannotViewPendingRegistrations() {
        UUID sessionId = createAuthenticatedUser("RESTAURANT");

        Response response = send(
                RequestType.GET_REGISTRATION_REQUESTS,
                new AuthenticatedPayload(sessionId)
        );

        assertFalse(response.isSuccess());

        assertEquals(
                "You do not have permission to perform this operation.",
                response.getError()
        );
    }

    @Test
    void organizationCannotApproveRegistration() {
        UUID sessionId = createAuthenticatedUser("ORGANIZATION");

        Response registration = send(
                RequestType.REGISTER,
                createForm("VOLUNTEER")
        );

        assertTrue(registration.isSuccess(), registration.getError());

        RegistrationResponse registered = assertInstanceOf(
                RegistrationResponse.class,
                registration.getPayload()
        );

        Response approval = send(
                RequestType.APPROVE_REGISTRATION,
                new AuthenticatedPayload(
                        sessionId,
                        registered.getUserId()
                )
        );

        assertFalse(approval.isSuccess());

        assertEquals(
                "You do not have permission to perform this operation.",
                approval.getError()
        );

        User user = database.read(
                User.class, registered.getUserId()
        );

        assertEquals(AccountStatus.IN_PROGRESS, user.getAccountStatus());
    }

    @Test
    void volunteerCannotRejectRegistration() {
        UUID sessionId = createAuthenticatedUser("VOLUNTEER");

        Response registration = send(
                RequestType.REGISTER,
                createForm("RESTAURANT")
        );

        assertTrue(registration.isSuccess(), registration.getError());

        RegistrationResponse registered = assertInstanceOf(
                RegistrationResponse.class,
                registration.getPayload()
        );

        Response rejection = send(
                RequestType.REJECT_REGISTRATION,
                new AuthenticatedPayload(
                        sessionId,
                        new RejectRegistrationRequest(
                                registered.getUserId(),
                                "Rejected."
                        )
                )
        );

        assertFalse(rejection.isSuccess());

        assertEquals(
                "You do not have permission to perform this operation.",
                rejection.getError()
        );

        User user = database.read(
                User.class, registered.getUserId()
        );

        assertEquals(AccountStatus.IN_PROGRESS, user.getAccountStatus());
    }

    @Test
    void loginWithInvalidPayloadIsRejected() {
        Response response = send(
                RequestType.LOGIN,
                "Invalid payload"
        );

        assertFalse(response.isSuccess());
        assertEquals("Invalid request payload.", response.getError());
    }

    @Test
    void registrationWithoutPayloadIsRejected() {
        Response response = send(
                RequestType.REGISTER,
                null
        );

        assertFalse(response.isSuccess());
        assertEquals("Invalid request payload.", response.getError());
    }

    @Test
    void unauthenticatedAdminRequestIsRejected() {
        Response response = send(
                RequestType.GET_REGISTRATION_REQUESTS,
                null
        );

        assertFalse(response.isSuccess());
    }

    @Test
    void invalidSessionIsRejected() {
        Response response = send(
                RequestType.GET_REGISTRATION_REQUESTS,
                new AuthenticatedPayload(UUID.randomUUID())
        );

        assertFalse(response.isSuccess());
        assertEquals("Invalid session.", response.getError());
    }

    @Test
    void approvalWithInvalidDataIsRejected() {
        Response response = send(
                RequestType.APPROVE_REGISTRATION,
                new AuthenticatedPayload(
                        adminSessionId,
                        "Not a UUID"
                )
        );

        assertFalse(response.isSuccess());
        assertEquals("Invalid request payload.", response.getError());
    }

    @Test
    void loggedOutAdminCannotPerformOperations() {
        Response login = send(
                RequestType.LOGIN,
                new LoginRequest(ADMIN_EMAIL, PASSWORD)
        );

        assertTrue(login.isSuccess(), login.getError());

        LoginResponse loggedIn = assertInstanceOf(
                LoginResponse.class,
                login.getPayload()
        );

        UUID sessionId = loggedIn.getSessionId();

        Response logout = send(
                RequestType.LOGOUT,
                new AuthenticatedPayload(sessionId)
        );

        assertTrue(logout.isSuccess(), logout.getError());

        Response pending = send(
                RequestType.GET_REGISTRATION_REQUESTS,
                new AuthenticatedPayload(sessionId)
        );

        assertFalse(pending.isSuccess());
        assertEquals("Invalid session.", pending.getError());
    }

    @Test
    void administratorSelfRegistrationIsRejected() {
        RegistrationForm form = createForm("ADMIN");

        Response response = send(
                RequestType.REGISTER,
                form
        );

        assertFalse(response.isSuccess());
    }
}