package com.foodrescue.common.enums;

/**
 * The business events the system notifies users about (DEV-08).
 * NEW_DONATION and DONATION_ACCEPTED are kept from the original skeleton.
 */
public enum NotificationType {
    NEW_DONATION,                 // a restaurant published a donation (broadcast to organizations)
    DONATION_ACCEPTED,            // an organization accepted / reserved a donation
    DELIVERY_REQUEST,             // a restaurant asks one organization to accept its own delivery (8 minutes)
    ASSIGNMENT_GRACE_PERIOD,      // 8 minutes passed without transport: 1 more minute to finish or cancel
    VOLUNTEER_TASK_OFFERED,       // open assignment: a task offered to suitable volunteers (broadcast to volunteers)
    VOLUNTEER_ASSIGNED,           // a volunteer was assigned to a transport task
    DONATION_PICKED_UP,           // the food was collected; the delivery clock started
    TRANSPORTATION_DELAY,
    REPLACEMENT_NEEDED,
    DELIVERY_ON_HOLD,             // the volunteer cannot continue; a replacement is needed
    CONFIRMATION_REMINDER,        // one of the 3 reminders for a missing final confirmation
    DONATION_DELIVERED,           // both sides confirmed the delivery
    DONATION_CANCELLED,           // the reservation was cancelled before pickup
    DONATION_EXPIRED,             // the latest pickup time passed before collection
    DONATION_INCOMPLETE,          // a confirmation was missing, or the delivery took too long
    DONATION_BLOCKED,             // the administrator blocked the donation for a safety review
    FOOD_SAFETY_REPORT            // a volunteer or organization reported a food safety problem (to the admin)
}
