# Course Waitlist

A bounded course enrollment service with a FIFO waitlist. One offering, fixed capacity,
in-memory storage, no database or authentication.

**Status:** project skeleton only (task T0). No business functionality is implemented yet.

## Requirements

- Java 21
- Maven 3.9+ (a Maven wrapper is also included)

## Build and test

```
mvn clean test
mvn clean package
```

If your default JDK is older than 21, point `JAVA_HOME` at a JDK 21 for the current shell only:

PowerShell:
```
$env:JAVA_HOME = "C:\path\to\jdk-21"
mvn -v        # confirm "Java version: 21.x"
mvn clean test
```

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
