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
| Java 21 | Application development |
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

1. Start MySQL Server.
2. Create a database for FoodRescue.
3. Configure the server database connection.
4. Apply the database initialization scripts when available.
5. Verify that the server can connect to the database.

The database connection requires the following values:

- Database host.
- Database port.
- Database name.
- Database username.
- Database password.

Use local configuration files or environment variables to store these values.

**Never commit database passwords, API keys or other credentials to GitHub.**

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

### Run the Client

1. Make sure that the server is active.
2. Verify the server host and port configuration.
3. Run the client entry-point class in IntelliJ IDEA.

If the JavaFX Maven plugin is configured, run the following command from the root directory:

```bash
mvn -pl client javafx:run
```

You can start multiple client instances to test communication between users.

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
Connect. It shows connection errors and allows retry or disconnection. Closing
the window closes the connection. This screen connects to OCSF; it does not
perform account login.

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
This stage uses Java object serialization for local or trusted peers; it does
not add authentication, encryption or an untrusted-input serialization policy.

Call `FoodRescueServer.shutdown()` or `close()` for graceful shutdown. It stops
accepting work, waits up to five seconds for accepted requests, interrupts
remaining work and closes all connections. The server entry point installs a
JVM shutdown hook. Client.close fails outstanding requests and closes its socket.
No DatabaseAdapter or entity changes are required for this communication stage.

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
