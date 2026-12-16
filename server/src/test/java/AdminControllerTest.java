import com.foodrescue.common.*;
import com.foodrescue.common.communication.RegistrationSummary;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.server.persistence.DatabaseAdapter;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

import org.junit.jupiter.api.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AdminControllerTest {

    private static DatabaseAdapter database;
    private static AuthenticationController authentication;
    private static AdminController admin;

    @BeforeAll
    static void setup() throws Exception {
        EntityManagerFactory factory =
                Persistence.createEntityManagerFactory(
                        "foodrescue",
                        Map.of(
                                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                                "jakarta.persistence.jdbc.url",
                                "jdbc:h2:mem:admin_" + UUID.randomUUID()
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

        authentication = new AuthenticationController(database);
        admin = new AdminController(database);
    }

    @AfterAll
    static void cleanup() {
        if (database != null) {
            database.close();
        }
    }

    private UUID createPendingUser() {
        RegistrationForm form = new RegistrationForm(
                UUID.randomUUID() + "@example.com",
                "Rescue123",
                "Test User",
                "0501234567",
                new Address(
                        "Test Street",
                        "Haifa",
                        "North",
                        "1234567",
                        "Israel"
                ),
                "RESTAURANT",
                null,
                LocalDateTime.now()
        );

        return authentication.register(form).getUserId();
    }

    @Test
    void retrievePendingRegistrations() {
        UUID pendingId = createPendingUser();
        UUID acceptedId = createPendingUser();
        UUID rejectedId = createPendingUser();

        admin.approveRegistration(acceptedId);
        admin.rejectRegistration(rejectedId, "Invalid details.");

        List<RegistrationSummary> pending =
                admin.getRegistrationRequests();

        assertTrue(pending.stream()
                .anyMatch(user -> user.getUserId().equals(pendingId)));

        assertFalse(pending.stream()
                .anyMatch(user -> user.getUserId().equals(acceptedId)));

        assertFalse(pending.stream()
                .anyMatch(user -> user.getUserId().equals(rejectedId)));
    }

    @Test
    void approveRegistration() {
        UUID userId = createPendingUser();

        admin.approveRegistration(userId);

        User user = database.read(User.class, userId);

        assertEquals(AccountStatus.ACCEPTED, user.getAccountStatus());
    }

    @Test
    void rejectRegistration() {
        UUID userId = createPendingUser();

        admin.rejectRegistration(userId, "Invalid details.");

        User user = database.read(User.class, userId);

        assertEquals(AccountStatus.REJECTED, user.getAccountStatus());
    }

    @Test
    void approveNonexistentUserIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> admin.approveRegistration(UUID.randomUUID())
        );
    }

    @Test
    void approveAlreadyAcceptedUserIsRejected() {
        UUID userId = createPendingUser();

        admin.approveRegistration(userId);

        assertThrows(
                IllegalArgumentException.class,
                () -> admin.approveRegistration(userId)
        );
    }

    @Test
    void approveRejectedUserIsRejected() {
        UUID userId = createPendingUser();

        admin.rejectRegistration(userId, "Invalid details.");

        assertThrows(
                IllegalArgumentException.class,
                () -> admin.approveRegistration(userId)
        );
    }

    @Test
    void rejectAcceptedUserIsRejected() {
        UUID userId = createPendingUser();

        admin.approveRegistration(userId);

        assertThrows(
                IllegalArgumentException.class,
                () -> admin.rejectRegistration(userId, "Invalid details.")
        );
    }

    @Test
    void rejectWithoutReasonIsRejected() {
        UUID userId = createPendingUser();

        assertThrows(
                IllegalArgumentException.class,
                () -> admin.rejectRegistration(userId, "")
        );

        User user = database.read(User.class, userId);

        assertEquals(AccountStatus.IN_PROGRESS, user.getAccountStatus());
    }
}