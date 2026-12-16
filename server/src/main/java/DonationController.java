import com.foodrescue.common.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.AssignmentMode;
import com.foodrescue.common.communication.DeliveryWorkspace;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.communication.DonationMenuItem;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.DonationSummary;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.foodrescue.server.persistence.DatabaseAdapter;
import org.hibernate.Hibernate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.UUID;
import java.util.function.Supplier;

public class DonationController {
    private final Clock clock;
    private final Supplier<DatabaseAdapter> database;
    private final DonationLifecycle lifecycle = new DonationLifecycle();

    public DonationController() {
        this(Clock.systemDefaultZone());
    }

    DonationController(Clock clock) {
        this(clock, DatabaseAdapter::getInstance);
    }

    DonationController(Clock clock, Supplier<DatabaseAdapter> database) {
        this.clock = Objects.requireNonNull(clock);
        this.database = Objects.requireNonNull(database);
    }

    DonationController(Supplier<DatabaseAdapter> database) {
        this(Clock.systemDefaultZone(), database);
    }

    /** Use a fresh entity so callers cannot supply lifecycle state or assignment IDs. */
    public Donation createDonation(Donation draft) {
        if (draft == null || draft.getRestaurantId() == null || draft.getItems().isEmpty()) {
            throw new IllegalArgumentException("Restaurant and at least one menu item are required");
        }
        return database.get().execute(em -> publish(em, draft));
    }

    public List<DonationMenuItem> getDonationMenu(UUID restaurantId) {
        return database.get().execute(em -> approvedMenu(em, restaurantId).getMenu().getItems()
                .stream().map(DonationMapper::menuItem).toList());
    }

    private static Restaurant approvedMenu(EntityManager em, UUID restaurantId) {
        if (restaurantId == null) throw new IllegalArgumentException("Restaurant ID is required");
        Restaurant owner = em.find(Restaurant.class, restaurantId);
        if (owner == null || owner.getAccountStatus() != AccountStatus.ACCEPTED) {
            throw new IllegalArgumentException("Restaurant must be approved");
        }
        if (owner.getMenu() == null) {
            throw new IllegalArgumentException("Restaurant has no registered menu");
        }
        return owner;
    }

    static Donation publish(EntityManager em, Donation draft) {
        Restaurant owner = approvedMenu(em, draft.getRestaurantId());
        var menu = new HashMap<UUID, MenuItem>();
        for (MenuItem item : owner.getMenu().getItems()) menu.put(item.getId(), item);

        Donation result = Donation.draft(owner.getId());
        for (DonationItem selection : draft.getItems()) {
            MenuItem source = menu.remove(selection.getSourceMenuItemId());
            if (source == null) {
                throw new IllegalArgumentException("Duplicate item or item outside the restaurant menu");
            }
            result.addItem(DonationItem.fromMenuItem(source, selection.getQuantity(), selection.getWeightKg()));
        }
        if (!Double.isFinite(result.totalWeightKg())) {
            throw new IllegalArgumentException("Invalid total weight");
        }
        copyPublicationDetails(draft, result, owner);
        owner.publishDonation(result);
        em.persist(result);
        return result;
    }

