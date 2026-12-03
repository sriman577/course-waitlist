# Course Waitlist

A bounded course-enrollment service with a first-in, first-out waitlist, built with Java 21 and
Spring Boot 3.5. It manages **one** course offering with a fixed number of seats. A learner who has
completed the prerequisite is enrolled while seats are free and is otherwise queued in arrival order.
When an enrolled learner drops, the earliest eligible waiting learner is promoted automatically.

Storage is in memory. There is no database, no authentication and no frontend.

## Status

The service is implemented end to end: domain rules, REST API and production configuration. In
[`docs/LLD.md`](docs/LLD.md), application tasks T0 to T9 are complete, and T10 completed the
documentation reconciliation.

**Verified test run.** On 2026-12-04, `.\mvnw.cmd clean test` ran **491 tests, 0 failures, 0 errors,
0 skipped** (BUILD SUCCESS), on Amazon Corretto 21.0.13.1 with the Maven Wrapper (Apache Maven 3.10.2)
and Spring Boot 3.5.16. It ran on former commit `c5d5373` (since squashed into the final commit when history was rewritten) plus documentation changes that were not yet
committed. Later documentation wording edits were not part of that run. No Java source, test, build
configuration or `application.properties` changed after it. This records one run and is not a
guarantee, so run the tests to confirm the state of your own checkout.

**Code versus documentation commits.** The last commit that changed Java source or `pom.xml` is
`6f867b1` (T9). Every later commit changes only documentation (`git diff 6f867b1 HEAD -- src pom.xml`
is empty), so the 491-test figure describes the same code throughout.

## Prerequisites

- **JDK 21.** The build sets `java.version` to 21.
- **Nothing else to install.** The Maven Wrapper downloads Maven 3.10.2 on first use (this needs
  internet access once). There is no database, no Docker and no other service.

The commands below use the Maven Wrapper, which is what was verified for the current code. A locally
installed Maven 3.9+ should also work with `mvn` in place of `.\mvnw.cmd`, but that was only checked on
the original project skeleton, not on the current code.

## Build and test

PowerShell (Windows):

```powershell
.\mvnw.cmd -v
.\mvnw.cmd clean test
.\mvnw.cmd clean package
```

`-v` must report `Java version: 21.x`. If your default JDK is older, point `JAVA_HOME` at a JDK 21
**for the current shell only**:

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-21"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd -v
```

The test output contains a Mockito/ByteBuddy warning about dynamic agent loading. It is harmless on
JDK 21 and does not affect the result.

## Run

```powershell
.\mvnw.cmd clean package
java -jar target\course-waitlist-0.0.1-SNAPSHOT.jar
```

**The `java` that runs the jar must be JDK 21.** The jar is compiled for Java 21, and an older runtime
refuses to start it with `UnsupportedClassVersionError ... compiled by a more recent version of the
Java Runtime`. Setting `JAVA_HOME` for Maven does not change which `java` a bare `java` command finds
on your `PATH`. Check with `java -version`. If it is older than 21, put JDK 21 first on the `PATH` for
the current shell, or call it by its full path:

```powershell
$env:Path = "C:\path\to\jdk-21\bin;$env:Path"
# or: & "C:\path\to\jdk-21\bin\java.exe" -jar target\course-waitlist-0.0.1-SNAPSHOT.jar
```

The application listens on port 8080 unless you override it, for example
`java -jar target\course-waitlist-0.0.1-SNAPSHOT.jar --server.port=9090`. When it runs in the
foreground of a terminal, Ctrl+C stops it as for any Java process. (That was not exercised here, because
the checks in this project ran non-interactively.)

To run it in the background and stop it later, which is the form that was exercised:

```powershell
$app = Start-Process -FilePath java -ArgumentList '-jar','target\course-waitlist-0.0.1-SNAPSHOT.jar' -PassThru -WindowStyle Hidden
# ... use the API ...
Stop-Process -Id $app.Id
```

A process started this way has no console, so a failed startup is silent. If the API does not answer,
run the jar in the foreground to see the startup report.

## Configuration

The offering is configured by three properties in `src/main/resources/application.properties`:

```properties
course.offering.id=CS-101
course.offering.capacity=30
course.offering.prerequisite=JAVA-101
```

| Property | Meaning | Rule |
|----------|---------|------|
| `course.offering.id` | Identifier of the one offering | Must not be blank |
| `course.offering.capacity` | Number of seats | A whole number, at least 1 |
| `course.offering.prerequisite` | Course code a learner must have completed | Must not be blank |

There are no defaults in the code: all three must be set.

**Changing the values.** Edit `application.properties` and rebuild, or override a value for one run on
the command line, for example:

```powershell
java -jar target\course-waitlist-0.0.1-SNAPSHOT.jar --course.offering.capacity=2
```

The values are read once at startup. The capacity is fixed for as long as the process runs.

### Invalid configuration

If the configuration is invalid, the application does not start. It prints a startup report and exits
with code 1.

The readable report below comes from a small custom Spring Boot `FailureAnalyzer`
(`OfferingConfigurationFailureAnalyzer`, about 30 lines, registered in `META-INF/spring.factories`). It
only changes how a rejected offering configuration is **presented** at startup. Without it the
application would still refuse to start, but for most rejected values the operator would see a raw
stack trace instead of this report. It is optional infrastructure and does not affect enrollment
behaviour.

A value the offering rejects (for example `--course.offering.capacity=0`) gives:

```
APPLICATION FAILED TO START
***************************

