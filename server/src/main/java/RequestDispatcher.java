import com.foodrescue.common.communication.CreateDonationRequest;
import com.foodrescue.common.communication.DirectVolunteerAssignment;
import com.foodrescue.common.communication.RestaurantDeliveryOffer;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.IncidentMessages.*;
import com.foodrescue.common.enums.AccountStatus;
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

    public Response dispatch(Request request) {
        Objects.requireNonNull(request, "request");
        if (request.getType() == null) {
            return Response.failure(request.getRequestId(), "Invalid request payload.");
        }
        boolean sessionRoute = switch (request.getType()) {
            case PING, GET_MENU, GET_MENU_ITEM, GET_SETTINGS, GET_USERS,
                 GET_DONATION_MENU, CREATE_DONATION, GET_DONATION, GET_DONATIONS,
                 REGISTER, LOGIN, LOGOUT, GET_REGISTRATION_REQUESTS, APPROVE_REGISTRATION,
                 REJECT_REGISTRATION, GET_MY_MENU, ADD_MENU_ITEM, UPDATE_MENU_ITEM,
                 REMOVE_MENU_ITEM -> false;
            default -> true;
        };
        if (sessionRoute) {
            if (!(request.getPayload() instanceof AuthenticatedPayload payload)) {
                return Response.failure(request.getRequestId(), "Authentication required.");
            }
            try {
                User user = authentication.getSessionUser(payload.getSessionId());
                return dispatch(new Request(request.getRequestId(), request.getType(), payload.getData()), user);
            } catch (IllegalArgumentException | SecurityException invalidSession) {
                return Response.failure(request.getRequestId(), "Authentication required.");
            }
        }
        return route(request, null);
    }

    Response dispatch(Request request, User sessionUser) {
        if (sessionUser == null) {
            return Response.failure(request.getRequestId(), "Authentication required.");
        }
        return route(request, sessionUser);
    }

    private Response route(Request request, User sessionUser) {
        try {
            UUID actor = sessionUser == null ? null : sessionUser.getId();
            if (sessionUser != null && (actor == null || sessionUser.getAccountStatus() != AccountStatus.ACCEPTED)) {
                return Response.failure(request.getRequestId(), "Authentication required.");
            }
            Object result = switch (request.getType()) {
                case PING -> {
                    requireNoPayload(request);
                    yield "PONG";
                }
                case GET_MENU -> menus.getMenu(requireId(request));
                case GET_MENU_ITEM -> menus.getMenuItem(requireId(request));
                case GET_DONATION_MENU, CREATE_DONATION, GET_DONATION, GET_DONATIONS ->
                        dispatchDonation(request);
                case REQUEST_DIRECT_RESERVATION -> donations.claimDonation(requireId(request),
                        actorId(sessionUser, UserRole.ORGANIZATION), AssignmentMode.ORGANIZATION_VOLUNTEER).getStatus();
                case CANCEL_DONATION_RESERVATION -> donations.cancelDonation(
                        requireId(request), actorId(sessionUser, UserRole.ORGANIZATION)).getStatus();
                case REQUEST_OPEN_RESERVATION -> donations.claimDonation(requireId(request),
                        actorId(sessionUser, UserRole.ORGANIZATION), AssignmentMode.OPEN_VOLUNTEER).getStatus();
                case ACCEPT_OPEN_ASSIGNMENT -> donations.acceptVolunteerAssignment(requireId(request),
                        actorId(sessionUser, UserRole.VOLUNTEER)).getStatus();
                case CONFIRM_DONATION_PICKUP -> donations.confirmPickup(requireId(request),
                        transporterId(sessionUser)).getStatus();
                case CONFIRM_DONATION_ARRIVAL -> donations.confirmArrival(requireId(request),
                        transporterId(sessionUser)).getStatus();
                case CONFIRM_DONATION_RECEIPT -> donations.confirmReceipt(
                        requireId(request), actorId(sessionUser, UserRole.ORGANIZATION)).getStatus();
                case OFFER_RESTAURANT_DELIVERY -> {
                    UUID restaurant = actorId(sessionUser, UserRole.RESTAURANT);
                    if (!(request.getPayload() instanceof RestaurantDeliveryOffer offer)) {
                        throw new IllegalArgumentException();
                    }
                    yield donations.requestRestaurantDelivery(offer.donationId(), restaurant, offer.organizationId()).getStatus();
                }
                case ACCEPT_RESTAURANT_DELIVERY -> donations.acceptRestaurantDelivery(
                        requireId(request), actorId(sessionUser, UserRole.ORGANIZATION)).getStatus();
                case PUBLISH_FOR_VOLUNTEER_DELIVERY -> donations.publishForVolunteerDelivery(requireId(request),
                        actorId(sessionUser, UserRole.RESTAURANT)).getStatus();
                case ASSIGN_DIRECT_VOLUNTEER -> {
                    UUID owner = actorId(sessionUser, UserRole.ORGANIZATION);
                    if (!(request.getPayload() instanceof DirectVolunteerAssignment assignment)) {
                        throw new IllegalArgumentException();
                    }
                    yield donations.assignVolunteer(assignment.donationId(), owner, assignment.volunteerId()).getStatus();
                }
                case GET_INCIDENT -> IncidentMapper.details(incidents.getIncident(requireId(request), actor));
                case REPORT_TRANSPORTATION_INCIDENT -> {
                    var p = payload(request, Interruption.class);
                    yield IncidentMapper.report(incidents.reportTransportationIncident(
                            required(p.donationId()), actor, text(p.description()),
                            p.point() == null ? null : IncidentMapper.location(p.point()), p.expectedAttemptId()));
                }
                case REPORT_TRANSPORTATION_DELAY -> {
                    var p = payload(request, TransportReport.class);
                    yield IncidentMapper.report(incidents.reportDelay(required(p.donationId()), actor, text(p.description())));
                }
                case GET_INCIDENT_DONATIONS -> {
                    requireNoPayload(request);
                    yield incidents.myDonations(actor);
                }
                case GET_MY_HANDOVERS -> {
                    requireNoPayload(request);
                    yield incidents.pendingPickups(actor);
                }
                case GET_ADMIN_DONATIONS -> admin.adminDonations(actor, payload(request, CaseList.class));
                case GET_DONATION_REVIEW -> IncidentMapper.review(admin.inspectDonation(requireId(request), actor));
                case WITHDRAW_REPLACEMENT -> IncidentMapper.handover(
                        incidents.withdrawReplacement(requireId(request), actor));
                case GET_TRANSPORTATION_INCIDENTS -> incidents.transportationIncidents(requireId(request), actor)
                        .stream().map(IncidentMapper::transport).toList();
                case GET_SUITABLE_REPLACEMENTS, OFFER_REPLACEMENT -> {
                    var p = payload(request, Requirements.class);
                    UUID handover = required(p.handoverId());
                    yield request.getType() == RequestType.OFFER_REPLACEMENT
                            ? incidents.offerReplacement(handover, actor, p.needsColdChain())
                            : incidents.suitableReplacements(handover, actor, p.needsColdChain());
                }
                case ASSIGN_REPLACEMENT -> {
                    var p = payload(request, Assignment.class);
                    yield IncidentMapper.handover(incidents.assignReplacement(required(p.handoverId()), actor,
                            required(p.replacementId()), p.needsColdChain()));
                }
                case GET_REPLACEMENT_OFFERS -> {
                    requireNoPayload(request);
                    yield incidents.availableOffers(actor).stream().map(IncidentMapper::offer).toList();
                }
                case ACCEPT_REPLACEMENT -> IncidentMapper.handover(incidents.acceptReplacement(requireId(request), actor));
                case GET_HANDOVER_INFO -> IncidentMapper.pickup(incidents.getHandoverInfo(requireId(request), actor));
                case CONFIRM_HANDOVER -> incidents.confirmHandover(requireId(request), actor);
                case REPORT_FOOD_SAFETY_INCIDENT -> {
                    var p = payload(request, SafetyReport.class);
                    yield IncidentMapper.report(incidents.reportFoodSafetyIncident(required(p.donationId()),
                            actor, text(p.problemType()), text(p.description())));
                }
                case GET_FOOD_SAFETY_INCIDENT -> IncidentMapper.details(incidents.getIncident(requireId(request), actor));
                case GET_FOOD_SAFETY_REPORTS -> {
                    requireNoPayload(request);
                    yield incidents.getIncidents(actor).stream().map(IncidentMapper::report).toList();
                }
                case REVIEW_INCIDENT, RESOLVE_INCIDENT -> {
                    var p = payload(request, Explanation.class);
                    if (request.getType() == RequestType.REVIEW_INCIDENT) {
                        incidents.reviewIncident(required(p.targetId()), actor, text(p.reason()));
                    } else {
                        incidents.resolveIncident(required(p.targetId()), actor, text(p.reason()));
                    }
                    yield p.targetId();
                }
                case BLOCK_DONATION, BLOCK_BY_DONATION -> {
                    var p = payload(request, Explanation.class);
                    UUID target = required(p.targetId());
                    String reason = text(p.reason());
                    yield IncidentMapper.decision(request.getType() == RequestType.BLOCK_DONATION
                            ? admin.blockDonation(target, actor, reason) : admin.blockByDonation(target, actor, reason));
                }
                case UNBLOCK_DONATION, PERMANENTLY_CLOSE_DONATION -> {
                    var p = payload(request, BlockDecision.class);
                    if (p.blockId() <= 0) throw new IllegalArgumentException();
                    UUID target = required(p.donationId());
                    String reason = text(p.reason());
                    yield IncidentMapper.decision(request.getType() == RequestType.UNBLOCK_DONATION
                            ? admin.unblockDonation(target, actor, p.blockId(), reason)
                            : admin.permanentlyCloseDonation(target, actor, p.blockId(), reason));
                }
                case GET_DECISION_HISTORY -> admin.getDecisionHistory(requireId(request), actor)
                        .stream().map(IncidentMapper::decision).toList();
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
            };
            try {
                return Response.success(request.getRequestId(), toPayload(result));
            } catch (IllegalStateException unsupportedResult) {
                return Response.failure(request.getRequestId(), "Request could not be completed.");
            }
        } catch (SecurityException failure) {
            return Response.failure(request.getRequestId(), sessionUser == null
                    ? "You do not have permission to perform this operation." : "Access denied.");
        } catch (UnsupportedOperationException failure) {
            return Response.failure(
                    request.getRequestId(),
                    "Operation is not implemented."
            );

        } catch (IllegalArgumentException failure) {
            if (sessionUser != null) {
                return Response.failure(request.getRequestId(), "Invalid request payload.");
            }
            String message = failure.getMessage();

            return Response.failure(
                    request.getRequestId(),
                    message != null && !message.isBlank()
                            ? message
                            : "Invalid request payload."
            );
        } catch (IllegalStateException failure) {
            return Response.failure(request.getRequestId(),
                    "Operation unavailable. Refresh to check for a changed decision, assignment or deadline.");
        } catch (RuntimeException failure) {
            LOGGER.log(
                    Level.SEVERE,
                    "Unexpected error while processing request "
                            + request.getRequestId(),
                    failure
            );
            failure.printStackTrace();
            return Response.failure(
                    request.getRequestId(),
                    "Request could not be completed."
            );
        }
    }

    private static UUID actorId(User user, UserRole role) {
        Authorization.requireRole(user, role);
        return user.getId();
    }

    private static UUID transporterId(User user) {
        return Authorization.getUserRole(user) == UserRole.RESTAURANT
                ? user.getId() : actorId(user, UserRole.VOLUNTEER);
    }

    MessagePublisher publisher() { return incidents.publisher(); }

    boolean activeSession(UUID token) { return authentication.validateSession(token); }

    void refreshDeadlines() {
        donations.refreshActiveDonationDeadlines();
    }

    private Object dispatchDonation(Request request) {
        var payload = requirePayload(request, AuthenticatedPayload.class);
        User user = authentication.getSessionUser(payload.getSessionId());
        UUID actor = user.getId();
        return switch (request.getType()) {
            case GET_DONATION_MENU -> {
                Authorization.requireRole(user, UserRole.RESTAURANT);
                requireDonationAccount(actor, requireData(payload, UUID.class));
                yield donations.getDonationMenu(actor);
            }
            case CREATE_DONATION -> {
                Authorization.requireRole(user, UserRole.RESTAURANT);
                var draft = requireData(payload, CreateDonationRequest.class);
                requireDonationAccount(actor, draft.restaurantId());
                yield DonationMapper.details(donations.createDonation(DonationMapper.draft(draft)));
            }
            case GET_DONATION -> {
                Authorization.requireRole(user, UserRole.ORGANIZATION);
                var donation = donations.getDonation(requireData(payload, UUID.class));
                if (donation.getOrganizationId() != null) {
                    requireDonationAccount(actor, donation.getOrganizationId());
                }
                yield DonationMapper.details(donation);
            }
            case GET_DONATIONS -> {
                Authorization.requireRole(user, UserRole.ORGANIZATION);
                var search = requireData(payload, DonationSearch.class);
                requireDonationAccount(actor, search.organizationId());
                yield donations.discoverDonations(search);
            }
            default -> throw new IllegalArgumentException();
        };
    }

    private static void requireDonationAccount(UUID actor, UUID accountId) {
        if (!actor.equals(accountId)) {
            throw new SecurityException();
        }
    }

    private static <T> T payload(Request request, Class<T> type) {
        if (!type.isInstance(request.getPayload())) {
            throw new IllegalArgumentException();
        }
        return type.cast(request.getPayload());
    }

    private static UUID required(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException();
        }
        return id;
    }

    private static String text(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException();
        }
        return value;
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
