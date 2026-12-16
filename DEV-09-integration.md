# DEV-09 incident communication

## JavaFX workspace

Connect in ClientApp and choose **Open incident management**. The workspace uses
incident-view.fxml. Tabs organize actions and never select an actor. Until DEV-04
is integrated the server rejects protected requests. No client-side identity is sent.

- DEV-04 should open the workspace from DashboardView with the existing connection,
  limit visible tabs to the session role, wrap requests in IncidentView.send with
  AuthenticatedPayload and close the window on logout or session change.
- **My donations** uses the authenticated volunteer or receiving organization to
  list associated donations, including former carriers for safety reporting. **My assignments** discovers pending pickups even for
  direct assignments. No manual UUID entry is required. Administrators can select
  active donations, blocked donations or reports, or optionally search by exact ID.
- DEV-06/07 can preselect a donation when opening the workspace. DEV-08 can link to
  the pending pickup from an assignment notification. Use refresh for external changes.

### Desktop verification

On a desktop with JavaFX, run this from the repository root in PowerShell.

```powershell
mvn test "-Dincident.ui=true" "-Dtest=DatabaseAdapterIntegrationTest#protectedIncidentRoutesOverOcsfWithRealTransactions" "-Dsurefire.failIfNoSpecifiedTests=false"
```

This opt-in scenario starts ClientApp with the existing H2 fixture and a loopback
OCSF server. Only the test dispatcher supplies actors. It checks unauthenticated
rejection, validates inputs, runs both replacement paths, submits reports from both
roles, reviews and manages a block, and cancels then approves the permanent closure
dialog. JavaFX scene snapshots go to server/target/incident-ui until the next clean.

## Session boundary (DEV-04)

The default OCSF dispatcher has no authenticated user. All new routes fail closed.
The legacy single-ID GET_INCIDENT controller also denies access without an administrator.
The socket test supplies identities inside the test server only.

After integrating DEV-04, validate AuthenticatedPayload on every protected request.
Resolve the user with AuthenticationController.getSessionUser(payload.getSessionId()).
Pass the resolved User to RequestDispatcher.dispatch(Request, User) with a Request containing
the original request ID, type and payload.getData(). Reject expired sessions and inactive
accounts. Never deserialize a user as the session identity. Assignment.replacementId is
the proposed replacement, never the actor. Retain the service relationship and role checks.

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
and add nullable donations.transportAttemptId (binary UUID). Backfill the latest
attempt ID per donation, checking open holds against the outgoing volunteer and
incident. Resolve legacy holds missing a location before rollout. Hibernate update
alone cannot safely infer these migrations. Check any enum constraints for
TRANSPORTATION_DELAY before deployment.

## Interruption and assignment attempts

Use GET_INCIDENT_DONATIONS to obtain DonationChoice.attemptId, including null for
the first trip. Echo it as Interruption.expectedAttemptId. An interruption creates
the incident and its first attempt in one locked transaction. After collection,
coordinates are required. REPORT_FOOD_LOCATION is retired. A delay still uses
TransportReport and does not suspend the donation. Refresh choices after reassignment.

SUC-20 alternative B keeps RESERVED and the receiving organization. Send a null
point before pickup. The server uses the restaurant pickup, clears the outgoing
volunteer and accepts either direct or open reassignment. Offer.beforePickup
distinguishes a collection deadline from a delivery deadline. The new volunteer
collects via DEV-07. There is no physical transfer, outgoing contact or confirmation.
DEV-07 must allow a temporarily unassigned RESERVED donation and enforce its
current volunteer on pickup, including after cancellation or expiry.

### DEV-07 integration risk — stale transport attempts

DEV-07's current DonationLifecycle.releaseReservation clears the organization,
volunteer and assignment fields but does not know about Donation.transportAttemptId.
If an interrupted pre-pickup reservation is cancelled and the donation is reserved
again, an old offer can appear current when the new reservation also has no
volunteer. A delayed acceptance could then assign a driver from the previous
reservation to the new one.

When integrating DEV-07, invalidate the old attempt under the donation write lock
on cancellation, expiry, release and creation of a new reservation. Preserve the
incident and handover rows for audit. Use a fresh reservation identity or generation
to distinguish delayed requests across repeated reservations, even when the same
volunteer returns. Do not clear the current attempt on an ordinary handover within
the same reservation, where it protects against replayed interruption reports.

Add a cross-branch regression that interrupts before pickup, publishes an offer,
cancels and re-reserves the donation. Verify that the old offer is absent, old
assignment and acceptance requests fail, and only the new reservation can proceed.
This scenario depends on DEV-07 and is not covered by the standalone DEV-09 suite.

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

The current MessagePublisher is a stub. Connect the shared server publisher after merging
DEV-08. Publish only after a successful service return, outside DatabaseAdapter.execute.
Failed operations and rolled-back changes produce no events. A delivery failure after commit
must not make a successful mutation appear to have failed.

| Service return | Event and recipients |
| --- | --- |
| TransportationIncidentService.reportTransportationIncident | Before pickup notify the organization to reassign without suspension. After pickup use OR-87 and OR-88, DELIVERY_ON_HOLD to the receiving organization manager and accepted administrators. Include donation and incident IDs. |
| TransportationIncidentService.reportDelay | VOL-10, inform the receiving organization without changing the delivery status. |
| FoodSafetyService.reportFoodSafetyIncident | OR-28, FOOD_SAFETY_REPORT to accepted administrators. Retrieve sensitive details through the protected review route. |
| TransportationIncidentService.offerReplacement | OR-62, VOLUNTEER_TASK_OFFERED addressed individually to the returned eligible IDs. Include handover ID. The remote DonationEventNotifier.taskOffered broadcasts, so it needs targeted delivery here. |
| TransportationIncidentService.assignReplacement or acceptReplacement | OR-63, VOLUNTEER_ASSIGNED to the selected replacement with the handover ID. Only GET_HANDOVER_INFO supplies outgoing contact details after pickup. |

## Lifecycle and donation data

LC-DR-01 excludes ON_HOLD from new blocks. LC-11 restoration retains support for
previously stored suspended blocks. Restoration follows DEV-07's 8-minute restaurant,
9-minute organization and 15-minute confirmation windows using original timestamps.
The maximum delivery time still takes precedence. Expired post-pickup food is handled
as INCOMPLETE. DEV-07 owns the scheduler, reminder tracking and release of inactive
tasks without user interaction. Its initial assignment check must include pending
DEV-09 replacements under the same volunteer lock.

DEV-06 must supply handlingDeclaration, packaging, foodCondition, freshness and
StorageRequirement for administrative review and eligibility. The current model
contains no declaration fields, freezer capability, declared availability or service
area. Use the explicit refrigeration requirement until authoritative data is merged.
Do not infer frozen transport capability from refrigeration.