Description:

The course offering is configured incorrectly: capacity must be at least 1

Configured values:
    course.offering.id = "CS-101"
    course.offering.capacity = 0
    course.offering.prerequisite = "JAVA-101"

Action:

Correct the course.offering.* properties (for example in application.properties). A property that is not set is bound as null for id and prerequisite, and as 0 for capacity.
```

A capacity that is not a whole number (for example `--course.offering.capacity=abc`) is reported by
Spring Boot itself, naming the property and the value:

```
APPLICATION FAILED TO START
***************************

Description:

Failed to bind properties under 'course.offering.capacity' to int:

    Property: course.offering.capacity
    Value: "abc"
    Origin: "course.offering.capacity" from property source "commandLineArgs"
    Reason: failed to convert java.lang.String to int (caused by java.lang.NumberFormatException: For input string: "abc")

Action:

Update your application's configuration
```

## API

All endpoints are under `/api/v1` and use JSON. A learner id is 1 to 64 characters from `A-Z`, `a-z`,
`0-9`, `_` and `-`. It is never trimmed or normalized: an id with spaces is rejected.

| Method | Path | Purpose | Success |
|--------|------|---------|---------|
| `GET` | `/offering` | Capacity, enrolled count, waitlist length, prerequisite | 200 |
| `PUT` | `/learners/{learnerId}/prerequisite` | Record whether the learner completed the prerequisite. **Setup/simulation only.** | 200 |
| `POST` | `/enrollments` | Enroll, or join the waitlist | 201 newly enrolled, 202 newly waitlisted, 200 duplicate request |
| `GET` | `/enrollments/{learnerId}` | The learner's status and waitlist position | 200 |
| `DELETE` | `/enrollments/{learnerId}` | Drop an enrollment or a waitlist entry | 200 |

**Application errors** are the ones the service raises and `GlobalExceptionHandler` translates. They
always have the shape `{"code": ..., "message": ..., "timestamp": ...}`, where the timestamp is
ISO-8601 text:

| Situation | HTTP | `code` |
|-----------|------|--------|
| Invalid learner id (in the body or the path) | 400 | `INVALID_LEARNER_ID` |
| Malformed JSON, a missing body, or a missing or non-boolean `completed` | 400 | `MALFORMED_REQUEST` |
| Learner has not completed the prerequisite | 422 | `PREREQUISITE_NOT_MET` |
| Learner has no registration (drop or lookup) | 404 | `NOT_REGISTERED` |
| Unexpected failure | 500 | `INTERNAL_ERROR` |

Error messages never repeat the request body. The `500` message is fixed text, and the details are
written to the server log only.

**Framework errors** are not produced by `GlobalExceptionHandler`, so the shape above is **not
guaranteed** for them. They are answered by Spring with its own status and its default response:

- An unsupported HTTP method (for example `PATCH`) gets Spring's `405`, and a `POST` with an
  unsupported `Content-Type` (for example `text/plain`) gets Spring's `415`. An automated test checks
  each status code. No test checks their bodies.
- A path that does not exist gets Spring's `404`. In a manual check against the application, an
  unknown path and a trailing-slash path (`/api/v1/offering/`) returned `404` with an **empty
  body**, and a `POST` with no `Content-Type` at all returned `415` with an **empty body**. These
  manual checks were not repeated for other framework responses, so do not rely on a body for any
  of them.

Note that the application's own `404 NOT_REGISTERED` (a learner with no registration) does have the
application error shape. Only a route that does not exist at all gets the empty Spring `404`.

### Call order: record the prerequisite first

**Every learner starts with the prerequisite not completed.** Enrolling before it is recorded is
refused with `422 PREREQUISITE_NOT_MET`. Call `PUT /learners/{learnerId}/prerequisite` with
`{"completed": true}` first. This endpoint stands in for a real prerequisite source, which is outside
the scope of this project. It is not a learner-management API.

## Try it

These examples use PowerShell and `curl.exe` (not `curl`, which is an alias for `Invoke-WebRequest` in
Windows PowerShell). Start the application first. The helper writes each JSON body to a file,
because Windows PowerShell strips the double quotes from an inline `curl -d` body and the server would
then correctly answer `400 MALFORMED_REQUEST`:

```powershell
$base = "http://localhost:8080/api/v1"
$body = "$env:TEMP\body.json"
function Invoke-Api([string]$Method, [string]$Path, [string]$Json) {
    $curlArgs = @('-s', '-w', '\nHTTP %{http_code}\n', '-X', $Method)
    if ($Json) {
        Set-Content -Path $body -Value $Json -Encoding ascii
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', "@$body")
    }
    curl.exe @curlArgs "$base$Path"
}
```

### Quick start

With the default configuration (capacity 30):

```powershell
Invoke-Api GET    "/offering"
Invoke-Api POST   "/enrollments" '{"learnerId":"L-100"}'
Invoke-Api PUT    "/learners/L-100/prerequisite" '{"completed":true}'
Invoke-Api POST   "/enrollments" '{"learnerId":"L-100"}'
Invoke-Api GET    "/enrollments/L-100"
Invoke-Api DELETE "/enrollments/L-100"
```

Responses, in order. The `timestamp` value varies:

```
{"capacity":30,"enrolled":0,"waitlisted":0,"prerequisite":"JAVA-101"}
HTTP 200
{"code":"PREREQUISITE_NOT_MET","message":"Learner L-100 has not completed the prerequisite","timestamp":"..."}
HTTP 422
{"learnerId":"L-100","completed":true}
HTTP 200
{"learnerId":"L-100","status":"ENROLLED"}
HTTP 201
{"learnerId":"L-100","status":"ENROLLED"}
HTTP 200
{"learnerId":"L-100","dropped":"ENROLLED","promotedLearnerId":null,"removedIneligible":[]}
HTTP 200
```

### Waitlist, promotion and eligibility

To see the waitlist without enrolling 30 learners, start the application with two seats:

```powershell
java -jar target\course-waitlist-0.0.1-SNAPSHOT.jar --course.offering.capacity=2
```

Then, after defining `Invoke-Api` as above:

```powershell
# Record the prerequisite for five learners.
foreach ($id in 'A','B','C','D','E') { Invoke-Api PUT "/learners/$id/prerequisite" '{"completed":true}' }

