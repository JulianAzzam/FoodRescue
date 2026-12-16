# FoodRescue

FoodRescue is a food donation management system. It connects restaurants, organizations and volunteers to reduce food waste and distribute surplus food.

The system uses a client-server architecture. The client provides a graphical user interface. The server manages business logic, data storage and client communication.

## Project Status

The project is under development.

The first Minimum Viable Product (MVP) includes:

- User registration, authentication and account approval.
- Restaurant menu management.
- Donation creation and discovery.
- Donation assignment and transportation.
- Donation status management.
- Incident management.
- User notifications.

## Technology Stack

| Technology | Purpose |
|---|---|
| Java 25 | Application development |
| JavaFX | Graphical user interface |
| Maven | Build and dependency management |
| OCSF | Client-server communication |
| MySQL | Database |
| Hibernate ORM | Object-relational mapping |
| JUnit | Unit testing |
| Git and GitHub | Version control |
| Trello | Task management |

## Repository Structure

```text
FoodRescue/
├── client/
│   ├── src/
│   └── pom.xml
├── server/
│   ├── src/
│   └── pom.xml
├── common/
│   ├── src/
│   └── pom.xml
├── database/
├── docs/
├── pom.xml
├── .gitignore
└── README.md
```

### Client

Contains the JavaFX application.

The client handles user interaction and sends requests to the server through OCSF.

The client must not connect directly to the database.

### Server

Contains the server application, business logic and database access components.

The server processes client requests and returns responses.

### Common

Contains classes that the client and server use.

These classes can include:

- Shared entities.
- Data transfer objects.
- Enumerations.
- Request and response objects.
- Communication interfaces.

Do not add server-specific or client-specific dependencies to this module.

### Database

Contains database initialization scripts and schema files.

### Docs

Contains project documentation, UML diagrams and technical specifications.

## Prerequisites

Install the following software before you build the project:

- Java Development Kit (JDK) 25.
- Apache Maven.
- MySQL Server.
- Git.
- IntelliJ IDEA (recommended).

Verify the Java and Maven installations:

```bash
java -version
mvn -version
```

Make sure that Maven uses JDK 25.

## Installation

1. Clone the GitHub repository.

```bash
git clone https://github.com/JulianAzzam/FoodRescue
```

2. Open the project directory.

```bash
cd FoodRescue
```

3. Open the root `pom.xml` in IntelliJ IDEA as a Maven project.

4. Select JDK 25 as the project SDK.

5. Reload the Maven projects.

6. Build the project.

```bash
mvn clean install
```

Make sure that Maven reports `BUILD SUCCESS`.

## Database Configuration

