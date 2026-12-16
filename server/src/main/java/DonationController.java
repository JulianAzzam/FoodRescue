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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.UUID;
import java.util.function.Supplier;

public class DonationController {
    private final Clock clock;
    private final Supplier<DatabaseAdapter> database;
    private final DonationLifecycle lifecycle = new DonationLifecycle();
    /** DEV-08: set by FoodRescueServer; null means notifications are off (for example in unit tests). */
    private volatile DonationEventNotifier notifier;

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
        Created created = database.get().execute(em -> {
            Donation donation = publish(em, draft);
            return new Created(donation, em.find(User.class, donation.getRestaurantId()));
        });
        DonationEventNotifier current = notifier;
        if (current != null) {
            current.donationPublished(created.donation(), created.restaurant());   // to all organizations
        }
        return created.donation();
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
        return updateLifecycle(donationId, organizationId,
                (donation, now) -> lifecycle.cancelReservation(donation, organizationId, now));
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
        UUID actor = mode == AssignmentMode.RESTAURANT_DELIVER ? null : organizationId;
        return tracked(donationId, actor, (entityManager, donation) -> {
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
        return updateLifecycle(donationId, organizationId,
                (donation, now) -> lifecycle.acceptRestaurantDelivery(donation, organizationId, now));
    }

    public Donation publishForVolunteerDelivery(UUID donationId, UUID restaurantId) {
        return updateLifecycle(donationId, restaurantId,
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
        UUID actor = mode == AssignmentMode.ORGANIZATION_VOLUNTEER ? organizationId : volunteerId;
        return tracked(donationId, actor, (entityManager, donation) -> {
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
        return updateLifecycle(donationId, transporterId,
                (donation, now) -> lifecycle.confirmPickup(donation, transporterId, now));
    }
    public Donation confirmArrival(UUID donationId, UUID transporterId) {
        return updateLifecycle(donationId, transporterId,
                (donation, now) -> lifecycle.confirmArrival(donation, transporterId, now));
    }
    public Donation confirmReceipt(UUID donationId, UUID organizationId) {
        return updateLifecycle(donationId, organizationId,
                (donation, now) -> lifecycle.confirmReceipt(donation, organizationId, now));
    }

    public Donation refreshDeadlines(UUID donationId) {
        return updateLifecycle(donationId, null, lifecycle::advanceDeadlines);   // the system, not a user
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

    private Donation updateLifecycle(UUID donationId, UUID actorId, BiConsumer<Donation, LocalDateTime> action) {
        return tracked(donationId, actorId, (entityManager, donation) -> {
            action.accept(donation, LocalDateTime.now(clock));
            return donation;
        });
    }

    // ---------- DEV-08: announcing what changed ----------

    /** Connects DEV-07 to DEV-08: every committed donation change is announced through this notifier. */
    public void connectNotifications(DonationEventNotifier notifier) {
        this.notifier = notifier;
    }

    /**
     * Runs one change on a locked donation in one transaction, remembers what the donation looked
     * like before and after, and announces the difference only after the transaction committed.
     */
    private Donation tracked(UUID donationId, UUID actorId, BiFunction<EntityManager, Donation, Donation> work) {
        Change change = database.get().execute(entityManager -> {
            Donation donation = lockDonation(entityManager, donationId);
            Snapshot before = Snapshot.of(donation);
            Donation result = work.apply(entityManager, donation);
            Snapshot after = Snapshot.of(result);
            Map<UUID, User> people = new HashMap<>();
            for (UUID id : before.and(after)) {
                User user = entityManager.find(User.class, id);
                if (user != null) {
                    people.put(id, user);
                }
            }
            return new Change(result, before, after, people);
        });
        announce(change, actorId);
        return change.donation();
    }

    private void announce(Change change, UUID actorId) {
        DonationEventNotifier current = notifier;
        Snapshot before = change.before();
        Snapshot after = change.after();
        if (current == null || before.equals(after)) {
            return;
        }
        Donation donation = change.donation();
        User actor = actorId == null ? null : change.people().get(actorId);

        // Public: whoever could take it next
        if (after.status() == DonationStatus.AVAILABLE
                && (before.status() != DonationStatus.AVAILABLE || before.mode() != after.mode())) {
            current.donationPublished(donation, change.people().get(after.restaurant()));   // all organizations
        }
        if (after.status() == DonationStatus.PENDING_ASSIGNMENT && after.mode() == AssignmentMode.OPEN_VOLUNTEER
                && (before.status() != DonationStatus.PENDING_ASSIGNMENT || before.mode() != after.mode())) {
            current.taskOffered(donation, change.people().get(after.organization()));      // all volunteers
        }

        // Private: everyone involved, before or after, except whoever did it
        if (before.status() == after.status()) {
            return;
        }
        for (UUID id : before.and(after)) {
            User person = change.people().get(id);
            if (person == null || id.equals(actorId)) {
                continue;
            }
            boolean assignedToMe = after.status() == DonationStatus.RESERVED && id.equals(after.volunteer());
            if (assignedToMe) {
                current.send(donation, person, actor, com.foodrescue.common.enums.NotificationType.VOLUNTEER_ASSIGNED,
                        "You were assigned to deliver a donation.");
            } else {
                current.statusChanged(donation, person, actor, textFor(before, after));
            }
        }
    }

    private static String textFor(Snapshot before, Snapshot after) {
        return switch (after.status()) {
            case AVAILABLE -> "The reservation was released. The donation is available again.";
            case PENDING_ASSIGNMENT -> after.mode() == AssignmentMode.RESTAURANT_DELIVER
                    ? "An organization reserved your donation and asks you to deliver it."
                    : "An organization reserved your donation. Transport is being arranged.";
            case RESERVED -> "Transport is arranged. The donation is ready for pickup.";
            case IN_TRANSIT -> "The donation was picked up and is on its way.";
            case AWAITING_CONFIRMATION -> "The donation arrived. Waiting for the final confirmation.";
            case DELIVERED -> "The donation was delivered and confirmed.";
            case CANCELLED -> "The donation was cancelled.";
            case EXPIRED -> "The donation expired before it was picked up.";
            case ON_HOLD -> "The delivery is on hold.";
            case INCOMPLETE -> "The delivery was not completed in time.";
            case BLOCKED, PERMANENTLY_CLOSED -> "The donation was blocked.";
        };
    }

    /** The parts of a donation that decide who is told what. */
    private record Snapshot(DonationStatus status, AssignmentMode mode,
                            UUID restaurant, UUID organization, UUID volunteer) {
        static Snapshot of(Donation donation) {
            return new Snapshot(donation.getStatus(), donation.getAssignmentMode(),
                    donation.getRestaurantId(), donation.getOrganizationId(), donation.getVolunteerId());
        }

        /** Everyone involved in either snapshot (an organization stays informed after it was released). */
        Set<UUID> and(Snapshot other) {
            Set<UUID> ids = new LinkedHashSet<>();
            for (UUID id : new UUID[]{restaurant, organization, volunteer,
                    other.restaurant, other.organization, other.volunteer}) {
                if (id != null) {
                    ids.add(id);
                }
            }
            return ids;
        }
    }

    private record Change(Donation donation, Snapshot before, Snapshot after, Map<UUID, User> people) { }

    private record Created(Donation donation, User restaurant) { }

    private static Donation lockDonation(EntityManager entityManager, UUID donationId) {
        Donation donation = entityManager.find(Donation.class, donationId, LockModeType.PESSIMISTIC_WRITE);
        if (donation == null) {
            throw new IllegalArgumentException("Unknown donation.");
        }
        return donation;
    }
    public void reportIncident(UUID donationId, UUID reporterId, String description) { throw new UnsupportedOperationException(); }
}
