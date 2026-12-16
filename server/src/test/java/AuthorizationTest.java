import com.foodrescue.common.*;
import com.foodrescue.common.enums.UserRole;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthorizationTest {

    @Test
    void adminRoleIsIdentified() {
        assertEquals(
                UserRole.ADMIN,
                Authorization.getUserRole(createUser(Admin.class))
        );
    }

    @Test
    void restaurantRoleIsIdentified() {
        assertEquals(
                UserRole.RESTAURANT,
                Authorization.getUserRole(createUser(Restaurant.class))
        );
    }

    @Test
    void organizationRoleIsIdentified() {
        assertEquals(
                UserRole.ORGANIZATION,
                Authorization.getUserRole(createUser(Organization.class))
        );
    }

    @Test
    void volunteerRoleIsIdentified() {
        assertEquals(
                UserRole.VOLUNTEER,
                Authorization.getUserRole(createUser(Volunteer.class))
        );
    }

    @Test
    void adminHasAdminPermission() {
        assertDoesNotThrow(() ->
                Authorization.requireRole(createUser(Admin.class), UserRole.ADMIN)
        );
    }

    @Test
    void restaurantDoesNotHaveAdminPermission() {
        assertThrows(SecurityException.class, () ->
                Authorization.requireRole(createUser(Restaurant.class), UserRole.ADMIN)
        );
    }

    @Test
    void organizationDoesNotHaveAdminPermission() {
        assertThrows(SecurityException.class, () ->
                Authorization.requireRole(createUser(Organization.class), UserRole.ADMIN)
        );
    }

    @Test
    void volunteerDoesNotHaveAdminPermission() {
        assertThrows(SecurityException.class, () ->
                Authorization.requireRole(createUser(Volunteer.class), UserRole.ADMIN)
        );
    }

    @Test
    void unauthenticatedUserIsDenied() {
        assertThrows(SecurityException.class, () ->
                Authorization.requireRole(null, UserRole.ADMIN)
        );
    }

    @Test
    void restaurantHasRestaurantPermission() {
        assertDoesNotThrow(() ->
                Authorization.requireRole(
                        createUser(Restaurant.class), UserRole.RESTAURANT
                )
        );
    }

    private <T extends User> T createUser(Class<T> type) {
        try {
            var constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}


