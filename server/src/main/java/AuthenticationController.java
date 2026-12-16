import com.foodrescue.common.*;
import java.util.UUID;
import com.foodrescue.server.persistence.DatabaseAdapter;
import java.util.Locale;
import com.foodrescue.common.enums.AccountStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import com.foodrescue.common.communication.RegistrationResponse;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class AuthenticationController {
    private final DatabaseAdapter database;
    private final Map<UUID, User> sessions = new ConcurrentHashMap<>();

    public AuthenticationController() {
        this(null);
    }

    public AuthenticationController(DatabaseAdapter database) {
        this.database = database;
    }

    private DatabaseAdapter getDatabase() {
        return database != null
                ? database
                : DatabaseAdapter.getInstance();
    }

    public void logout(UUID sessionId) {
        if (sessionId == null || sessions.remove(sessionId) == null) {
            throw new IllegalArgumentException("Invalid session.");
        }
    }

    public boolean validateSession(UUID sessionId) {
        return sessionId != null && sessions.containsKey(sessionId);
    }

    public User login(String email, String password) {

        if (email == null || email.isBlank()
                || password == null || password.isBlank()) {
            throw new IllegalArgumentException(
                    "Email and password are required."
            );
        }

        User user = findUserByEmail(email);

        if (user == null || !PasswordHasher.verifyPassword(
                password, user.getPasswordHash())) {

            throw new IllegalArgumentException(
                    "Invalid email or password."
            );
        }

        switch (user.getAccountStatus()) {
            case IN_PROGRESS -> throw new IllegalArgumentException(
                    "Your account is awaiting administrator approval."
            );

            case REJECTED -> throw new IllegalArgumentException(
                    "Your registration has been rejected."
            );

            case BLOCKED -> throw new IllegalArgumentException(
                    "Your account has been blocked."
            );

            case ACCEPTED -> {
                return user;
            }

            default -> throw new IllegalArgumentException(
                    "Invalid account status."
            );
        }
    }

    public boolean validateCredentials(String email, String password) {

        if (email == null || email.isBlank()
                || password == null || password.isBlank()) {
            return false;
        }

        User user = findUserByEmail(email);

        return user != null && PasswordHasher.verifyPassword(
                password,
                user.getPasswordHash()
        );
    }

    public RegistrationResponse register(RegistrationForm form) {

        if (form == null || !form.validate()) {
            throw new IllegalArgumentException(
                    "Invalid registration information."
            );
        }

        if (findUserByEmail(form.getEmail()) != null) {
            throw new IllegalArgumentException(
                    "Email already registered."
            );
        }

        User user = createUser(form);

        persistUser(user, form);

        return new RegistrationResponse(
                user.getId(),
                user.getAccountStatus()
        );
    }

    private String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private User findUserByEmail(String email) {
        return getDatabase().execute(entityManager ->
                entityManager.createQuery(
                                "SELECT u FROM User u WHERE LOWER(u.email) = :email",
                                User.class
                        )
                        .setParameter("email", normalizeEmail(email))
                        .getResultList()
                        .stream()
                        .findFirst()
                        .orElse(null)
        );
    }

    private User createUser(RegistrationForm form) {
        UUID id = UUID.randomUUID();
        String email = normalizeEmail(form.getEmail());
        String passwordHash = PasswordHasher.hashPassword(form.getPassword());
        LocalDateTime now = LocalDateTime.now();

        return switch (form.getRequestedRole()) {
            case "RESTAURANT" -> new Restaurant(
                    id,
                    email,
                    passwordHash,
                    form.getName(),
                    now,
                    now,
                    form.getPhoneNumber(),
                    form.getAddress(),
                    AccountStatus.IN_PROGRESS,
                    null,
                    null
            );

            case "ORGANIZATION" -> new Organization(
                    id,
                    email,
                    passwordHash,
                    form.getName(),
                    now,
                    now,
                    form.getPhoneNumber(),
                    form.getAddress(),
                    AccountStatus.IN_PROGRESS,
                    null,
                    null,
                    OrganizationPreferences.unrestricted(),
                    UUID.randomUUID().toString(),
                    new ArrayList<>()
            );

            case "VOLUNTEER" -> new Volunteer(
                    id,
                    email,
                    passwordHash,
                    form.getName(),
                    now,
                    now,
                    form.getPhoneNumber(),
                    form.getAddress(),
                    AccountStatus.IN_PROGRESS,
                    null,
                    null
            );

            default -> throw new IllegalArgumentException(
                    "Invalid registration role."
            );
        };


    }

    private void persistUser(User user, RegistrationForm form) {

        getDatabase().execute(entityManager -> {

            if (user instanceof Volunteer volunteer) {

                String code = form.getOrganizationCode();

                if (code != null && !code.isBlank()) {

                    Organization organization = entityManager.createQuery(
                                    "SELECT o FROM Organization o WHERE o.code = :code",
                                    Organization.class
                            )
                            .setParameter("code", code.strip())
                            .getResultList()
                            .stream()
                            .findFirst()
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Invalid organization code."
                            ));

                    entityManager.persist(volunteer);
                    organization.getVolunteers().add(volunteer);

                    return null;
                }
            }

            entityManager.persist(user);

            return null;
        });
    }

    public UUID createSession(String email, String password) {
        User user = login(email, password);

        UUID sessionId = UUID.randomUUID();

        sessions.put(sessionId, user);

        return sessionId;
    }

    public User getSessionUser(UUID sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("Session ID is required.");
        }

        User user = sessions.get(sessionId);

        if (user == null) {
            throw new IllegalArgumentException("Invalid session.");
        }

        User current = getDatabase().read(User.class, user.getId());
        if (current == null || current.getAccountStatus() != AccountStatus.ACCEPTED) {
            sessions.remove(sessionId, user);
            throw new IllegalArgumentException("Invalid session.");
        }
        return current;
    }
}
