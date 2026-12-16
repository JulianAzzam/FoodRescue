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

class LoginTest {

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
                                "jdbc:h2:mem:login_" + UUID.randomUUID()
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

    private User createUser(AccountStatus status) {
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

        switch (status) {
            case ACCEPTED -> admin.approveRegistration(userId);
            case REJECTED -> admin.rejectRegistration(
                    userId, "Invalid details."
            );
            case BLOCKED -> database.execute(entityManager -> {
                User user = entityManager.find(User.class, userId);
                user.setAccountStatus(AccountStatus.BLOCKED);
                return null;
            });
            case IN_PROGRESS -> {}
        }

        return database.read(User.class, userId);
    }

    @Test
    void acceptedUserCanLogin() {
        User user = createUser(AccountStatus.ACCEPTED);

        User authenticated = authentication.login(
                user.getEmail(), PASSWORD
        );

        assertEquals(user.getId(), authenticated.getId());
    }

    @Test
    void pendingUserCannotLogin() {
        User user = createUser(AccountStatus.IN_PROGRESS);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> authentication.login(user.getEmail(), PASSWORD)
        );

        assertEquals(
                "Your account is awaiting administrator approval.",
                exception.getMessage()
        );
    }

    @Test
    void rejectedUserCannotLogin() {
        User user = createUser(AccountStatus.REJECTED);

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.login(user.getEmail(), PASSWORD)
        );
    }

    @Test
    void blockedUserCannotLogin() {
        User user = createUser(AccountStatus.BLOCKED);

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.login(user.getEmail(), PASSWORD)
        );
    }

    @Test
    void incorrectPasswordIsRejected() {
        User user = createUser(AccountStatus.ACCEPTED);

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.login(
                        user.getEmail(), "WrongPassword"
                )
        );
    }

    @Test
    void nonexistentEmailIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.login(
                        "nonexistent@example.com", PASSWORD
                )
        );
    }

    @Test
    void missingCredentialsAreRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.login("", "")
        );
    }

    @Test
    void emailIsCaseInsensitive() {
        User user = createUser(AccountStatus.ACCEPTED);

        User authenticated = authentication.login(
                user.getEmail().toUpperCase(java.util.Locale.ROOT),
                PASSWORD
        );

        assertEquals(user.getId(), authenticated.getId());
    }

    @Test
    void validCredentialsAreRecognized() {
        User user = createUser(AccountStatus.ACCEPTED);

        assertTrue(authentication.validateCredentials(
                user.getEmail(), PASSWORD
        ));
    }

    @Test
    void invalidCredentialsAreRejected() {
        User user = createUser(AccountStatus.ACCEPTED);

        assertFalse(authentication.validateCredentials(
                user.getEmail(), "WrongPassword"
        ));
    }

    @Test
    void pendingUserCanHaveValidCredentials() {
        User user = createUser(AccountStatus.IN_PROGRESS);

        assertTrue(authentication.validateCredentials(
                user.getEmail(), PASSWORD
        ));
    }
}