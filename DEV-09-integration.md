# DEV-09 incident communication

## JavaFX workspace

Connect and sign in, then choose **Incident management** on the volunteer,
organization or administrator dashboard. The workspace uses the existing OCSF
connection, displays role-specific tabs and closes on session change or disconnect.

- **My donations** uses the authenticated volunteer or receiving organization to
  list associated donations, including former carriers for safety reporting. **My assignments** discovers pending pickups even for
  direct assignments. No manual UUID entry is required. Administrators can select
  active donations, blocked donations or reports, or optionally search by exact ID.
- Notifications show the event and relevant IDs. Open the workspace and refresh
  the relevant list to see external changes. There is no automatic preselection
  or notification deep link.

## Verification scope

On 2026-12-17, after reconciling a052601, `mvn clean test` and `mvn test`
each passed 212 tests with zero failures, errors or skips. The separate
authenticated desktop scenario passed, including rejection of workspace
access before login. The administrator view
shows supplied declarations and marks missing values as
"Not provided". The scenario checks a partially populated legacy donation.

The integrated branch was tested against a fresh Hibernate H2 schema using the
production OCSF dispatcher, login and JavaFX client. The full suite covers
registration and approval, authentication, menu management, donation creation
and search, persistence and communication alongside SUC-20 through SUC-23.

| Area | Checks exercised |
| --- | --- |
| Transportation | Delay without suspension, interruption before and after collection, direct and open replacement, withdrawal, two-party confirmation, original delivery and food deadlines |
| Safety and administration | Reporting by volunteer and organization, past-carrier permissions, review and resolution, independent and report-based blocks, unblock, stale decisions, permanent closure and audit history |
| Concurrency and lifecycle | Competing acceptances, direct assignment versus open acceptance, one volunteer across tasks, expiry, cancellation and rebooking with stale attempts |
| Sessions and delivery | Four authenticated socket clients, targeted notifications, rejected requests, subscriber failure after commit, blocked account, logout and rejected token reuse |

The development schema uses CHAR(36) UUIDs. These tests exercise new tables and
foreign keys on H2. An existing MySQL database was unavailable. Validate migrations
against a copy of the target schema before deploying. The desktop scenario uses
fixture accounts and donations. Restaurant, registration and menu coverage comes
from the automated suite, not an interactive desktop walkthrough.

### Desktop verification

On a desktop with JavaFX, run this from the repository root in PowerShell.

```powershell
mvn test "-Dincident.ui=true" "-Dtest=DatabaseAdapterIntegrationTest#protectedIncidentRoutesOverOcsfWithRealTransactions" "-Dsurefire.failIfNoSpecifiedTests=false"
```

This opt-in scenario starts ClientApp with the existing H2 fixture and a loopback
OCSF server. The socket test logs in four accounts over separate connections.
The desktop test signs in through JavaFX, opens the dashboard workspace, checks
role-specific tabs and logout, runs both replacement paths, submits reports from both
roles, reviews and manages a block, and cancels then approves the permanent closure
dialog. JavaFX scene snapshots go to server/target/incident-ui until the next clean.

## Session boundary (DEV-04)

Incident requests carry an AuthenticatedPayload. RequestDispatcher resolves
the token with AuthenticationController.getSessionUser, checks account status
and passes the original request ID, type and unwrapped data to the incident
handlers. GET_INCIDENT requires an administrator. The socket and desktop tests
use the production login and dispatcher with H2 fixture accounts.
Assignment.replacementId is the proposed replacement, never the actor.

## Payloads

Use the serializable records in IncidentMessages. UUID inputs are target identifiers.
Lists contain only wire values. Failures preserve the request ID and omit the payload.

