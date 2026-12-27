import com.foodrescue.common.communication.CreateDonationRequest;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.DirectVolunteerAssignment;
import com.foodrescue.common.communication.RestaurantDeliveryOffer;
import com.foodrescue.common.enums.AssignmentMode;

import com.foodrescue.common.User;
import com.foodrescue.common.communication.AuthenticatedPayload;
import com.foodrescue.common.enums.UserRole;
import com.foodrescue.common.RegistrationForm;
import com.foodrescue.common.communication.LoginRequest;
import com.foodrescue.common.communication.LoginResponse;
import com.foodrescue.common.communication.RejectRegistrationRequest;
import com.foodrescue.common.communication.MenuItemData;
import com.foodrescue.common.MenuItem;
import java.util.ArrayList;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.logging.Level;

public class RequestDispatcher {
    private static final Logger LOGGER =
            Logger.getLogger(RequestDispatcher.class.getName());
    private final MenuController menus;
    private final DonationController donations;
    private final IncidentController incidents;
    private final SettingsController settings;
    private final AdminController admin;
    private final AuthenticationController authentication;

    public RequestDispatcher() {
        this(
                new MenuController(),
                new DonationController(),
                new IncidentController(),
                new SettingsController(),
                new AdminController(),
                new AuthenticationController()
        );
    }

    public RequestDispatcher(
            MenuController menus,
            DonationController donations,
            IncidentController incidents,
            SettingsController settings,
            AdminController admin) {

        this(
                menus,
                donations,
                incidents,
                settings,
                admin,
                new AuthenticationController()
        );
    }

    public RequestDispatcher(
            MenuController menus,
            DonationController donations,
            IncidentController incidents,
            SettingsController settings,
            AdminController admin,
            AuthenticationController authentication) {

        this.menus = Objects.requireNonNull(menus, "menus");
        this.donations = Objects.requireNonNull(donations, "donations");
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.admin = Objects.requireNonNull(admin, "admin");
        this.authentication = Objects.requireNonNull(
                authentication, "authentication"
        );
    }

    /** DEV-07 + DEV-08: lets the donation controller announce status changes. */
    public void connectNotifications(DonationEventNotifier notifier) {
        donations.connectNotifications(notifier);
    }

    void refreshDonationDeadlines() {
        donations.refreshActiveDonationDeadlines();
    }

