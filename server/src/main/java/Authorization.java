import com.foodrescue.common.*;
import com.foodrescue.common.enums.UserRole;

public final class Authorization {

    private Authorization() {}

    public static UserRole getUserRole(User user) {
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

    public static void requireRole(User user, UserRole requiredRole) {

        if (user == null || getUserRole(user) != requiredRole) {
            throw new SecurityException(
                    "You do not have permission to perform this operation."
            );
        }
    }
}