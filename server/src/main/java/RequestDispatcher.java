import com.foodrescue.common.communication.Request;
import com.foodrescue.common.communication.Response;
import com.foodrescue.common.communication.RequestType;
import com.foodrescue.common.communication.IncidentMessages.*;
import com.foodrescue.common.User;
import com.foodrescue.common.enums.AccountStatus;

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

    // DEV-04: pass only the server-resolved session user and unwrapped request data.
    Response dispatch(Request request, User sessionUser) {
        Objects.requireNonNull(request, "request");
        try {
            if (request.getType() == null) {
                throw new IllegalArgumentException();
            }
            UUID actor = sessionUser == null ? null : sessionUser.getId();
            boolean protectedRoute = switch (request.getType()) {
                case PING, GET_MENU, GET_MENU_ITEM, GET_DONATION, GET_DONATIONS,
                     GET_SETTINGS, GET_USERS -> false;
                case GET_INCIDENT -> sessionUser != null;
                default -> true;
            };
            if (protectedRoute && (actor == null || sessionUser.getAccountStatus() != AccountStatus.ACCEPTED)) {
                return Response.failure(request.getRequestId(), "Authentication required.");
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
                case GET_INCIDENT -> actor == null ? incidents.getIncident(requireId(request))
                        : IncidentMapper.details(incidents.getIncident(requireId(request), actor));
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
            };
            try {
                return Response.success(request.getRequestId(), toPayload(result));
            } catch (IllegalStateException unsupportedResult) {
                return Response.failure(request.getRequestId(), "Request could not be completed.");
            }
        } catch (SecurityException failure) {
            return Response.failure(request.getRequestId(), "Access denied.");
        } catch (UnsupportedOperationException failure) {
            return Response.failure(request.getRequestId(), "Operation is not implemented.");
        } catch (IllegalArgumentException failure) {
            return Response.failure(request.getRequestId(), "Invalid request payload.");
        } catch (IllegalStateException failure) {
            return Response.failure(request.getRequestId(),
                    "Operation unavailable. Refresh to check for a changed decision, assignment or deadline.");
        } catch (RuntimeException failure) {
            return Response.failure(request.getRequestId(), "Request could not be completed.");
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
}
