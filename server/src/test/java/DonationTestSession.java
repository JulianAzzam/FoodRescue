import com.foodrescue.client.DonationClient;
import com.foodrescue.client.FoodRescueClient;
import com.foodrescue.common.communication.LoginRequest;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.RequestType;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class DonationTestSession {
    static final String PASSWORD = "Test-only-123!";
    static final String HASH = PasswordHasher.hashPassword(PASSWORD);

    static UUID login(FoodRescueClient connection, String email) throws Exception {
        var response = connection.send(new Request(RequestType.LOGIN, new LoginRequest(email, PASSWORD)))
                .get(5, TimeUnit.SECONDS);
        if (!response.isSuccess()) throw new AssertionError(response.getError());
        return ((LoginResponse) response.getPayload()).getSessionId();
    }

    static DonationClient client(FoodRescueClient connection, String email) throws Exception {
        return new DonationClient(connection, login(connection, email));
    }
}