# Two seats: A and B are enrolled, C and D are waitlisted in arrival order.
foreach ($id in 'A','B','C','D') { Invoke-Api POST "/enrollments" "{`"learnerId`":`"$id`"}" }

# Repeating a request changes nothing: 200, and D keeps position 2.
Invoke-Api POST "/enrollments" '{"learnerId":"D"}'

# Dropping an enrolled learner promotes the earliest waiter (C). D moves up to position 1.
Invoke-Api DELETE "/enrollments/A"
Invoke-Api GET    "/enrollments/D"
```

The output, in order. Each `PUT` echoes the value it recorded, so the five `PUT` calls print five
lines like the first one:

```
{"learnerId":"A","completed":true}
HTTP 200
...(the same for B, C, D and E)...
{"learnerId":"A","status":"ENROLLED"}
HTTP 201
{"learnerId":"B","status":"ENROLLED"}
HTTP 201
{"learnerId":"C","status":"WAITLISTED","position":1}
HTTP 202
{"learnerId":"D","status":"WAITLISTED","position":2}
HTTP 202
{"learnerId":"D","status":"WAITLISTED","position":2}
HTTP 200
{"learnerId":"A","dropped":"ENROLLED","promotedLearnerId":"C","removedIneligible":[]}
HTTP 200
{"learnerId":"D","status":"WAITLISTED","position":1}
HTTP 200
```

The `HTTP 200` after the repeated `D` is the duplicate request: same body, same position, status `200`
instead of `202`.

A waiting learner who loses eligibility keeps their place until promotion reaches them:

```powershell
Invoke-Api POST "/enrollments" '{"learnerId":"E"}'                           # E waits behind D
Invoke-Api PUT  "/learners/D/prerequisite" '{"completed":false}'             # D loses eligibility
Invoke-Api GET  "/enrollments/D"                                              # still WAITLISTED, position 1
Invoke-Api DELETE "/enrollments/B"                                            # frees a seat
Invoke-Api GET  "/enrollments/D"                                              # now gone: 404
```

The output, in order:

```
{"learnerId":"E","status":"WAITLISTED","position":2}
HTTP 202
{"learnerId":"D","completed":false}
HTTP 200
{"learnerId":"D","status":"WAITLISTED","position":1}
HTTP 200
{"learnerId":"B","dropped":"ENROLLED","promotedLearnerId":"E","removedIneligible":["D"]}
HTTP 200
{"code":"NOT_REGISTERED","message":"Learner D has no registration","timestamp":"..."}
HTTP 404
```

Promotion reached D first, removed them as ineligible (`removedIneligible`), and promoted E instead.

## Behaviour

- **Seat available.** An eligible learner is enrolled immediately (`201`).
- **Offering full.** An eligible learner is added to the end of the waitlist (`202`) with a 1-based
  position.
- **Not eligible.** A learner who has not completed the prerequisite is rejected on entry (`422`). They
  are never added to the waitlist.
- **Duplicate request.** Enrolling a learner who is already enrolled or waitlisted changes nothing and
  returns their current status with `200`. A waitlisted learner keeps their position.
- **Drop.** Dropping an enrolled learner frees a seat and promotes at most one learner: the earliest
  eligible one in the queue. Dropping a waitlisted learner only removes them, and nobody is promoted.
  Dropping a learner who has no registration is a `404` and changes nothing.
- **Re-enrolling.** A learner who dropped and enrolls again is treated as new, and goes to the end of
  the queue if the offering is full.
- **Revoking the prerequisite.** Setting `completed` to `false` never removes a learner who is
  already enrolled. A waitlisted learner stays in the queue, with their position, until a promotion
  reaches them. At that point they are removed, reported in `removedIneligible`, and the walk moves on
  to the next learner. If everyone left in the queue is ineligible, the queue is emptied and the seat
  stays free.
- **Removed as ineligible means removed.** Once promotion has removed a waitlisted learner as
  ineligible, completing the prerequisite later does not restore their former position. They must
  submit a new enrollment request, and they join at the end of the queue (or are enrolled at once if a
  seat is free).
- **Order.** FIFO means the order in which requests reach the service. The service serializes every
  operation with one lock, so concurrent requests are applied one at a time.

## Limitations

- State is **in memory and lost on restart**. There is no database.
- There is **one offering**, and its capacity cannot change while the application runs.
- There is **no authentication**: anyone who can reach the API can drop any learner or record any
  prerequisite.
- Prerequisite completion is a **simulation input** (`PUT .../prerequisite`), not real learner data.
- **A waitlisted learner removed for ineligibility loses their original FIFO position.** Eligibility
  is checked when a learner asks to enroll. It is checked again only when a promotion walk reaches a
  waitlisted learner. If that learner's prerequisite was revoked in the meantime, the walk removes
  them from the queue and reports them in `removedIneligible`. Completing the prerequisite afterwards
  does **not** restore their place. They must submit a new enrollment request, and they join at the
  **tail** of the queue (or are enrolled at once if a seat is free). Only the `PUT .../prerequisite`
  simulation endpoint can revoke eligibility, so this applies only to that flow.
- Ineligible entries are removed lazily, so a revoked learner who has not yet been reached still
  counts toward the queue positions shown to those behind them.

## How it was verified

- The automated suite runs with `.\mvnw.cmd clean test`. It covers the domain rules, the service and
  its locking, concurrent behaviour, the HTTP layer with a mocked service, and the whole application
  context with the production configuration. See the test inventory in
  [`docs/LLD.md`](docs/LLD.md) §10.
- The `curl` sequences in this file are **manual** checks. They were run against the packaged jar, with
  real HTTP, and they are separate from the automated suite.

## Documentation

- [`docs/DESIGN.md`](docs/DESIGN.md): scope, requirements, domain model, API, invariants, algorithms,
  concurrency and trade-offs.
- [`docs/LLD.md`](docs/LLD.md): classes, synchronization boundaries, configuration, test inventory and
  the task breakdown with its status.
- [`docs/AI_USAGE_LOG.md`](docs/AI_USAGE_LOG.md): how AI assistance was used, what evidence exists for
  it, and which suggestions were accepted, edited or rejected.
- [`docs/ai-log/`](docs/ai-log/README.md): the detailed record behind that log, one file per task with
  quoted prompts and responses, plus a file of every decision with its evidence.

## Package layout

`com.example.coursewaitlist`

| Package | Responsibility |
|---------|----------------|
| `config` | `OfferingProperties`, bean wiring (`AppConfig`) and the startup failure report |
| `model` | `CourseOffering` aggregate, result records, learner-id validation |
| `exception` | Domain exceptions and error codes |
| `repository` | In-memory repositories (used only by the service) |
| `service` | `EnrollmentService`, which owns the single lock |
| `dto` | HTTP request and response objects |
| `controller` | REST controllers and error translation |