| Request | Input | Success |
| --- | --- | --- |
| REPORT_TRANSPORTATION_INCIDENT | Interruption with donation ID, expected attempt ID, description and point | Report |
| REPORT_TRANSPORTATION_DELAY | TransportReport | Report, no suspension |
| GET_INCIDENT_DONATIONS | null | actor's DonationChoice list |
| GET_MY_HANDOVERS | null | selected volunteer's PendingPickup list |
| WITHDRAW_REPLACEMENT | current handover UUID | fresh unassigned Handover |
| GET_TRANSPORTATION_INCIDENTS | donation UUID | list of TransportDetails |
| GET_SUITABLE_REPLACEMENTS | Requirements | list of Candidate |
| ASSIGN_REPLACEMENT | Assignment | Handover |
| OFFER_REPLACEMENT | Requirements | eligible volunteer UUIDs |
| GET_REPLACEMENT_OFFERS | null | list of Offer |
| ACCEPT_REPLACEMENT | handover UUID | Handover |
| GET_HANDOVER_INFO | handover UUID | PickupDetails |
| CONFIRM_HANDOVER | handover UUID | DonationStatus |
| REPORT_FOOD_SAFETY_INCIDENT | SafetyReport | Report |
| GET_FOOD_SAFETY_INCIDENT or authenticated GET_INCIDENT | incident UUID | ReviewDetails |
| GET_FOOD_SAFETY_REPORTS | null | list of Report |
| REVIEW_INCIDENT or RESOLVE_INCIDENT | Explanation with incident UUID | incident UUID |
| GET_ADMIN_DONATIONS | CaseList.ACTIVE or CaseList.BLOCKED | DonationChoice list |
| GET_DONATION_REVIEW | donation UUID | DonationReview with food, safety reports, transportation attempts, decisions and current block |
| BLOCK_DONATION | Explanation with safety incident UUID | Decision |
| BLOCK_BY_DONATION | Explanation with donation UUID | Decision without an incident |
| UNBLOCK_DONATION or PERMANENTLY_CLOSE_DONATION | BlockDecision with donation UUID, reviewed block ID and reason | Decision |
| GET_DECISION_HISTORY | donation UUID | list of Decision |

Update client and server together. Older Explanation payloads cannot authorize
unblocking or closure. On a stale decision, inspect the donation again before retrying.
Existing databases must allow a null incidentId on administrative_decisions and
include offerWithdrawnAt, withdrawnAt, withdrawnBy and beforePickup on transport_handovers.
For a database from an earlier DEV-09 build, backfill beforePickup=false, drop the
unique constraint on transport_handovers.incident_id (multiple attempts per incident),
and add nullable donations.transportAttemptId (CHAR(36)). Migrate existing
binary UUIDs and their foreign keys to CHAR(36). Backfill a handover ID only when it belongs to the current
reservation. Leave available and expired donations without a pointer. Never
reuse a previous handover for a pending assignment. Check open holds against
the outgoing volunteer, incident and pickup location. Resolve legacy holds missing a location before rollout. Hibernate update
alone cannot safely infer these migrations. Check any enum constraints for
TRANSPORTATION_DELAY on incidents and the expanded NotificationType values
on notifications before deployment.

## Interruption and assignment attempts

Use GET_INCIDENT_DONATIONS to obtain DonationChoice.attemptId, including null for
legacy trips. Echo it as Interruption.expectedAttemptId. An interruption creates
the incident and its first attempt in one locked transaction. After collection,
coordinates are required. REPORT_FOOD_LOCATION is retired. A delay still uses
TransportReport and does not suspend the donation. Refresh choices after reassignment.

SUC-20 alternative B keeps RESERVED and the receiving organization. Send a null
point before pickup. The server uses the restaurant pickup, clears the outgoing
volunteer and accepts either direct or open reassignment. Offer.beforePickup
distinguishes a collection deadline from a delivery deadline. The new volunteer
collects via DEV-07. There is no physical transfer, outgoing contact or confirmation.
The pickup may be an address or landmark without coordinates. Only the current
transporter can confirm collection.

### DEV-07 reservation changes

The status guard from a052601 clears transportAttemptId on release, expiry
and entry into a new pending assignment. Under the donation write lock,
DonationLifecycle issues a fresh token **after** entering PENDING_ASSIGNMENT.
Unblocking a still-valid pending reservation preserves its token. If the
assignment window elapsed, release clears the token and assignment fields.

An interruption replaces the token with the handover ID. It survives an
ordinary transfer. Each TransportDetails row carries currentAttemptId so the
workspace can show historical attempts without enabling their actions. The
regressions cover direct status transitions and cancellation and rebooking
through the lifecycle controller with the same driver. They reject stale
interruption, assignment and acceptance requests and verify authenticated
pickup by the current volunteer.

