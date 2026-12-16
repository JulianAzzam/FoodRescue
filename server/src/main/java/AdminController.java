import com.foodrescue.common.*;
import java.util.List;
import java.util.UUID;
import com.foodrescue.common.communication.RegistrationSummary;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.UserRole;
import com.foodrescue.server.persistence.DatabaseAdapter;
import java.time.LocalDateTime;
import jakarta.persistence.EntityManager;

public class AdminController {
    private final DatabaseAdapter database;

    public AdminController() {
        this(null);
    }

    public AdminController(DatabaseAdapter database) {
        this.database = database;
    }

    private DatabaseAdapter getDatabase() {
        return database != null
                ? database
                : DatabaseAdapter.getInstance();
    }

    public List<User> getUsers() { throw new UnsupportedOperationException(); }
    public void requestAdditionalInformation(UUID requestId, String message) { throw new UnsupportedOperationException(); }
    public List<Donation> getActiveDonations() { throw new UnsupportedOperationException(); }

    public void rejectRegistration(UUID userId, String reason) {

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException(
                    "Rejection reason is required."
            );
        }

        getDatabase().execute(entityManager -> {
            User user = requirePendingUser(entityManager, userId);

            user.setAccountStatus(AccountStatus.REJECTED);
            user.setUpdatedAt(LocalDateTime.now());

            return null;
        });
    }

    public User approveRegistration(UUID userId) {
        return getDatabase().execute(entityManager -> {
            User user = requirePendingUser(entityManager, userId);

            user.setAccountStatus(AccountStatus.ACCEPTED);
            user.setUpdatedAt(LocalDateTime.now());

            return user;
        });
    }

    public List<RegistrationSummary> getRegistrationRequests() {

        return getDatabase().execute(entityManager -> {

            List<User> pendingUsers = entityManager.createQuery(
                            "SELECT u FROM User u WHERE u.accountStatus = :status",
                            User.class
                    )
                    .setParameter("status", AccountStatus.IN_PROGRESS)
                    .getResultList();

            return pendingUsers.stream()
                    .map(user -> new RegistrationSummary(
                            user.getId(),
                            user.getEmail(),
                            user.getName(),
                            user.getPhoneNumber(),
                            user.getAddress(),
                            getUserRole(user),
                            user.getCreatedAt()
                    ))
                    .toList();
        });
    }

    private UserRole getUserRole(User user) {
        return switch (user) {
            case Admin admin -> UserRole.ADMIN;
            case Restaurant restaurant -> UserRole.RESTAURANT;
            case Organization organization -> UserRole.ORGANIZATION;
            case Volunteer volunteer -> UserRole.VOLUNTEER;
            default -> throw new IllegalArgumentException(
                    "Unknown user role."
            );
        };
    }

    private User requirePendingUser(EntityManager entityManager, UUID userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID is required.");
        }

        User user = entityManager.find(User.class, userId);

        if (user == null) {
            throw new IllegalArgumentException("User not found.");
        }

        if (user.getAccountStatus() != AccountStatus.IN_PROGRESS) {
            throw new IllegalArgumentException(
                    "User is not pending approval."
            );
        }

        return user;
    }
}
