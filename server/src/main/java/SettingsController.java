import com.foodrescue.common.*;
import java.util.UUID;

/** Settings aggregate is not yet defined in common; getSettings returns the current user model. */
public class SettingsController {
    public SettingsController() { }

    public User getSettings(UUID userId) { throw new UnsupportedOperationException(); }
    public User updateProfile(UUID userId, User profile) { throw new UnsupportedOperationException(); }
    public void updatePassword(UUID userId, String currentPassword, String newPassword) { throw new UnsupportedOperationException(); }
    public OrganizationPreferences updatePreferences(UUID organizationId, OrganizationPreferences preferences) { throw new UnsupportedOperationException(); }
    public Storage updateStorage(UUID organizationId, Storage storage) { throw new UnsupportedOperationException(); }
    public Vehicle updateVehicle(UUID volunteerId, Vehicle vehicle) { throw new UnsupportedOperationException(); }
}
