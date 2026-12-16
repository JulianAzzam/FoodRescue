import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {

    @Test
    void passwordIsNotStoredAsPlainText() {
        String password = "Rescue123";
        String hash = PasswordHasher.hashPassword(password);

        assertNotEquals(password, hash);
    }

    @Test
    void correctPasswordIsAccepted() {
        String hash = PasswordHasher.hashPassword("Rescue123");

        assertTrue(
                PasswordHasher.verifyPassword("Rescue123", hash)
        );
    }

    @Test
    void incorrectPasswordIsRejected() {
        String hash = PasswordHasher.hashPassword("Rescue123");

        assertFalse(
                PasswordHasher.verifyPassword("WrongPassword", hash)
        );
    }
}