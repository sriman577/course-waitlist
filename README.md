# Course Waitlist

A bounded course enrollment service with a FIFO waitlist. One offering, fixed capacity,
in-memory storage, no database or authentication.

**Status:** project skeleton only (task T0). No business functionality is implemented yet.

## Requirements

- Java 21
- Maven 3.9+ (a Maven wrapper is also included)

## Build and test

Use the Maven Wrapper. It downloads the Maven version pinned in `.mvn/wrapper/maven-wrapper.properties` (3.10.2) on first use, so no local Maven install is needed.

PowerShell (Windows):
```
.\mvnw.cmd -v
.\mvnw.cmd clean test
.\mvnw.cmd clean package
```

macOS / Linux / Git Bash:
```
./mvnw -v
./mvnw clean test
./mvnw clean package
```

`mvn` also works if you have Maven 3.9+ installed.

### Selecting JDK 21

The build needs JDK 21. If your default JDK is older, point `JAVA_HOME` at a JDK 21 **for the current shell only**, then confirm it with `-v` (look for `Java version: 21.x`):

PowerShell:
```
$env:JAVA_HOME = "C:\path\to\jdk-21"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd -v
```

### Verified results

Last verified with Amazon Corretto 21.0.13.1 and Maven Wrapper (Maven 3.10.2), Spring Boot 3.5.16:

| Command | Result |
|---------|--------|
| `.\mvnw.cmd -v` | Maven 3.10.2, Java 21.0.13.1 |
| `.\mvnw.cmd clean test` | BUILD SUCCESS, 1 test run, 0 failures |
| `.\mvnw.cmd clean package` | BUILD SUCCESS, 1 test run, 0 failures, `target/course-waitlist-0.0.1-SNAPSHOT.jar` built |

The test output contains a Mockito/ByteBuddy warning about dynamic agent loading. It is harmless on JDK 21 and does not affect the result.

## Documentation

- [`docs/DESIGN.md`](docs/DESIGN.md): scope, requirements, domain model, API, invariants, concurrency.
- [`docs/LLD.md`](docs/LLD.md): classes, synchronization boundaries, test plan and task breakdown.

## Package layout

`com.example.coursewaitlist`

| Package | Responsibility |
|---------|----------------|
| `config` | Offering properties and bean wiring |
| `model` | Domain aggregate, result records, learner-id validation |
| `exception` | Domain exceptions and error codes |
| `repository` | In-memory repositories (used only by the service) |
| `service` | `EnrollmentService`, which owns the single lock |
| `dto` | HTTP request and response objects |
| `controller` | REST controllers and error translation |
