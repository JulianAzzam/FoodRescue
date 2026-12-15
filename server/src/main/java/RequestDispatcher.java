import com.foodrescue.common.communication.CreateDonationRequest;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;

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
                case GET_DONATION_MENU -> donations.getDonationMenu(requireId(request));
                case CREATE_DONATION -> {
                    if (!(request.getPayload() instanceof CreateDonationRequest input)) {
                        throw new IllegalArgumentException("Donation request required");
                    }
                    yield DonationMapper.details(donations.createDonation(DonationMapper.draft(input)));
                }
                case GET_DONATION -> DonationMapper.details(donations.getDonation(requireId(request)));
                case GET_DONATIONS -> {
                    if (!(request.getPayload() instanceof DonationSearch search)) {
                        throw new IllegalArgumentException("Organization search required");
                    }
                    yield donations.discoverDonations(search);
                }
                case GET_INCIDENT -> incidents.getIncident(requireId(request));
                case GET_SETTINGS -> settings.getSettings(requireId(request));
                case GET_USERS -> {
                    requireNoPayload(request);
                    yield admin.getUsers();
                }
            };
            return Response.success(request.getRequestId(), toPayload(result));
        } catch (UnsupportedOperationException failure) {
            return Response.failure(request.getRequestId(), "Operation is not implemented.");
        } catch (IllegalArgumentException failure) {
            return Response.failure(request.getRequestId(), "Invalid request payload.");
        } catch (RuntimeException failure) {
            return Response.failure(request.getRequestId(), "Request could not be completed.");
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
}
