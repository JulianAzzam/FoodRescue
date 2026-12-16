import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.DirectVolunteerAssignment;
import com.foodrescue.common.communication.RestaurantDeliveryOffer;
import com.foodrescue.common.enums.AssignmentMode;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class RequestDispatcher {
    private final MenuController menus;
    private final DonationController donations;
    private final IncidentController incidents;
    private final SettingsController settings;
    private final AdminController admin;

    public RequestDispatcher() {
        this(new MenuController(), new DonationController(), new IncidentController(),
                new SettingsController(), new AdminController());
    }

    public RequestDispatcher(MenuController menus, DonationController donations, IncidentController incidents,
                             SettingsController settings, AdminController admin) {
        this.menus = Objects.requireNonNull(menus, "menus");
        this.donations = Objects.requireNonNull(donations, "donations");
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.admin = Objects.requireNonNull(admin, "admin");
    }

    public Response dispatch(Request request) {
        return dispatch(request, null);
    }

    void refreshDonationDeadlines() {
        donations.refreshActiveDonationDeadlines();
    }

    public Response dispatch(Request request, UUID organizationId) {
        return dispatch(request, organizationId, null);
    }

    Response dispatch(Request request, UUID organizationId, UUID transporterId) {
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
                case GET_DONATION -> donations.getDonation(requireId(request));
                case GET_DONATIONS -> {
                    requireNoPayload(request);
                    yield donations.getDonations();
                }
                case GET_INCIDENT -> incidents.getIncident(requireId(request));
                case GET_SETTINGS -> settings.getSettings(requireId(request));
                case GET_USERS -> {
                    requireNoPayload(request);
                    yield admin.getUsers();
                }
                case REQUEST_DIRECT_RESERVATION -> donations.claimDonation(requireId(request),
                        requireOrganization(organizationId), AssignmentMode.ORGANIZATION_VOLUNTEER).getStatus();
                case CANCEL_DONATION_RESERVATION -> donations.cancelDonation(
                        requireId(request), requireOrganization(organizationId)).getStatus();
                case REQUEST_OPEN_RESERVATION -> donations.claimDonation(requireId(request),
                        requireOrganization(organizationId), AssignmentMode.OPEN_VOLUNTEER).getStatus();
                case ACCEPT_OPEN_ASSIGNMENT -> donations.acceptVolunteerAssignment(requireId(request),
                        requireIdentity(transporterId, "Sign in as a volunteer to continue.")).getStatus();
                case CONFIRM_DONATION_PICKUP -> donations.confirmPickup(requireId(request),
                        requireIdentity(transporterId, "Sign in as the assigned transporter to continue.")).getStatus();
                case CONFIRM_DONATION_ARRIVAL -> donations.confirmArrival(requireId(request),
                        requireIdentity(transporterId, "Sign in as the assigned transporter to continue.")).getStatus();
                case CONFIRM_DONATION_RECEIPT -> donations.confirmReceipt(
                        requireId(request), requireOrganization(organizationId)).getStatus();
                case OFFER_RESTAURANT_DELIVERY -> {
                    UUID actor = requireIdentity(transporterId, "Sign in as the donating restaurant to continue.");
                    if (!(request.getPayload() instanceof RestaurantDeliveryOffer offer)) {
                        throw new IllegalArgumentException();
                    }
                    yield donations.requestRestaurantDelivery(offer.donationId(), actor, offer.organizationId()).getStatus();
                }
                case ACCEPT_RESTAURANT_DELIVERY -> donations.acceptRestaurantDelivery(
                        requireId(request), requireOrganization(organizationId)).getStatus();
                case PUBLISH_FOR_VOLUNTEER_DELIVERY -> donations.publishForVolunteerDelivery(requireId(request),
                        requireIdentity(transporterId, "Sign in as the donating restaurant to continue.")).getStatus();
                case ASSIGN_DIRECT_VOLUNTEER -> {
                    UUID actor = requireOrganization(organizationId);
                    if (!(request.getPayload() instanceof DirectVolunteerAssignment assignment)) {
                        throw new IllegalArgumentException();
                    }
                    yield donations.assignVolunteer(assignment.donationId(), actor, assignment.volunteerId()).getStatus();
                }
            };
            return Response.success(request.getRequestId(), toPayload(result));
        } catch (UnsupportedOperationException failure) {
            return Response.failure(request.getRequestId(), "Operation is not implemented.");
        } catch (IllegalArgumentException failure) {
            return Response.failure(request.getRequestId(), "Invalid request payload.");
        } catch (SecurityException failure) {
            return Response.failure(request.getRequestId(), failure.getMessage() == null
                    ? "Sign in to continue." : failure.getMessage());
        } catch (RuntimeException failure) {
            if (organizationId != null) {
                System.getLogger(RequestDispatcher.class.getName()).log(System.Logger.Level.WARNING,
                        "Direct assignment failed.", failure);
            }
            return Response.failure(request.getRequestId(), "Request could not be completed.");
        }
    }

    private static UUID requireOrganization(UUID organizationId) {
        return requireIdentity(organizationId, "Sign in as an organization to continue.");
    }

    private static UUID requireIdentity(UUID id, String signInMessage) {
        if (id == null) {
            throw new SecurityException(signInMessage);
        }
        return id;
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
}