    public Response dispatch(Request request) {
        Objects.requireNonNull(request, "request");
        try {
            if (request.getType() == null) {
                throw new IllegalArgumentException();
            }
            Object result = switch (request.getType()) {
                case PING -> {
                    requireNoPayload(request);
                    yield "PONG";
                }
                case GET_MENU -> menus.getMenu(requireId(request));
                case GET_MENU_ITEM -> menus.getMenuItem(requireId(request));
                case GET_DONATION_MENU, CREATE_DONATION, GET_DONATION, GET_DONATIONS,
                        GET_DELIVERY_WORKSPACE, REQUEST_DIRECT_RESERVATION, REQUEST_OPEN_RESERVATION,
                        CANCEL_DONATION_RESERVATION, ASSIGN_DIRECT_VOLUNTEER, ACCEPT_OPEN_ASSIGNMENT,
                        CONFIRM_DONATION_PICKUP, CONFIRM_DONATION_ARRIVAL, CONFIRM_DONATION_RECEIPT,
                        OFFER_RESTAURANT_DELIVERY, ACCEPT_RESTAURANT_DELIVERY, PUBLISH_FOR_VOLUNTEER_DELIVERY ->
                        dispatchDonation(request);
                case GET_INCIDENT -> incidents.getIncident(requireId(request));
                case GET_SETTINGS -> settings.getSettings(requireId(request));
                case GET_USERS -> {
                    requireNoPayload(request);
                    yield admin.getUsers();
                }
                // DEV-04: Authentication, Registration & Approval
                case REGISTER -> {
                    RegistrationForm form =
                            requirePayload(request, RegistrationForm.class);

                    yield authentication.register(form);
                }

                case LOGIN -> {
                    LoginRequest payload =
                            requirePayload(request, LoginRequest.class);

                    UUID sessionId = authentication.createSession(
                            payload.getEmail(),
                            payload.getPassword()
                    );

                    User user = authentication.getSessionUser(sessionId);

                    yield new LoginResponse(
                            sessionId,
                            user.getId(),
                            user.getName(),
                            Authorization.getUserRole(user)
                    );
                }

                case LOGOUT -> {
                    AuthenticatedPayload payload =
                            requireAuthenticatedPayload(request);

                    authentication.logout(payload.getSessionId());

                    yield null;
                }

                case GET_REGISTRATION_REQUESTS -> {
                    requireAdminPayload(request);

                    yield new ArrayList<>(admin.getRegistrationRequests());
                }

                case APPROVE_REGISTRATION -> {
                    AuthenticatedPayload payload = requireAdminPayload(request);

                    UUID userId = requireData(payload, UUID.class);

                    admin.approveRegistration(userId);

                    yield null;
                }

                case REJECT_REGISTRATION -> {
                    AuthenticatedPayload payload = requireAdminPayload(request);

                    RejectRegistrationRequest data =
                            requireData(payload, RejectRegistrationRequest.class);

                    admin.rejectRegistration(data.getUserId(), data.getReason());

                    yield null;
                }

                // DEV-05: Restaurant menu. The restaurant is the logged-in user,
                // so a restaurant can only ever see and change its own menu.
                case GET_MY_MENU -> {
                    User restaurant = requireRestaurant(request);
                    ArrayList<MenuItemData> items = new ArrayList<>();
                    for (MenuItem item : menus.getMenu(restaurant.getId()).getItems()) {
                        items.add(toData(item));
                    }
                    yield items;
                }

                case ADD_MENU_ITEM -> {
                    User restaurant = requireRestaurant(request);
                    MenuItemData data = requireData(
                            requirePayload(request, AuthenticatedPayload.class), MenuItemData.class);
                    yield toData(menus.addMenuItem(restaurant.getId(), toItem(data)));
                }

                case UPDATE_MENU_ITEM -> {
                    User restaurant = requireRestaurant(request);
                    MenuItemData data = requireData(
                            requirePayload(request, AuthenticatedPayload.class), MenuItemData.class);
                    yield toData(menus.updateMenuItem(restaurant.getId(), data.getId(), toItem(data)));
                }

                case REMOVE_MENU_ITEM -> {
                    User restaurant = requireRestaurant(request);
                    UUID itemId = requireData(
                            requirePayload(request, AuthenticatedPayload.class), UUID.class);
                    menus.removeMenuItem(restaurant.getId(), itemId);
                    yield null;
                }
                // Subscriptions need the client's OCSF connection, so FoodRescueServer handles them
                // before the dispatcher is called. Reaching here means they were misrouted.
                case SUBSCRIBE_NOTIFICATIONS, UNSUBSCRIBE_NOTIFICATIONS -> throw new IllegalArgumentException();
            };
            return Response.success(request.getRequestId(), toPayload(result));
        } catch (UnsupportedOperationException failure) {
            return Response.failure(
                    request.getRequestId(),
                    "Operation is not implemented."
            );

        } catch (IllegalArgumentException failure) {
            String message = failure.getMessage();

            return Response.failure(
                    request.getRequestId(),
                    message != null && !message.isBlank()
                            ? message
                            : "Invalid request payload."
            );

        } catch (SecurityException failure) {
            return Response.failure(
                    request.getRequestId(),
                    "You do not have permission to perform this operation."
            );

        } catch (RuntimeException failure) {
            LOGGER.log(
                    Level.SEVERE,
                    "Unexpected error while processing request "
                            + request.getRequestId(),
                    failure
            );
            return Response.failure(
                    request.getRequestId(),
                    "Request could not be completed."
            );
        }
    }

    private Object dispatchDonation(Request request) {
        var payload = requirePayload(request, AuthenticatedPayload.class);
        User user = authentication.getSessionUser(payload.getSessionId());
        UserRole role = Authorization.getUserRole(user);
        UUID actor = user.getId();
        switch (request.getType()) {
            case GET_DONATION_MENU, CREATE_DONATION, OFFER_RESTAURANT_DELIVERY, PUBLISH_FOR_VOLUNTEER_DELIVERY ->
                    Authorization.requireRole(user, UserRole.RESTAURANT);
            case GET_DONATIONS, GET_DONATION, REQUEST_DIRECT_RESERVATION, REQUEST_OPEN_RESERVATION,
                    CANCEL_DONATION_RESERVATION, ASSIGN_DIRECT_VOLUNTEER, CONFIRM_DONATION_RECEIPT,
                    ACCEPT_RESTAURANT_DELIVERY -> Authorization.requireRole(user, UserRole.ORGANIZATION);
            case ACCEPT_OPEN_ASSIGNMENT -> Authorization.requireRole(user, UserRole.VOLUNTEER);
            case CONFIRM_DONATION_PICKUP, CONFIRM_DONATION_ARRIVAL -> {
                if (role != UserRole.RESTAURANT && role != UserRole.VOLUNTEER) throw new SecurityException();
            }
            case GET_DELIVERY_WORKSPACE -> {
                return donations.workspace(user);
            }
            default -> throw new IllegalArgumentException();
        }

        return switch (request.getType()) {
            case GET_DONATION_MENU -> {
                requireDonationAccount(actor, requireData(payload, UUID.class));
                yield donations.getDonationMenu(actor);
            }
            case CREATE_DONATION -> {
                var draft = requireData(payload, CreateDonationRequest.class);
                requireDonationAccount(actor, draft.restaurantId());
                yield DonationMapper.details(donations.createDonation(DonationMapper.draft(draft)));
            }
            case GET_DONATION -> {
                var donation = donations.getDonation(requireData(payload, UUID.class));
                if (donation.getOrganizationId() != null) {
                    requireDonationAccount(actor, donation.getOrganizationId());
                }
                yield DonationMapper.details(donation);
            }
            case GET_DONATIONS -> {
                var search = requireData(payload, DonationSearch.class);
                requireDonationAccount(actor, search.organizationId());
                yield donations.discoverDonations(search);
            }
            case REQUEST_DIRECT_RESERVATION -> donations.claimDonation(requireData(payload, UUID.class),
                    actor, AssignmentMode.ORGANIZATION_VOLUNTEER).getStatus();
            case CANCEL_DONATION_RESERVATION -> donations.cancelDonation(
                    requireData(payload, UUID.class), actor).getStatus();
            case REQUEST_OPEN_RESERVATION -> donations.claimDonation(requireData(payload, UUID.class),
                    actor, AssignmentMode.OPEN_VOLUNTEER).getStatus();
            case ACCEPT_OPEN_ASSIGNMENT -> donations.acceptVolunteerAssignment(requireData(payload, UUID.class),
                    actor).getStatus();
            case CONFIRM_DONATION_PICKUP -> donations.confirmPickup(requireData(payload, UUID.class),
                    actor).getStatus();
            case CONFIRM_DONATION_ARRIVAL -> donations.confirmArrival(requireData(payload, UUID.class),
                    actor).getStatus();
            case CONFIRM_DONATION_RECEIPT -> donations.confirmReceipt(
                    requireData(payload, UUID.class), actor).getStatus();
            case OFFER_RESTAURANT_DELIVERY -> {
                var offer = requireData(payload, RestaurantDeliveryOffer.class);
                yield donations.requestRestaurantDelivery(offer.donationId(), actor, offer.organizationId()).getStatus();
            }
            case ACCEPT_RESTAURANT_DELIVERY -> donations.acceptRestaurantDelivery(
                    requireData(payload, UUID.class), actor).getStatus();
            case PUBLISH_FOR_VOLUNTEER_DELIVERY -> donations.publishForVolunteerDelivery(requireData(payload, UUID.class),
                    actor).getStatus();
            case ASSIGN_DIRECT_VOLUNTEER -> {
                var assignment = requireData(payload, DirectVolunteerAssignment.class);
                yield donations.assignVolunteer(assignment.donationId(), actor, assignment.volunteerId()).getStatus();
            }
            default -> throw new IllegalArgumentException();
        };
    }

