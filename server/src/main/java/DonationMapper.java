import com.foodrescue.common.Address;
import com.foodrescue.common.Donation;
import com.foodrescue.common.DonationItem;
import com.foodrescue.common.Location;
import com.foodrescue.common.MenuItem;
import com.foodrescue.common.communication.CreateDonationRequest;
import com.foodrescue.common.communication.DonationDetails;
import com.foodrescue.common.communication.DonationMenuItem;
import com.foodrescue.common.communication.PickupLocation;

/** Keeps managed entities, lazy relationships and account data off the wire. */
final class DonationMapper {
    private DonationMapper() { }

    static Donation draft(CreateDonationRequest input) {
        Donation draft = Donation.draft(input.restaurantId());
        for (var selection : input.items()) {
            if (selection.menuItemId() == null) throw new IllegalArgumentException("Missing menu item");
            draft.addItem(DonationItem.selection(selection.menuItemId(), selection.quantity(), selection.unitWeightKg()));
        }
        PickupLocation p = input.pickup();
        if (p != null) {
            Address address = new Address(p.street(), p.city(), p.stateOrRegion(), p.postalCode(), p.country());
            draft.setPickupLocation(p.hasCoordinates()
                    ? new Location(p.latitude(), p.longitude(), address, p.label())
                    : Location.addressOnly(address, p.label()));
        }
        draft.setAssignmentMode(input.assignmentMode());
        draft.setPreparedAt(input.preparedAt());
        draft.setEarliestPickupAt(input.earliestPickupAt());
        draft.setLatestPickupAt(input.latestPickupAt());
        draft.setExpiresAt(input.expiresAt());
        draft.setMaxDeliveryDuration(input.maxDeliveryDuration());
        draft.setStorageRequirement(input.storageRequirement());
        draft.setFoodCondition(input.foodCondition());
        draft.setFreshness(input.freshness());
        draft.setPackaging(input.packaging());
        draft.setHandlingDeclaration(input.handlingDeclaration());
        draft.setBringContainers(input.bringContainers());
        draft.setReturnContainers(input.returnContainers());
        return draft;
    }

    static DonationMenuItem menuItem(MenuItem item) {
        return new DonationMenuItem(item.getId(), item.getName(), item.getCategory(), item.isKosher(),
                item.isHalal(), item.getAllergens(), item.getIngredients());
    }

    private static DonationDetails.Item snapshot(DonationItem item) {
        var food = new DonationMenuItem(item.getSourceMenuItemId(), item.getName(), item.getCategory(),
                item.isKosher(), item.isHalal(), item.getAllergens(), item.getIngredients());
        return new DonationDetails.Item(item.getId(), food, item.getQuantity(), item.getWeightKg());
    }

    private static PickupLocation pickup(Location location) {
        if (location == null) return null;
        Address address = location.getAddress();
        boolean hasCoordinates = location.hasValidCoordinates();
        return new PickupLocation(hasCoordinates ? location.getLatitude() : Double.NaN,
                hasCoordinates ? location.getLongitude() : Double.NaN, location.getLabel(),
                address == null ? null : address.getStreet(), address == null ? null : address.getCity(),
                address == null ? null : address.getStateOrRegion(), address == null ? null : address.getPostalCode(),
                address == null ? null : address.getCountry());
    }

    static DonationDetails details(Donation d) {
        if (d == null) throw new IllegalArgumentException("Donation not found");
        return new DonationDetails(d.getId(), d.getRestaurantId(), d.getStatus(), d.getCreatedAt(),
                d.getItems().stream().map(DonationMapper::snapshot).toList(), d.totalWeightKg(),
                pickup(d.getPickupLocation()), d.getAssignmentMode(), d.getPreparedAt(), d.getEarliestPickupAt(),
                d.getLatestPickupAt(), d.getExpiresAt(), d.getMaxDeliveryDuration(), d.getStorageRequirement(),
                d.getFoodCondition(), d.getFreshness(), d.getPackaging(), d.getHandlingDeclaration(),
                Boolean.TRUE.equals(d.getBringContainers()), Boolean.TRUE.equals(d.getReturnContainers()));
    }
}
