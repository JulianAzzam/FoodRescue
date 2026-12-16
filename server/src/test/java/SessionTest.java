import com.foodrescue.common.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.server.persistence.DatabaseAdapter;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

import org.junit.jupiter.api.*;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SessionTest {

    private static DatabaseAdapter database;
    private static AuthenticationController authentication;
    private static AdminController admin;

    private static final String PASSWORD = "Rescue123";

    @BeforeAll
    static void setup() throws Exception {
        EntityManagerFactory factory =
                Persistence.createEntityManagerFactory(
                        "foodrescue",
                        Map.of(
                                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                                "jakarta.persistence.jdbc.url",
                                "jdbc:h2:mem:session_" + UUID.randomUUID()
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

    private User createUser(boolean approved) {
        RegistrationForm form = new RegistrationForm(
                UUID.randomUUID() + "@example.com",
                PASSWORD,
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

        UUID userId = authentication.register(form).getUserId();

        if (approved) {
            admin.approveRegistration(userId);
        }

        return database.read(User.class, userId);
    }

    @Test
    void successfulLoginCreatesValidSession() {
        User user = createUser(true);

        UUID sessionId = authentication.createSession(
                user.getEmail(), PASSWORD
        );

        assertNotNull(sessionId);
        assertTrue(authentication.validateSession(sessionId));
    }

    @Test
    void sessionIdentifiesCorrectUser() {
        User user = createUser(true);

        UUID sessionId = authentication.createSession(
                user.getEmail(), PASSWORD
        );

        User sessionUser = authentication.getSessionUser(sessionId);

        assertEquals(user.getId(), sessionUser.getId());
    }

    @Test
    void unknownSessionIsInvalid() {
        assertFalse(authentication.validateSession(UUID.randomUUID()));
    }

    @Test
    void nullSessionIsInvalid() {
        assertFalse(authentication.validateSession(null));
    }

    @Test
    void invalidSessionCannotRetrieveUser() {
        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.getSessionUser(UUID.randomUUID())
        );
    }

    @Test
    void logoutInvalidatesSession() {
        User user = createUser(true);

        UUID sessionId = authentication.createSession(
                user.getEmail(), PASSWORD
        );

        authentication.logout(sessionId);

        assertFalse(authentication.validateSession(sessionId));

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.getSessionUser(sessionId)
        );
    }

    @Test
    void invalidSessionCannotLogout() {
        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.logout(UUID.randomUUID())
        );
    }

    @Test
    void incorrectPasswordCannotCreateSession() {
        User user = createUser(true);

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.createSession(
                        user.getEmail(), "WrongPassword"
                )
        );
    }

    @Test
    void pendingUserCannotCreateSession() {
        User user = createUser(false);

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.createSession(
                        user.getEmail(), PASSWORD
                )
        );
    }

    @Test
    void sessionsAreIndependent() {
        User firstUser = createUser(true);
        User secondUser = createUser(true);

        UUID firstSession = authentication.createSession(
                firstUser.getEmail(), PASSWORD
        );

        UUID secondSession = authentication.createSession(
                secondUser.getEmail(), PASSWORD
        );

        assertNotEquals(firstSession, secondSession);

        authentication.logout(firstSession);

        assertFalse(authentication.validateSession(firstSession));
        assertTrue(authentication.validateSession(secondSession));

        assertEquals(
                secondUser.getId(),
                authentication.getSessionUser(secondSession).getId()
        );
    }
}