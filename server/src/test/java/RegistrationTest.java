import com.foodrescue.common.*;
import com.foodrescue.common.communication.RegistrationResponse;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.server.persistence.DatabaseAdapter;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

import org.junit.jupiter.api.*;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RegistrationTest {

    private static DatabaseAdapter database;
    private static AuthenticationController authentication;

    @BeforeAll
    static void setup() throws Exception {
        EntityManagerFactory factory =
                Persistence.createEntityManagerFactory(
                        "foodrescue",
                        Map.of(
                                "jakarta.persistence.jdbc.driver", "org.h2.Driver",
                                "jakarta.persistence.jdbc.url",
                                "jdbc:h2:mem:registration_" + UUID.randomUUID()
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
    }

    @AfterAll
    static void cleanup() {
        if (database != null) {
            database.close();
        }
    }

    private RegistrationForm createForm(String role) {
        return new RegistrationForm(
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
                role,
                null,
                LocalDateTime.now()
        );
    }

    @Test
    void registerRestaurant() {
        RegistrationResponse response =
                authentication.register(createForm("RESTAURANT"));

        User user = database.read(User.class, response.getUserId());

        assertInstanceOf(Restaurant.class, user);
        assertEquals(AccountStatus.IN_PROGRESS, user.getAccountStatus());
        assertEquals(AccountStatus.IN_PROGRESS, response.getStatus());
    }

    @Test
    void registerOrganization() {
        RegistrationResponse response =
                authentication.register(createForm("ORGANIZATION"));

        User user = database.read(User.class, response.getUserId());

        Organization organization =
                assertInstanceOf(Organization.class, user);

        assertNotNull(organization.getCode());
        database.execute(entityManager -> {
            var preferences = entityManager.find(Organization.class, organization.getId()).getPreferences();
            assertTrue(preferences.getAcceptedCategories().isEmpty());
            assertTrue(preferences.getExcludedAllergens().isEmpty());
            assertFalse(preferences.isRequireKosher());
            assertFalse(preferences.isRequireHalal());
            assertEquals(0.0, preferences.getMaxPickupDistanceKm());
            assertTrue(preferences.getPreferredAssignmentModes().isEmpty());
            return null;
        });
    }

    @Test
    void registerVolunteer() {
        RegistrationResponse response =
                authentication.register(createForm("VOLUNTEER"));

        User user = database.read(User.class, response.getUserId());

        assertInstanceOf(Volunteer.class, user);
    }

    @Test
    void passwordIsStoredAsHash() {
        RegistrationForm form = createForm("RESTAURANT");

        RegistrationResponse response = authentication.register(form);

        User user = database.read(User.class, response.getUserId());

        assertNotEquals(form.getPassword(), user.getPasswordHash());

        assertTrue(PasswordHasher.verifyPassword(
                form.getPassword(),
                user.getPasswordHash()
        ));
    }

    @Test
    void duplicateEmailIsRejected() {
        RegistrationForm form = createForm("RESTAURANT");

        authentication.register(form);

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.register(form)
        );
    }

    @Test
    void invalidFormIsRejected() {
        RegistrationForm form = createForm("RESTAURANT");
        form.setEmail("invalid-email");

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.register(form)
        );
    }

    @Test
    void adminRegistrationIsRejected() {
        RegistrationForm form = createForm("ADMIN");

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.register(form)
        );
    }

    @Test
    void volunteerCanJoinOrganization() {
        RegistrationResponse organizationResponse =
                authentication.register(createForm("ORGANIZATION"));

        Organization organization = database.read(
                Organization.class,
                organizationResponse.getUserId()
        );

        RegistrationForm volunteerForm = createForm("VOLUNTEER");
        volunteerForm.setOrganizationCode(organization.getCode());

        RegistrationResponse volunteerResponse =
                authentication.register(volunteerForm);

        boolean associated = database.execute(entityManager -> {
            Organization stored = entityManager.find(
                    Organization.class,
                    organization.getId()
            );

            return stored.getVolunteers().stream()
                    .anyMatch(volunteer -> volunteer.getId()
                            .equals(volunteerResponse.getUserId()));
        });

        assertTrue(associated);
    }

    @Test
    void invalidOrganizationCodeIsRejected() {
        RegistrationForm form = createForm("VOLUNTEER");
        form.setOrganizationCode("INVALID_CODE");

        assertThrows(
                IllegalArgumentException.class,
                () -> authentication.register(form)
        );
    }
}