After pickup, only the receiving organization may withdraw an assigned, incomplete
attempt. WITHDRAW_REPLACEMENT records the actor and time and creates a fresh UUID
for the same incident, location and equipment requirement. The previous confirmations
remain audit evidence. All assignment, contact and confirmation calls require the
current attempt UUID. Use GET_TRANSPORTATION_INCIDENTS to refresh. Assignment
and final transfer lock the replacement and check account, vehicle, competing work
and direct membership. A failed transfer can be withdrawn and reassigned.
Delivery time is limited by both the original pickup clock and food expiry.

SUC-21 permits previously assigned volunteers to report safety concerns. The
server checks current assignment, recorded outgoing participation, pre-pickup
assignment or completed transfer. An unconfirmed replacement alone is insufficient.
Historical reporting gives no access to transport history or contacts. Administrative
review includes delays and every attempt, including withdrawn attempts, alongside
the safety reports and administrative decision history.

## Offer recovery

Only direct selection requires membership. Open offers include eligible independent
volunteers. The offer includes both locations, items, quantities, weight, refrigeration
and the effective collection or delivery deadline. An empty recipient list leaves the task unoffered.
A valid direct assignment can supersede an unanswered offer under the same row lock as
acceptance. This preserves the original offer time and equipment requirement, records
the withdrawal time and never resets the delivery clock. No separate replacement
timer is introduced.

## Notification handoff (DEV-08)

FoodRescueServer subscribes each connection from its successful LOGIN result.
Logout and disconnect remove subscriptions. IncidentController invokes
DonationEventNotifier after the transaction returns. Notification failures do
not change the committed response. The DEV-08 publisher is in memory and
does not replay missed events to offline clients.

| Service return | Event and recipients |
| --- | --- |
| TransportationIncidentService.reportTransportationIncident | Before pickup send REPLACEMENT_NEEDED to the organization to reassign without suspension. After pickup use OR-87 and OR-88, DELIVERY_ON_HOLD to the receiving organization manager and accepted administrators. Include donation and incident IDs. |
| TransportationIncidentService.reportDelay | VOL-10, TRANSPORTATION_DELAY informs the receiving organization without changing the delivery status. |
| FoodSafetyService.reportFoodSafetyIncident | OR-28, FOOD_SAFETY_REPORT to accepted administrators. Retrieve sensitive details through the protected review route. |
| TransportationIncidentService.offerReplacement | OR-62, VOLUNTEER_TASK_OFFERED addressed individually to the returned eligible IDs. Include handover ID. |
| TransportationIncidentService.assignReplacement or acceptReplacement | OR-63, VOLUNTEER_ASSIGNED to the selected replacement with the handover ID. Only GET_HANDOVER_INFO supplies outgoing contact details after pickup. |

## Lifecycle and donation data

LC-DR-01 excludes ON_HOLD from new blocks. LC-11 restoration retains support for
previously stored suspended blocks. Restoration follows DEV-07's 8-minute restaurant,
9-minute organization and 15-minute confirmation windows using original timestamps.
The maximum delivery time still takes precedence. Expired post-pickup food is handled
as INCOMPLETE. The server refreshes deadlines every 30 seconds. Both initial
assignment and handover selection lock the volunteer and use VolunteerAvailability
to check active deliveries and pending replacement reservations.

Administrative review includes DEV-06 handling, packaging, condition, freshness
and storage. Stored requirements override the legacy refrigeration checkbox.
Only older donations without a requirement use the supplied flag. Frozen
donations cannot be assigned to volunteers until vehicle freezer capability
is available.

## Integration sources

Development at ebd52d8 includes DEV-04 and DEV-06. The DEV-07 lifecycle and
authenticated route adaptations use a48008e. DEV-08 publisher, channels and
message types use 36e7358. These are selective integrations. The later DEV-07 and
DEV-08 branch tips below are comparison points only.

- **DEV-07 (99aa8d7)** adds delivery screens and DeliveryWorkspace. Reconcile
  the default-package DonationLifecycle with the service-package version here.
  Keep one scheduler and one deadline policy. Retain VolunteerAvailability
  under the volunteer lock because checking donation.volunteerId alone misses
  a pending handover. Preserve token issuance after the pending transition.
- **DEV-08 (db47286)** already includes DEV-07 and wires a server publisher
  for lifecycle events. Share that publisher with IncidentController when
  integrating the full branch. Keep login-derived subscriptions and logout
  cleanup. Its explicit subscription path accepts a client-supplied role and
  user ID. Do not use those as authorization. Keep replacement offers targeted
  to eligible recipients. The taskOffered method broadcasts to volunteers.