    private static void copyPublicationDetails(Donation draft, Donation result, Restaurant owner) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime earliest = draft.getEarliestPickupAt();
        LocalDateTime latest = draft.getLatestPickupAt();
        LocalDateTime expiry = draft.getExpiresAt();
        if (latest == null || !latest.isAfter(now) || (earliest != null && earliest.isAfter(latest))) {
            throw new IllegalArgumentException("Invalid pickup window");
        }
        if (expiry == null || !expiry.isAfter(latest)) {
            throw new IllegalArgumentException("Consumption deadline must follow the latest pickup");
        }
        if (draft.getPreparedAt() != null && draft.getPreparedAt().isAfter(now)) {
            throw new IllegalArgumentException("Preparation cannot be in the future");
        }
        if (draft.getMaxDeliveryDuration() == null || !draft.getMaxDeliveryDuration().isPositive()) {
            throw new IllegalArgumentException("Delivery duration must be positive");
        }
        if (draft.getStorageRequirement() == null) {
            throw new IllegalArgumentException("Storage requirement is missing");
        }
        Location pickup = draft.getPickupLocation();
        if (pickup == null) {
            pickup = owner.getLocation();
            if (!hasPickupPoint(pickup)) {
                pickup = Location.addressOnly(owner.getAddress(), null);
            }
            if (!hasPickupPoint(pickup)) pickup = null;
        } else if (!hasPickupPoint(pickup)) {
            throw new IllegalArgumentException("Enter a valid pickup address or landmark, or omit the pickup point.");
        }
        result.setPickupLocation(pickup);
        result.setEarliestPickupAt(earliest);
        result.setLatestPickupAt(latest);
        result.setExpiresAt(expiry);
        result.setPreparedAt(draft.getPreparedAt());
        result.setMaxDeliveryDuration(draft.getMaxDeliveryDuration());
        result.setStorageRequirement(draft.getStorageRequirement());
        result.setAssignmentMode(draft.getAssignmentMode());
        result.setFoodCondition(required(draft.getFoodCondition(), "Food condition"));
        result.setFreshness(required(draft.getFreshness(), "Freshness"));
        result.setPackaging(required(draft.getPackaging(), "Packaging"));
        result.setHandlingDeclaration(required(draft.getHandlingDeclaration(), "Handling declaration"));
        result.setBringContainers(Boolean.TRUE.equals(draft.getBringContainers()));
        result.setReturnContainers(Boolean.TRUE.equals(draft.getReturnContainers()));
    }

    private static boolean hasPickupPoint(Location pickup) {
        return pickup != null && (pickup.hasValidCoordinates()
                || (pickup.getLabel() != null && !pickup.getLabel().isBlank())
                || (pickup.getAddress() != null && pickup.getAddress().getStreet() != null
                        && !pickup.getAddress().getStreet().isBlank()));
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank() || value.strip().length() > 255) {
            throw new IllegalArgumentException(field + " must contain 1 to 255 characters");
        }
        return value.strip();
    }

    public Donation getDonation(UUID donationId) {
        if (donationId == null) throw new IllegalArgumentException("Donation ID is required");
        return database.get().execute(em -> {
            Donation donation = em.find(Donation.class, donationId);
            if (donation == null) throw new IllegalArgumentException("Donation not found");
            // The adapter detaches entities on return. Load all food details while connected.
            for (DonationItem item : donation.getItems()) {
                Hibernate.initialize(item.getAllergens());
                Hibernate.initialize(item.getIngredients());
            }
            return donation;
        });
    }

    /** Internal available inventory. Organization-facing searches must supply an approved account. */
    public List<Donation> getDonations() {
        return database.get().execute(em -> availableDonations(em, LocalDateTime.now(clock)));
    }

    public List<DonationSummary> discoverDonations(DonationSearch search) {
        if (search == null) throw new IllegalArgumentException("Search is required");
        return database.get().execute(em -> {
            LocalDateTime now = LocalDateTime.now(clock);
            Organization organization = em.find(Organization.class, search.organizationId());
            if (organization == null || organization.getAccountStatus() != AccountStatus.ACCEPTED) {
                throw new IllegalArgumentException("An approved organization is required");
            }
            return DonationDiscovery.search(organization, availableDonations(em, now), search);
        });
    }

    private static List<Donation> availableDonations(EntityManager em, LocalDateTime now) {
        return em.createQuery("""
                select distinct d from Donation d join fetch d.items
                where d.status = :available and d.latestPickupAt >= :now and d.expiresAt > :now
                  and d.organizationId is null and d.originalPickupAt is null
                order by d.latestPickupAt, d.id
                """, Donation.class)
                .setParameter("available", DonationStatus.AVAILABLE)
                .setParameter("now", now)
                .getResultList();
    }

    public DeliveryWorkspace workspace(User actor) {
        return database.get().execute(em -> {
            String scope = switch (actor) {
                case Restaurant ignored -> "d.restaurantId = :actor";
                case Organization ignored -> "d.organizationId = :actor";
                case Volunteer ignored -> """
                        (d.volunteerId = :actor or (d.status = :pending and d.assignmentMode = :open
                         and d.volunteerId is null))
                        """;
                default -> throw new SecurityException();
            };
            var query = em.createQuery("select d from Donation d where " + scope
                    + " and d.status in :states order by d.latestPickupAt, d.id", Donation.class)
                    .setParameter("actor", actor.getId())
                    .setParameter("states", List.of(DonationStatus.AVAILABLE, DonationStatus.PENDING_ASSIGNMENT,
                            DonationStatus.RESERVED, DonationStatus.IN_TRANSIT, DonationStatus.AWAITING_CONFIRMATION));
            if (actor instanceof Volunteer) {
                query.setParameter("pending", DonationStatus.PENDING_ASSIGNMENT)
                        .setParameter("open", AssignmentMode.OPEN_VOLUNTEER);
            }
            var jobs = query.getResultList().stream().map(d -> new DeliveryWorkspace.Job(
                    d.getId(), d.getStatus(), d.getAssignmentMode(), d.getLatestPickupAt(),
                    d.getPickupLocation() == null ? null : d.getPickupLocation().getLabel(),
                    d.getDropoffLocation() == null ? null : d.getDropoffLocation().getLabel(),
                    d.getTransporterConfirmedAt() != null, d.getOrganizationConfirmedAt() != null)).toList();
            List<? extends User> contacts = switch (actor) {
                case Restaurant ignored -> em.createQuery(
                        "select o from Organization o where o.accountStatus = :approved order by o.name", Organization.class)
                        .setParameter("approved", AccountStatus.ACCEPTED).getResultList();
                case Organization ignored -> em.find(Organization.class, actor.getId()).getVolunteers().stream()
                        .filter(v -> v.getAccountStatus() == AccountStatus.ACCEPTED).toList();
                default -> List.of();
            };
            return new DeliveryWorkspace(jobs, contacts.stream()
                    .map(u -> new DeliveryWorkspace.Contact(u.getId(), u.getName())).toList());
        });
    }

    public Donation updateDonation(UUID donationId, Donation donation) { throw new UnsupportedOperationException(); }
    public Donation cancelDonation(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.cancelReservation(donation, organizationId, now));
    }
    public Donation claimDonation(UUID donationId, UUID organizationId, AssignmentMode mode) {
        if (mode != AssignmentMode.ORGANIZATION_VOLUNTEER && mode != AssignmentMode.OPEN_VOLUNTEER) {
            throw new IllegalArgumentException("Choose direct or open volunteer assignment.");
        }
        return updateReservation(donationId, organizationId, null, mode);
    }

    public Donation requestRestaurantDelivery(UUID donationId, UUID restaurantId, UUID organizationId) {
        return updateReservation(donationId, organizationId, Objects.requireNonNull(restaurantId),
                AssignmentMode.RESTAURANT_DELIVER);
    }

    private Donation updateReservation(UUID donationId, UUID organizationId, UUID restaurantId, AssignmentMode mode) {
        return database.get().execute(entityManager -> {
            Donation donation = lockDonation(entityManager, donationId);
            if (mode == AssignmentMode.RESTAURANT_DELIVER && !restaurantId.equals(donation.getRestaurantId())) {
                throw new IllegalArgumentException("Only the donor can offer restaurant delivery.");
            }
            Organization organization = entityManager.find(Organization.class, organizationId);
            if (organization == null || organization.getAccountStatus() != AccountStatus.ACCEPTED) {
                throw new IllegalArgumentException("The receiving organization must be approved.");
            }
            if (!DonationDiscovery.summarize(organization, donation).eligible()) {
                throw new IllegalArgumentException("The donation does not meet dietary or storage requirements.");
            }
            lifecycle.requestReservation(donation, organization, mode, LocalDateTime.now(clock));
            return donation;
        });
    }

    public Donation acceptRestaurantDelivery(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId,
                (donation, now) -> lifecycle.acceptRestaurantDelivery(donation, organizationId, now));
    }

    public Donation publishForVolunteerDelivery(UUID donationId, UUID restaurantId) {
        return updateLifecycle(donationId,
                (donation, now) -> lifecycle.publishForVolunteerDelivery(donation, restaurantId, now));
    }

    public Donation assignVolunteer(UUID donationId, UUID organizationId, UUID volunteerId) {
        return reserveForVolunteer(donationId, Objects.requireNonNull(organizationId), volunteerId,
                AssignmentMode.ORGANIZATION_VOLUNTEER);
    }

    public Donation acceptVolunteerAssignment(UUID donationId, UUID volunteerId) {
        return reserveForVolunteer(donationId, null, volunteerId, AssignmentMode.OPEN_VOLUNTEER);
    }

    private Donation reserveForVolunteer(UUID donationId, UUID organizationId, UUID volunteerId, AssignmentMode mode) {
        return database.get().execute(entityManager -> {
            Donation donation = lockDonation(entityManager, donationId);
            if (mode == AssignmentMode.ORGANIZATION_VOLUNTEER && !organizationId.equals(donation.getOrganizationId())) {
                throw new IllegalArgumentException("Only the receiving organization can directly assign a volunteer.");
            }
            // Serialize assignments for the same volunteer even when the donations differ.
            Volunteer volunteer = entityManager.find(Volunteer.class, volunteerId, LockModeType.PESSIMISTIC_WRITE);
            LocalDateTime now = LocalDateTime.now(clock);
            if (!lifecycle.canAssignVolunteer(donation, mode, now)) {
                return donation;
            }
            if (volunteer == null || volunteer.getAccountStatus() != AccountStatus.ACCEPTED) {
                throw new IllegalArgumentException("The volunteer must be approved.");
            }
            if (mode == AssignmentMode.ORGANIZATION_VOLUNTEER
                    && donation.getOrganization().getVolunteers().stream().noneMatch(member -> volunteerId.equals(member.getId()))) {
                throw new IllegalArgumentException("Direct assignment requires an organization member.");
            }
            List<DonationStatus> activeStatuses = List.of(DonationStatus.RESERVED, DonationStatus.IN_TRANSIT,
                    DonationStatus.AWAITING_CONFIRMATION, DonationStatus.ON_HOLD, DonationStatus.BLOCKED);
            boolean activeDelivery = !entityManager.createQuery(
                            "select d.id from Donation d where d.volunteerId = :volunteer and d.status in :statuses", UUID.class)
                    .setParameter("volunteer", volunteerId)
                    .setParameter("statuses", activeStatuses)
                    .setMaxResults(1)
                    .getResultList().isEmpty();
            if (activeDelivery) {
                throw new IllegalStateException("The volunteer already has an active delivery.");
            }
            lifecycle.assignVolunteer(donation, volunteerId, now);
            return donation;
        });
    }
    public Donation confirmPickup(UUID donationId, UUID transporterId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.confirmPickup(donation, transporterId, now));
    }
    public Donation confirmArrival(UUID donationId, UUID transporterId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.confirmArrival(donation, transporterId, now));
    }
    public Donation confirmReceipt(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId, (donation, now) -> lifecycle.confirmReceipt(donation, organizationId, now));
    }

    public Donation refreshDeadlines(UUID donationId) {
        return updateLifecycle(donationId, lifecycle::advanceDeadlines);
    }

    public void refreshActiveDonationDeadlines() {
        List<DonationStatus> activeStatuses = List.of(
                DonationStatus.AVAILABLE,
                DonationStatus.PENDING_ASSIGNMENT,
                DonationStatus.RESERVED,
                DonationStatus.IN_TRANSIT,
                DonationStatus.ON_HOLD,
                DonationStatus.AWAITING_CONFIRMATION
        );

        List<UUID> donationIds = database.get().execute(entityManager ->
                entityManager.createQuery(
                                "select d.id from Donation d where d.status in :statuses", UUID.class)
                        .setParameter("statuses", activeStatuses)
                        .getResultList());

        for (UUID donationId : donationIds) {
            refreshDeadlines(donationId);
        }
    }

    private Donation updateLifecycle(UUID donationId, BiConsumer<Donation, LocalDateTime> action) {
        return database.get().execute(entityManager -> {
            Donation donation = lockDonation(entityManager, donationId);
            action.accept(donation, LocalDateTime.now(clock));
            return donation;
        });
    }

    private static Donation lockDonation(EntityManager entityManager, UUID donationId) {
        Donation donation = entityManager.find(Donation.class, donationId, LockModeType.PESSIMISTIC_WRITE);
        if (donation == null) {
            throw new IllegalArgumentException("Unknown donation.");
        }
        return donation;
    }
    public void reportIncident(UUID donationId, UUID reporterId, String description) { throw new UnsupportedOperationException(); }
}