Stage 1 uses JDK 25, Hibernate ORM 7.4.17.Final, Jakarta Persistence 3.2.0 and
MySQL Connector/J 26.10.0. Hibernate 7.4 supports Java 25 and Persistence 3.2;
Connector/J 26.10 requires MySQL **8.4 or newer** and Java 8 or newer.
See [Hibernate compatibility](https://hibernate.org/orm/releases/7.4/) and
[Connector/J compatibility](https://dev.mysql.com/doc/connector-j/en/connector-j-versions.html).

1. Start a local MySQL 8.4+ instance.
2. Create the database before starting Hibernate:

   ```sql
   CREATE DATABASE foodrescue CHARACTER SET utf8mb4;
   ```

3. Provision a local database account with SELECT, INSERT, UPDATE, DELETE, CREATE,
   ALTER, INDEX and REFERENCES privileges on this database. Schema updates require
   DDL privileges; use a dedicated development database.
4. Copy `.env.example` to `.env` as a local reference and replace the placeholders.
   Both `.env` and `.env.*` are ignored, except `.env.example`.
   **The application does not automatically load .env files.** Export the variables
   into the process environment, or configure them in the IDE run configuration:

   | Variable | Example / purpose |
   |---|---|
   | `DB_HOST` | `localhost` (hostname or IPv4 address) |
   | `DB_PORT` | `3306` |
   | `DB_NAME` | `foodrescue` (letters, digits and underscores) |
   | `DB_USERNAME` | Your local account name |
   | `DB_PASSWORD` | Your local account password |

   All five values are required. Never commit real credentials.

5. Build from the repository root and run the standalone initialization check:

   ```powershell
   mvn.cmd -B -ntp clean install
   mvn.cmd -pl server org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.foodrescue.server.persistence.DatabaseSmokeTest"
   ```

   On other platforms use `mvn` in place of `mvn.cmd`. Alternatively run
   `com.foodrescue.server.persistence.DatabaseSmokeTest` in the IDE with the
   Server module runtime classpath and the five environment variables.

The Server's `DatabaseConfiguration.fromEnvironment()` constructs
`jdbc:mysql://DB_HOST:DB_PORT/DB_NAME` and supplies the URL, username and password
as properties to `Persistence.createEntityManagerFactory("foodrescue", properties)`.
Credentials are never stored in Common or Client. The Server persistence unit
explicitly registers Common's persistent types and the existing server com.foodrescue.server.persistence.Notification.

The local setting is `hibernate.hbm2ddl.auto=update`. Initialization connects to
MySQL and creates or updates tables; it does not create the database itself.
Schema errors abort startup. The smoke check then runs `SELECT 1`, validates the
schema and closes its EntityManager and EntityManagerFactory. No transactions,
CRUD adapter, repositories or communication logic are introduced. Do not change
the schema setting to `create` or `create-drop` against existing databases.
Use reviewed migrations for future production deployments.

### Database Schema Compatibility (DEV-04)

DEV-04 changes the database schema in two ways:

- UUID-based primary and foreign keys now use `CHAR(36)` instead of `BINARY(16)`.
- The `users` table includes a non-null `userRole` discriminator column.

Existing databases created before these changes are not directly compatible
with the new mappings. Hibernate's automatic schema update must not be
relied upon to migrate existing UUID values or populate user roles.

For local development, create a fresh database and update `DB_NAME` in the
server environment variables. For example:

```sql
CREATE DATABASE IF NOT EXISTS foodrescue_v2 CHARACTER SET utf8mb4;
GRANT ALL PRIVILEGES ON foodrescue_v2.* TO 'foodrescue'@'localhost';
```

The database account in this example assumes an existing local MySQL
account named `foodrescue`.

Set `DB_NAME=foodrescue_v2` and restart the server.
Hibernate generates the updated schema automatically.

Preserve the previous database if it contains useful data.
Existing records require an explicit migration, which is not provided
by DEV-04.

### Persistence Model

- `User` is an abstract entity with JOINED inheritance. Common account data is
  in `users`; `restaurants`, `organizations`, `volunteers` and `admins`
  each reference `users.id` through their primary key.
- The `users` table contains a non-null `userRole` discriminator column.
    Hibernate automatically assigns ADMIN, RESTAURANT, ORGANIZATION or
    VOLUNTEER according to the concrete entity subclass.
- `FoodItem` is a mapped superclass, with no table. `MenuItem` and
  `DonationItem` independently store their inherited attributes. Food string
  lists are copied on construction and assignment, so sharing constructor inputs
  does not couple menu and donation snapshots. There is no MenuItem-to-DonationItem FK.
- `Address`, `Location` and `OrganizationPreferences` are embedded value
  objects. Pickup and dropoff location columns have separate prefixes.
  `Storage` and `Vehicle` retain their existing identity and are entities.
- Existing caller-supplied UUIDs are preserved. If absent, a pre-persist
  callback assigns `UUID.randomUUID()` (v4). Menu has a UUID generated
  on construction, as it needs an identity for item FKs.
  Java entity identifiers remain of type UUID. All UUID-based primary
  and foreign key columns use CHAR(36) for human-readable storage.
- Enums use STRING. Element collections have order columns; mapped collections are lazy.
  The only cascade operations are PERSIST and MERGE for menu/items,
  donation/items, restaurant/menu, organization/storage and volunteer/vehicle.
  There are no REMOVE cascades or orphan removal.
- Account email is non-null and unique. Organization join code and vehicle
  license plate are unique when present. These uniqueness rules assume codes
  identify one organization and plates identify one vehicle; other nullable
  attributes retain their existing optionality.

### Foreign Keys and Ownership

| Foreign key | Mapping |
|---|---|
| `restaurants.id`, `organizations.id`, `volunteers.id`, `admins.id` -> `users.id` | JOINED subclass identity |
| `restaurants.menu_id` -> `menus.id` | Lazy one-to-one; unique FK |
| `menu_items.menu_id` -> `menus.id` | Required many-to-one; Menu.items is inverse one-to-many |
| `donation_items.donation_id` -> `donations.id` | Required many-to-one; Donation.items is inverse one-to-many |
| `donations.restaurant_id` -> `restaurants.id` | Lazy many-to-one |
| `donations.organization_id` -> `organizations.id` | Optional lazy many-to-one |
| `donations.volunteer_id` -> `volunteers.id` | Optional lazy many-to-one |
| `volunteers.organization_id` -> `organizations.id` | Organization.volunteers owns a unidirectional one-to-many |
| `organizations.storage_id` -> `storages.id` | Lazy one-to-one; unique FK |
| `volunteers.vehicle_id` -> `vehicles.id` | Lazy one-to-one; unique FK |
| `notifications.to_user_id`, `notifications.from_user_id` -> `users.id` | Lazy many-to-one, no user cascades |
| Collection table owner columns -> entity `id` | String and enum element collections |

Donation retains its public UUID constructor/accessors. To preserve that existing
API without creating partial User entities, its UUID fields own the FK writes;
the corresponding associations are read-only views of the same columns. There is
one physical column per FK. After an ID setter changes a FK, reload/refresh the
Donation before navigating its association (the setter clears the previous view).
This is a deliberate compatibility exception to avoiding duplicate ID/association
fields. Organization and volunteer assignment, dropoff locations and lifecycle
timestamps remain nullable.

Use `addItem`, `removeItem`, `setItems` or the item's owner setter to update
Menu/Donation ownership. Collection getters are unmodifiable views; both sides
are kept consistent. Removing an item does not delete it. Because an item must
have an owner, reassign it or explicitly delete it in a future persistence layer
before flushing a removal. Menu/Donation item iteration order is not persisted;
string and preference lists preserve their order. No business stubs are implemented.

The one-to-one menu, storage and vehicle mappings assume exclusive ownership
from the model's singular attributes. Organization.volunteers assumes a volunteer
belongs to at most one organization; there is no reciprocal organization attribute
on Volunteer and none is invented. Donation restaurant IDs stay nullable because
the existing model imposes no validation; whether every donation must have a
restaurant should be confirmed before tightening that constraint.

### Expected Tables

Entity tables: `users`, `restaurants`, `organizations`, `volunteers`, `admins`,
`menus`, `menu_items`, `donations`, `donation_items`, `storages`, `vehicles`,
`notifications`.

Element collection tables: `MenuItem_allergens`, `MenuItem_ingredients`,
`DonationItem_allergens`, `DonationItem_ingredients`,
`organization_accepted_categories`, `organization_excluded_allergens`,
`organization_preferred_assignment_modes`. MySQL table name casing may vary
with the server's `lower_case_table_names` setting. No FoodItem or value object tables
are generated.

### Unresolved Models and Communication Concerns

There is no Incident or RegistrationRequest entity in this repository, so no
invented tables or relationships are added. RegistrationForm is an input object,
contains a raw password and has no User association; it is deliberately not
persisted. Controllers, subscribers, publisher and com.foodrescue.server.persistence.DatabaseAdapter remain
infrastructure classes.

DEV-04 introduces serializable communication DTOs for registration,
authentication, session management and administrator operations.

Domain entities are not directly transmitted over OCSF.
Hibernate lazy proxies and persistent collections can cause detached access
errors, unexpectedly load large graphs, and introduce cycles through item owners.

Do not send live managed entity graphs directly over OCSF.
Use serializable DTOs containing only the required information.

### Stage 1 Validation

- `mvn.cmd -B -ntp clean install` succeeds for Common, Client and Server on JDK 25.
- A temporary offline bootstrap initializes all 12 entity mappings and generates
  the 19 expected table definitions and their foreign keys without database access.
  The temporary bootstrap source was removed after validation.
- The standalone database smoke entry point rejects missing configuration with
  `Required environment variable is missing: DB_HOST`. Live MySQL connectivity was not verified during Stage 1.

During DEV-04, MySQL connectivity, schema generation, account persistence,
readable UUID storage and user role discrimination were successfully
verified against a local MySQL instance.

## com.foodrescue.server.persistence.DatabaseAdapter Usage

DatabaseAdapter is located in the Server module under the
com.foodrescue.server.persistence package.

Do not expose it to Client. Configure all required database environment
variables before starting FoodRescueServer.

The public API is:

```java
public static com.foodrescue.server.persistence.DatabaseAdapter getInstance();
public <T> T execute(Function<EntityManager, T> operation);
public <T> T create(T entity);
public <T> T read(Class<T> entityClass, UUID id);
public <T> List<T> readAll(Class<T> entityClass);
public <T> T update(T entity);
public <T> boolean delete(Class<T> entityClass, UUID id);
public void close();
```

Singleton initialization is lazy and synchronized. FoodRescueServer explicitly
initializes the singleton during startup, before accepting client connections.

All callers receive the same adapter and EntityManagerFactory.
Each operation creates its own EntityManager and resource-local transaction.
Operations can run concurrently.

### CRUD Operations

Use existing mapped entity classes:

```java
com.foodrescue.server.persistence.DatabaseAdapter database = com.foodrescue.server.persistence.DatabaseAdapter.getInstance();
Vehicle vehicle = database.create(new Vehicle(null, "Van", 200, false, "DEMO-001"));
Vehicle found = database.read(Vehicle.class, vehicle.getId());
List<Vehicle> vehicles = database.readAll(Vehicle.class);
found.setCapacityKg(300);
Vehicle merged = database.update(found);
boolean removed = database.delete(Vehicle.class, merged.getId());
```

`create` uses persist and preserves the entity's UUID strategy. `read` returns
null when no entity exists. `readAll` uses the Criteria API and returns an empty
list when no entities exist. `update` returns the result of merge, which can be
a different object. Merge can insert a new entity; it is not an update-only
operation. `delete` returns false when no entity exists.

Controllers must check permissions and business rules before each operation.
A generic delete method does not give permission to delete historical records.
Foreign key and other database constraint failures propagate to the caller.

### Custom Queries and Atomic Operations

Use parameters for values. Never build queries from untrusted input:

```java
List<Donation> donations = database.execute(entityManager ->
        entityManager.createQuery(
                        "select donation from Donation donation where donation.status = :status",
                        Donation.class)
                .setParameter("status", DonationStatus.AVAILABLE)
                .getResultList());
```

Use the supplied EntityManager for all work in one transaction. Criteria queries
and JPA locks are available through this manager:

```java
database.execute(entityManager -> {
    Vehicle managed = entityManager.find(
            Vehicle.class, vehicleId, LockModeType.PESSIMISTIC_WRITE);
    if (managed == null) {
        throw new IllegalArgumentException("Vehicle does not exist");
    }
    managed.setCapacityKg(300);
    entityManager.persist(new Storage(null, 500, 0, true, false, 4));
    return null;
});
```

The adapter commits only after the callback succeeds. If the callback, begin or
commit fails, the adapter rolls back an active transaction and rethrows the
original failure. Rollback and manager-close failures are attached as suppressed
exceptions when another failure already exists. A close failure after a successful
commit propagates, although the data is already committed; do not retry blindly.

Do not call CRUD methods or `execute` inside an execute callback. Nested calls
are rejected. Do not close the supplied EntityManager or manage its transaction.
Do not pass it to another thread or retain it for later work.

### Detached Data and Shutdown

Entities returned by CRUD or execute are detached after the manager closes.
Changes to a detached entity do not reach the database until merge. Access needed
lazy relationships inside execute. For example, materialize a list of names:

```java
List<String> itemNames = database.execute(entityManager ->
        entityManager.find(Menu.class, menuId).getItems().stream()
                .map(MenuItem::getName)
                .toList());
```

Handle a missing Menu before accessing its items in application code. Return
materialized data, not a query or stream that needs an open EntityManager.
Do not send managed entity graphs, lazy proxies or persistent collections through
OCSF. Prepare the permitted response data while the manager is open. Existing
serialization concerns still apply; relationships remain lazy.

At server shutdown, stop accepting requests and drain the request workers. Then
call `database.close()` from the lifecycle thread. A fair read/write lock lets
active database operations finish before the factory closes. Waiting and later
operations are rejected after close. Close is idempotent, and the singleton does
not reopen. Calling close inside a callback is rejected.

FoodRescueServer provides a shutdown method that stops accepting requests,
drains request workers and closes client connections.

JVM shutdown hooks are registered for both FoodRescueServer and DatabaseAdapter.
Forced process termination cannot be relied upon to execute shutdown hooks.

### Adapter Tests

Run the build and tests from the repository root:

```powershell
mvn.cmd -B -ntp clean verify
```

The integration suite reuses the production persistence unit and mapped entities
with a randomly named H2 in-memory database. H2 and JUnit are test-only
dependencies. The suite supplies its factory through a package-private
initialization overload. Production callers use the public getInstance method
and the existing environment configuration.

Tests do not read development database credentials or connect to MySQL.
The create-drop schema setting is used only for the isolated in-memory database.
Coverage includes concurrent singleton initialization, CRUD, missing entities,
rollback, atomic operations, constraints, queries, locking, detached results,
manager cleanup, concurrent operations and coordinated shutdown. Separate failure
tests verify rollback, commit and resource-cleanup exception handling.

These tests do not verify MySQL-specific SQL, collation or locking behavior.
Run the Stage 1 smoke check against a configured local MySQL instance to verify
connectivity and schema initialization.

## Dependency Management

The project uses Maven to manage dependencies.

Each module has a separate `pom.xml` file. The root `pom.xml` contains shared project configuration.

### Add a Dependency

1. Identify the module that requires the dependency.
2. Find the dependency in Maven Central.
3. Open the `pom.xml` file of the module.
4. Add the dependency to the `dependencies` section.
5. Reload the Maven projects.
6. Build the project to verify the change.

Example:

```xml
<dependency>
    <groupId>group-id</groupId>
    <artifactId>artifact-id</artifactId>
    <version>version</version>
</dependency>
```

### Dependency Rules

- Add JavaFX dependencies to the client module.
- Add Hibernate and MySQL dependencies to the server module.
- Add shared dependencies to the applicable module.
- Use the parent POM to manage shared dependency versions.
- Do not add unused dependencies.
- Inform the team before you add or change a major dependency.

Do not add external JAR files manually when Maven can manage them.

## Build the Project

Run the following command from the root project directory:

```bash
mvn clean install
```

This command builds and tests all Maven modules.

To build a specific module and its required modules:

```bash
mvn -pl server -am clean install
```

To build the client:

```bash
mvn -pl client -am clean install
```

## Run the Application

Start the components in this order:

1. MySQL database.
2. FoodRescue server.
3. FoodRescue client.

### Run the Server

1. Make sure that MySQL Server is active.
2. Verify the database configuration.
3. Open the server module in IntelliJ IDEA.
4. Run the server entry-point class.
5. Make sure that the server starts without errors.

The server initializes Hibernate and the database connection before
accepting client connections.

Wait until the following messages appear in the server console:

- Database initialized successfully.
- FoodRescue server listening on localhost:3000

Missing database environment variables, incorrect database credentials
and schema initialization failures must be resolved before the server
can accept client requests.

### Run the Client

1. Make sure that the server is active.
2. Verify the server host and port configuration.
3. Run the client entry-point class in IntelliJ IDEA.

If the JavaFX Maven plugin is configured, run the following command from the root directory:

```bash
mvn -pl client javafx:run
```

You can start multiple client instances to test communication between users.

### Donation creation and discovery (DEV-06)

For an isolated demo, run `DonationDemo.main()` in IntelliJ from
`server/src/test/java` with the server test classpath and JDK 25. This starts
a loopback OCSF server, a JavaFX client and an in-memory H2 database. Closing
the window discards the sample data. No MySQL credentials are needed.

1. In **Restaurant**, select one or more dishes and enter the quantity and kg
   per unit. Use local times in `YYYY-MM-DD HH:mm` format. Choose a future
   latest pickup and a later consumption deadline.
2. Enter a delivery duration in minutes, complete the food and storage fields
   and select **Publish donation**.
3. Switch to **Organization** to browse all available donations. Filter by
   **Dessert** and select **Apply / Refresh** to find the sample apple tart.
4. To run the optional JavaFX integration check, pass `--check` to
   `DonationDemo` on a desktop with JavaFX support. Look for
   `Donation UI check passed`. This is separate from the Maven unit tests.

### Signed-in donation flow (DEV-06 and DEV-07)

Connect ClientApp to the server and sign in with an approved account.
Use **Back to dashboard** to switch screens and **Refresh** to see other users' actions.

- Restaurants use **Manage my menu**, then **Create donation**. Pickup details are
  optional. A custom address or landmark overrides the saved pickup point or registration address. Open **Deliveries**
  to offer delivery to an organization or confirm departure and arrival.
- Organizations use **Find donations** to reserve an eligible donation.
  **Reservations and deliveries** lists offers and reservations. Assign an approved
  member, accept restaurant delivery, cancel before pickup, or confirm receipt.
  Missing preferences or storage do not block claims. Configured dietary and storage restrictions still apply.
- Volunteers use **Deliveries** to accept open assignments and confirm pickup
  and arrival for their assigned donations.

The server checks the session, role and assignment. A still-valid cancelled
reservation returns to the available list. Delivery requires both arrival and receipt.
Existing databases must use CHAR(36) for donation_items.source_menu_item_id,
consistent with the configured UUID mapping.

## OCSF Communication
Build all modules and run the socket integration tests:

```powershell
mvn.cmd -B -ntp clean install
```

Start the client:

```powershell
mvn.cmd -pl client javafx:run
```

The first screen asks for the server host and port. Enter the address and select
Connect. It shows connection errors and allows retry.

After a successful connection, the client displays the login screen.
Users can log in or navigate to the registration screen.

Closing the application closes the connection. If the connection is lost,
the client clears its local session information and returns to the
server connection screen.

`SERVER_HOST` is the server bind address and the client's destination host.
The default is `localhost`; the default port is `3000`. Set the variables
separately for each process. For a remote client, use the server's reachable
address. The server can bind to `0.0.0.0` to accept connections on all IPv4
interfaces. Constructors also accept explicit host and port values; server port
0 selects an available port for tests. These values are process environment
variables; the application does not automatically load a .env file.

Each Request has a UUID v4. Its Response has the same UUID. Concurrent requests
can complete in any order. Use a new UUID for each request; duplicate pending
UUIDs are rejected. `send` returns a CompletableFuture and has a 10-second
default timeout. An overload accepts a Duration. Timeout or cancellation removes
the pending correlation but does not cancel work already accepted by the server.
Ignore late responses. Do not reuse request IDs or block the OCSF reader thread
with future callbacks. Use asynchronous callbacks for slow application work.

Application errors use `response.isSuccess()` and `response.getError()`.
Transport errors, timeouts and disconnections complete pending futures
exceptionally. After disconnection, create a new FoodRescueClient and connect
again. Do not use the inherited raw send/open methods for application requests.

Use serializable communication data as payloads. Existing domain entities are
not made serializable; controller results need explicit communication data
before those routes can return real domain information. Lists are copied and
their elements are checked for serializability. Do not send Hibernate-managed
entities or proxies over OCSF.

OCSF uses one socket reader per client. A server worker pool runs dispatcher
calls outside OCSF's global receive lock, and writes are synchronized per
connection. Controller implementations must be safe for concurrent calls.
Malformed messages close that client connection. Other clients stay connected.
Connection and serialization handshakes have five-second timeouts; normal socket
reads wait for messages. A failed peer handshake does not stop the listener.
Communication uses Java object serialization and is intended for local
or trusted development environments.

DEV-04 adds application-level authentication, session management and
role-based authorization for authentication-related operations.

Transport encryption and an untrusted-input serialization policy
are not implemented.

Call `FoodRescueServer.shutdown()` or `close()` for graceful shutdown. It stops
accepting work, waits up to five seconds for accepted requests, interrupts
remaining work and closes all connections. The server entry point installs a
JVM shutdown hook. Client.close fails outstanding requests and closes its socket.
No DatabaseAdapter or entity changes are required for this communication stage.

## Authentication, Registration and Account Approval (DEV-04)

### Supported User Roles

| Role | Registration method |
|---|---|
| ADMIN | Manual database provisioning |
| RESTAURANT | Application registration |
| ORGANIZATION | Application registration |
| VOLUNTEER | Application registration |

Newly registered users receive the `IN_PROGRESS` account status and cannot log in until an administrator approves their registration.

Administrators can retrieve pending registration requests, inspect applicant details, approve registrations and reject registrations.

Volunteers may optionally provide an organization code during registration to associate themselves with an existing organization.

### Administrator Provisioning

Administrator registration through the application is intentionally unsupported. Administrator accounts must be created manually by an authorized database operator.

Start the server at least once to generate the database schema before running the following SQL.

The following example creates a local development administrator.
The example credentials are strictly for classroom testing.
The current authentication implementation is not intended for production use.

```sql
START TRANSACTION;

SET @admin_id = UUID();

INSERT INTO users (
    id,
    userRole,
    accountStatus,
    city,
    country,
    postalCode,
    stateOrRegion,
    street,
    createdAt,
    email,
    name,
    passwordHash,
    phoneNumber,
    updatedAt
) VALUES (
    @admin_id,
    'ADMIN',
    'ACCEPTED',
    'Haifa',
    'Israel',
    '1234567',
    'North',
    'Test Street',
    NOW(),
    'admin@foodrescue.com',
    'Administrator',
    SHA2('Rescue123', 256),
    '0501234567',
    NOW()
);

INSERT INTO admins (id) VALUES (@admin_id);

COMMIT;
```

Run these statements against the database configured in `DB_NAME`. If either insert fails, roll back the transaction instead of committing.

Both records are required because the persistence model uses JOINED inheritance.

### Authentication Requests

| Request type | Payload |
|---|---|
| `REGISTER` | `RegistrationForm` |
| `LOGIN` | `LoginRequest` |
| `LOGOUT` | `AuthenticatedPayload` |
| `GET_REGISTRATION_REQUESTS` | `AuthenticatedPayload` |
| `APPROVE_REGISTRATION` | `AuthenticatedPayload` containing the applicant UUID |
| `REJECT_REGISTRATION` | `AuthenticatedPayload` containing `RejectRegistrationRequest` |

Successful login returns a `LoginResponse` containing the session ID, user ID, user name and user role.

### Integrating Authenticated Operations

The client stores the current authenticated session in `ClientApp`.

Controllers can retrieve it using:

```java
app.getCurrentSession()
```

Authenticated requests should carry the session ID through `AuthenticatedPayload`.

Example:

```java
AuthenticatedPayload payload = new AuthenticatedPayload(
    app.getCurrentSession().getSessionId(),
    null
);

Request request = new Request(
    RequestType.GET_REGISTRATION_REQUESTS,
    payload
);
```

The second argument of `AuthenticatedPayload` contains any additional serializable data required by the operation.

Server-side handlers must validate the session and verify the user's permissions before executing protected business operations.

Client-side role checks and hidden GUI controls are not substitutes for server-side authorization.

### Client Navigation and Logout

`ClientApp.showAuthenticatedView()` selects the appropriate dashboard after successful login.

Administrators use `AdminView`. Restaurants, organizations and volunteers use the shared `DashboardView`, which displays their account information and provides an integration point for role-specific business functionality.

All authenticated screens should use the centralized logout method:

```java
app.logout();
```

Logout invalidates the server-side session and clears the client's local session information following successful server confirmation.

### MVP Limitations

- Passwords are hashed using unsalted SHA-256 for classroom development. Production deployments require a dedicated password hashing algorithm such as Argon2id.
- Sessions are stored in server memory and do not automatically expire.
- Administrator accounts are manually provisioned by design.
- Rejection reasons are required but are not currently persisted.
- Role-specific business functionality is integrated through separate development tasks.
- Existing business operations must be integrated with the authentication and authorization infrastructure as applicable.
- Network communication is intended for trusted development environments and does not provide transport encryption.

## Testing

Run all tests:

```bash
mvn test
```

Run tests for a specific module and its required modules:

```bash
mvn -pl server -am test
```

Test your changes before you open a Pull Request.

Add unit tests for business logic. Add integration tests for operations that use multiple system components.

## Architecture Rules

The project uses Boundary, Control and Entity classes.

| Class Type | Responsibility |
|---|---|
| Boundary | User interaction |
| Control | Use-case coordination |
| Entity | Domain data and related business rules |

Follow these rules:

- Use OCSF for client-server communication.
- Access the database through the server.
- Keep business logic separate from the graphical user interface.
- Use Hibernate for data persistence.
- Use UUID version 4 for entity identifiers where necessary.
- Use shared classes to maintain communication consistency.
- Update the UML diagrams when you change the system design.

## Development Workflow

The repository uses the following branches:

| Branch | Purpose |
|---|---|
| `main` | Stable application versions |
| `develop` | Development integration |
| `feature/*` | New functionality |
| `fix/*` | Defect corrections |
| `refactor/*` | Code improvements |

### Start a Task

1. Select your assigned task in Trello.
2. Get the latest changes from `develop`.
3. Create a branch for the task.
4. Implement the required changes.
5. Test the changes.
6. Open a Pull Request to `develop`.
7. Request a review from another team member.
8. Correct the issues found during the review.
9. Merge the approved Pull Request.
10. Update the task in Trello.

### Branch Names

Use descriptive branch names.

```text
feature/dev-01-user-models
feature/dev-05-menu-management
fix/donation-status-validation
```

### Commit Messages

Use the Conventional Commits format.

```text
feat: add donation creation
fix: correct donation status validation
refactor: simplify database access
test: add registration tests
docs: update class diagram
chore: update Maven dependencies
```

Each commit must contain a related set of changes.

### Pull Requests

Each Pull Request must:

- Refer to the related Trello task.
- Describe the changes.
- Include the applicable tests.
- Pass the Maven build.
- Receive approval from another team member.

Do not push changes directly to `main` or `develop`.

## Code Standards

- Follow Java naming conventions.
- Use descriptive names.
- Give each class a clear responsibility.
- Remove unused code and imports.
- Avoid duplicate code.
- Handle exceptions correctly.
- Use comments to explain complex logic.
- Keep methods focused on a specific operation.
- Inform the team before you change shared interfaces.

## Design and Documentation

The system design and implementation develop together.

Keep the following documents up to date:

- Class diagrams.
- Sequence diagrams.
- Activity diagrams.
- Requirements and use cases.
- Database schema.
- Technical decisions.

Discuss significant design changes with the team before implementation.

Do not change business rules without team approval.

## Troubleshooting

| Problem | Recommended Action |
|---|---|
| Maven build fails | Verify the JDK version and reload Maven. |
| Dependency cannot be found | Verify the dependency coordinates in the POM file. |
| Database connection fails | Verify the database configuration and server status. |
| Client cannot connect | Verify the OCSF server address, port and status. |
| JavaFX application does not start | Verify the JavaFX dependencies and entry-point configuration. |
| Shared class cannot be found | Build the project from the root directory. |

## Project Management

Use Trello to manage development tasks.

Use GitHub to manage source code, branches and Pull Requests.

Inform the team of problems that prevent you from completing a task.

## Contributors

FoodRescue is a Software Engineering course project at the University of Haifa.

Developed by Team 5.

## License

The project license is not yet defined.
