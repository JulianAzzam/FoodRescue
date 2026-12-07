import com.foodrescue.common.*;
import java.util.List;
import java.util.UUID;

public class AdminController {
    public AdminController() { }

    public List<User> getUsers() { throw new UnsupportedOperationException(); }
    public List<RegistrationForm> getRegistrationRequests() { throw new UnsupportedOperationException(); }
    public User approveRegistration(UUID requestId) { throw new UnsupportedOperationException(); }
    public void rejectRegistration(UUID requestId, String reason) { throw new UnsupportedOperationException(); }
    public void requestAdditionalInformation(UUID requestId, String message) { throw new UnsupportedOperationException(); }
    public List<Donation> getActiveDonations() { throw new UnsupportedOperationException(); }
}