    private static void requireDonationAccount(UUID actor, UUID accountId) {
        if (!actor.equals(accountId)) {
            throw new SecurityException();
        }
    }

    private static UUID requireId(Request request) {
        if (request.getPayload() instanceof UUID id) {
            return id;
        }
        throw new IllegalArgumentException();
    }

    private static void requireNoPayload(Request request) {
        if (request.getPayload() != null) {
            throw new IllegalArgumentException();
        }
    }

    private static Serializable toPayload(Object result) {
        if (result instanceof List<?> values) {
            ArrayList<Serializable> payload = new ArrayList<>();
            for (Object value : values) {
                payload.add(toPayload(value));
            }
            return payload;
        }
        if (result == null || result instanceof Serializable) {
            return (Serializable) result;
        }
        throw new IllegalStateException("Controller results need serializable communication data.");
    }

    private <T> T requirePayload(Request request, Class<T> type) {
        if (!type.isInstance(request.getPayload())) {
            throw new IllegalArgumentException("Invalid request payload.");
        }

        return type.cast(request.getPayload());
    }

    private AuthenticatedPayload requireAuthenticatedPayload(Request request) {
        AuthenticatedPayload payload =
                requirePayload(request, AuthenticatedPayload.class);

        authentication.getSessionUser(payload.getSessionId());

        return payload;
    }

    private AuthenticatedPayload requireAdminPayload(Request request) {
        AuthenticatedPayload payload =
                requirePayload(request, AuthenticatedPayload.class);

        User user = authentication.getSessionUser(payload.getSessionId());

        Authorization.requireRole(user, UserRole.ADMIN);

        return payload;
    }

    /** DEV-05: the session's user, who must be a restaurant. */
    private User requireRestaurant(Request request) {
        AuthenticatedPayload payload = requirePayload(request, AuthenticatedPayload.class);
        User user = authentication.getSessionUser(payload.getSessionId());
        Authorization.requireRole(user, UserRole.RESTAURANT);
        return user;
    }

    /** DEV-05: entity -> DTO, so it can travel over OCSF. */
    private static MenuItemData toData(MenuItem item) {
        return new MenuItemData(item.getId(), item.getName(), item.getCategory(),
                item.isKosher(), item.isHalal(), item.getAllergens(), item.getIngredients());
    }

    /** DEV-05: DTO -> entity, for MenuController. The id stays null for a new item. */
    private static MenuItem toItem(MenuItemData data) {
        return new MenuItem(data.getId(), data.getName(), data.isKosher(), data.isHalal(),
                data.getAllergens(), data.getIngredients(), data.getCategory());
    }

    private <T> T requireData(AuthenticatedPayload payload, Class<T> type) {
        if (!type.isInstance(payload.getData())) {
            throw new IllegalArgumentException("Invalid request payload.");
        }

        return type.cast(payload.getData());
    }
}
