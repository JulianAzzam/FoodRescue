import com.foodrescue.common.*;
import com.foodrescue.common.enums.AccountStatus;
import com.foodrescue.common.enums.DonationStatus;
import com.foodrescue.common.communication.DonationMenuItem;
import com.foodrescue.common.communication.DonationSearch;
import com.foodrescue.common.communication.DonationSummary;
import jakarta.persistence.EntityManager;
import com.foodrescue.server.persistence.DatabaseAdapter;
import org.hibernate.Hibernate;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public class DonationController {
    private final Supplier<DatabaseAdapter> database;

    public DonationController() {
        this(DatabaseAdapter::getInstance);
    }

    DonationController(Supplier<DatabaseAdapter> database) {
        this.database = database;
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
        }
        if (!hasPickupPoint(pickup)) {
            throw new IllegalArgumentException("Select Enter pickup point and enter an address or landmark.");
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
        return database.get().execute(em -> availableDonations(em, LocalDateTime.now()));
    }

    public List<DonationSummary> discoverDonations(DonationSearch search) {
        if (search == null) throw new IllegalArgumentException("Search is required");
        return database.get().execute(em -> {
            LocalDateTime now = LocalDateTime.now();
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

    public Donation updateDonation(UUID donationId, Donation donation) { throw new UnsupportedOperationException(); }
    public void cancelDonation(UUID donationId) { throw new UnsupportedOperationException(); }
    public Donation claimDonation(UUID donationId, UUID organizationId) { throw new UnsupportedOperationException(); }
    public Donation assignVolunteer(UUID donationId, UUID volunteerId) { throw new UnsupportedOperationException(); }
    public Donation confirmPickup(UUID donationId, UUID volunteerId) { throw new UnsupportedOperationException(); }
    public Donation confirmArrival(UUID donationId, UUID volunteerId) { throw new UnsupportedOperationException(); }
    public Donation confirmReceipt(UUID donationId, UUID organizationId) { throw new UnsupportedOperationException(); }
    public void reportIncident(UUID donationId, UUID reporterId, String description) { throw new UnsupportedOperationException(); }
}
