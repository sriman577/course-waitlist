# Low-Level Design and Implementation Plan

Status: **Implemented.** Application tasks T0 to T9 are complete, and T10 completed the documentation reconciliation with the code. This document began as the approved plan (Revisions 1 to 3). Where the implementation differs from that plan, the text below describes the code as committed, and the historical review in §12 is kept as a record.
Builds on `docs/DESIGN.md`. Base package: `com.example.coursewaitlist`.

**Toolchain.** The build targets Java 21 (`java.version` 21). It was verified on Amazon Corretto 21.0.13.1 with the Maven Wrapper (Apache Maven 3.10.2) and Spring Boot 3.5.16. The 491 tests passed in one run on 2026-12-04 (details in the README "Status" section) and no Java source, test or build file has changed since the T9 commit, `6f867b1`. That is one run, not a guarantee.

## 1. Approved Decisions

| Ref | Decision | Where it shows up |
|-----|----------|-------------------|
| C1 | Repository layer | §5 |
| C2 | `CourseOffering` owns invariants. `EnrollmentService` owns the single `ReentrantLock`. | §3.4, §6 |
| C3 | `LearnerIds` is the only id validator. Id failures become 400. | §3.1, §7, §8 |
| C4 | Separate `LearnerEligibilityRepository`, no learner-management abstractions | §5.2 |
| C5 | `EnrollmentResult` with a `created` flag | §3.3 |
| Q1 | Reject ineligible learners at request time. Waitlisted learners who lose eligibility are retained until promotion reaches them, then removed. | §3.4 |
| Q2 | `PUT /learners/{id}/prerequisite` is a setup/simulation API | §8 |
| Q3 | 404 on dropping a non-registered learner | §4, §8 |
| Q4 | Java 21, Spring Boot 3.5.x, Maven | T0 |

## 2. Package Layout

```
com.example.coursewaitlist
  CourseWaitlistApplication
  config/       OfferingProperties, AppConfig, OfferingConfigurationFailureAnalyzer
  model/        CourseOffering, RegistrationStatus, Registration,
                EnrollmentResult, DropResult, OfferingSummary, LearnerIds
  exception/    CourseWaitlistException (base), InvalidLearnerIdException,
                PrerequisiteNotMetException, NotRegisteredException,
                MalformedRequestException, ErrorCode
  repository/   OfferingRepository, InMemoryOfferingRepository,
                LearnerEligibilityRepository, InMemoryLearnerEligibilityRepository
  service/      EnrollmentService
  dto/          EnrollRequest, PrerequisiteRequest, RegistrationResponse,
                DropResponse, OfferingResponse, PrerequisiteResponse, ErrorResponse
  controller/   EnrollmentController, OfferingController, LearnerController,
                GlobalExceptionHandler
resources/      application.properties, META-INF/spring.factories
```
Dependencies point inward only: `controller → service → repository → model`. `dto` is used by `controller` only. `model` and `exception` know nothing about Spring. `config` wires the other packages together.

**Dependencies in the pom:** `spring-boot-starter-web` and `spring-boot-starter-test`. The validation starter is not used, because C3 leaves no Bean Validation annotations to evaluate. T8 and T9 added no dependency.

## 3. Domain Layer (`model`)

### 3.1 `LearnerIds` (final utility class, the single authority)
- `static String requireValid(String id)` returns the same id or throws `InvalidLearnerIdException`.
- Rule: non-null and matching `[A-Za-z0-9_-]{1,64}`. It never trims, so padded ids are rejected.
- It is the only code in the project that knows the rule. The pattern constant is private. Nothing else duplicates it: no annotations, no regex in controllers, no second check in the service.
- Callers: `CourseOffering` (for every aggregate operation) and `EnrollmentService.setPrerequisiteCompleted` (the one operation that never reaches the aggregate). Both call this one method.

### 3.2 `RegistrationStatus` (enum)
`ENROLLED`, `WAITLISTED`.

### 3.3 Immutable records
| Record | Fields | Notes |
|--------|--------|-------|
| `Registration` | `String learnerId`, `RegistrationStatus status`, `Integer position` | `position` is null when `ENROLLED`, 1-based when `WAITLISTED`. A compact constructor enforces that pairing. |
| `EnrollmentResult` | `Registration registration`, `boolean created` | `created=false` marks an idempotent duplicate (C5). |
| `DropResult` | `String learnerId`, `RegistrationStatus dropped`, `String promotedLearnerId`, `List<String> removedIneligible` | The list is copied with `List.copyOf`. `promotedLearnerId` is nullable. |
| `OfferingSummary` | `String id`, `int capacity`, `int enrolled`, `int waitlisted`, `String prerequisite` | |

### 3.4 `CourseOffering` (the aggregate)

**Thread-safety contract (stated in the class javadoc):** the class is mutable and **not thread-safe**. It may only be reached through `EnrollmentService`, and only while that service holds its lock. Its public methods are public because Java packages require it, not because other components may call them. §6.4 describes how this is enforced.

**State (all private):**
- `final String id`, `final int capacity`, `final String prerequisite`
- `final LinkedHashSet<String> enrolled`
- `final LinkedHashSet<String> waitlist`

**Constructor:** `CourseOffering(String id, int capacity, String prerequisite)`. It throws `IllegalArgumentException` for a blank id, a blank prerequisite or capacity < 1. This is the only place those settings are validated. A bad configuration therefore stops startup, and no second annotation-based rule exists to drift from it.

**Methods:**

| Method | Behaviour | Throws |
|--------|-----------|--------|
| `EnrollmentResult enroll(String learnerId, Predicate<String> eligible)` | 1. `LearnerIds.requireValid`. 2. If in `enrolled`, returns `ENROLLED`, `created=false`. 3. If in `waitlist`, returns `WAITLISTED` with its current position, `created=false`. 4. Only now evaluates `eligible.test(learnerId)`. If false, rejects. 5. If `enrolled.size() < capacity`, adds to `enrolled`. Otherwise appends to `waitlist` with position equal to the new size. Both return `created=true`. | `InvalidLearnerIdException`, `PrerequisiteNotMetException` |
| `DropResult drop(String learnerId, Predicate<String> eligible)` | 1. `LearnerIds.requireValid`. 2. If in `enrolled`: calls `planPromotion` (read-only, may call the predicate), then removes the dropper, then calls `applyPromotion`. 3. Else if in `waitlist`: removes only. 4. Otherwise rejects with `NotRegisteredException` before any mutation. | `InvalidLearnerIdException`, `NotRegisteredException` |
| `Optional<Registration> registrationOf(String learnerId)` | Read-only lookup after validation. | `InvalidLearnerIdException` |
| `OfferingSummary summary()` | Read-only snapshot. | none |
| `private PromotionPlan planPromotion(Predicate<String>)` | **Scan.** Walks the waitlist from the head without changing anything. Collects ineligible entries until the first eligible learner, and stops there. If nobody is eligible, the whole queue is collected and nobody is promoted. The result is an immutable private record `PromotionPlan(promoted, skipped)`. | none (propagates anything the predicate throws) |
| `private void applyPromotion(PromotionPlan)` | **Apply.** Removes the skipped entries from the waitlist, then moves the promoted learner from the waitlist to `enrolled`. Calls no user-supplied code. | none |

Eligibility is passed as a `Predicate`, not a boolean. It is evaluated only after validation and only for a genuinely new learner. This ordering matters: an eager lookup would run on a null id (a `ConcurrentHashMap` throws `NullPointerException` on a null key) and would waste work on duplicates. A duplicate request never re-checks eligibility, so a waitlisted learner who has since lost eligibility is still reported as waitlisted until promotion reaches them (Q1).

**Encapsulation rules:**
- The sets are never returned, and there are no getters for them. Results are immutable records.
- The aggregate does not know where eligibility comes from, which keeps it independent of storage.
- Every mutating method validates and checks preconditions before it mutates, so a rejected request leaves no partial state.
- Promotion is **scan-then-apply**. `planPromotion` makes every call to the eligibility predicate before the aggregate changes at all, and `applyPromotion` then mutates without calling any user-supplied code. So even if the predicate threw, the aggregate would be unchanged. This is covered by `CourseOfferingTest` (a predicate that throws mid-walk leaves state intact). The observable results are the same as the single loop described in DESIGN §5.

**`assertInvariants()` (private, called at the end of every mutating method).** It throws `IllegalStateException` if any check fails.

| # | Check | Cost | Notes |
|---|-------|------|-------|
| 1 | `enrolled.size() <= capacity` | O(1) | DESIGN invariant 1 |
| 2 | `waitlist` empty or `enrolled.size() == capacity` | O(1) | DESIGN invariant 4. Catches an idle seat with someone waiting. |
| 3 | `enrolled` and `waitlist` are disjoint | O(min(E, W)) | Iterate the smaller set and test membership in the other. DESIGN invariant 2. |
| 4 | Uniqueness within each collection | none at runtime | Structural: both are sets. |
| 5 | FIFO order and id validity | none at runtime | Structural: items enter only through `enroll`, after `LearnerIds` validation, and `LinkedHashSet` keeps insertion order. FIFO is verified by tests, not by a runtime check. |
| 6 | Capacity is >= 1 and unchanged | none at runtime | `final` field, checked once in the constructor. |

**Failure model.** `assertInvariants()` is an internal correctness check, not a transaction or rollback mechanism, and no rollback infrastructure is introduced for this prototype.
- Expected failures (invalid id, ineligible learner, not registered) are detected **before any mutation** and leave state unchanged. They are normal business outcomes and never reach `assertInvariants()`.
- An invariant failure means a programming error inside `CourseOffering`. It throws `IllegalStateException`, surfaces as a 500, and the aggregate should be treated as suspect afterwards. Nothing attempts to repair or undo it.

Two honesty points:
- The check detects a bug after the fact. It does not roll back. It is a tripwire, not a safety net.
- Earlier drafts said this check costs O(capacity). The accurate figure is O(min(E, W)), and O(1) when the waitlist is empty.

### 3.5 Ordering contract
`LinkedHashSet` keeps insertion order, so the head is `iterator().next()` and removal of the head or of any known id is O(1). A learner who drops and re-enrolls is added at the tail. Position is computed by counting up to the learner and is O(W), except on the enroll path that appends, where the position is just the new size.

## 4. Exceptions (`exception`)

- `ErrorCode` (enum): `INVALID_LEARNER_ID`, `MALFORMED_REQUEST`, `PREREQUISITE_NOT_MET`, `NOT_REGISTERED`, `INTERNAL_ERROR`. The last was added in T8 for the generic 500 response.
- `CourseWaitlistException extends RuntimeException` (abstract): carries an `ErrorCode`.
- Subclasses: `InvalidLearnerIdException`, `PrerequisiteNotMetException`, `NotRegisteredException`, and `MalformedRequestException` (added in T8, for a null or missing `completed`).
- `NotRegisteredException` and `PrerequisiteNotMetException` build their message from the learner id. `InvalidLearnerIdException` takes only the rule description and **never echoes the rejected input**, so invisible or direction-changing characters cannot reach a response or a log. `MalformedRequestException` carries fixed text.

Unchecked exceptions are used because each is a request-level failure that the web layer translates, and nothing in the service recovers from them.

## 5. Repository Layer

### 5.1 `OfferingRepository`
- `CourseOffering find()`: returns the single offering.

No `save`, because the aggregate is mutated in place and nothing is persisted. A `save` would imply durability the system does not have.

**Javadoc contract:** the returned aggregate is live, shared and not thread-safe. Only `EnrollmentService` may call `find()`, and only while holding its lock. The abstraction does not protect the invariants. The service lock does. A persistent implementation would need a load-modify-save cycle with a transaction or version check, which is out of scope.

`InMemoryOfferingRepository` holds one `final CourseOffering` that is passed to its constructor (a null is rejected). It does not read any configuration. `AppConfig` builds the aggregate from `OfferingProperties` and hands it over (see §9). `find()` returns that exact instance on every call.

### 5.2 `LearnerEligibilityRepository` (C4)
- `boolean isEligible(String learnerId)`: unknown learners return false.
- `void setCompleted(String learnerId, boolean completed)`

`InMemoryLearnerEligibilityRepository` uses a `ConcurrentHashMap<String, Boolean>`. It would be safe on its own, but every use goes through the service lock, so a decision sees one consistent snapshot together with the offering state. There are no learner entities, no list or delete operations and no profile data. This is a flag store and nothing more.

## 6. Service Layer: `EnrollmentService`

### 6.1 Structure
**Fields:** `OfferingRepository offerings`, `LearnerEligibilityRepository eligibility`, `final ReentrantLock lock`. Constructor injection only.

| Method | Body inside the lock |
|--------|----------------------|
| `EnrollmentResult enroll(String learnerId)` | `offerings.find().enroll(learnerId, eligibility::isEligible)` |
| `DropResult drop(String learnerId)` | `offerings.find().drop(learnerId, eligibility::isEligible)` |
| `Registration getRegistration(String learnerId)` | `offerings.find().registrationOf(learnerId).orElseThrow(() -> new NotRegisteredException(learnerId))`. An invalid id is reported as invalid, never as not registered, because `registrationOf` validates first. |
| `OfferingSummary getSummary()` | `offerings.find().summary()` |
| `void setPrerequisiteCompleted(String learnerId, boolean completed)` | `LearnerIds.requireValid(learnerId)`, then `eligibility.setCompleted(...)` |

A private helper `<T> T locked(Supplier<T>)` calls `lock.lock()`, runs the supplier in `try`, and calls `unlock()` in `finally`. Every public method goes through it. The class has no public method that touches the repositories outside `locked`.

### 6.2 Synchronization boundary

| Rule | Detail |
|------|--------|
| One lock | `EnrollmentService.lock` covers every read and write of the offering and of the eligibility data |
| Where it is taken | Only in `EnrollmentService`. No other class locks. |
| Inside the lock | The aggregate call, the eligibility lookups it triggers, promotion, and **all reads** (`getRegistration`, `getSummary`). A read is never outside the boundary that protects the data it reads. |
| Outside the lock | Request parsing, DTO mapping, JSON serialization and error translation |
| Nested locking | None, so no deadlock is possible. `ConcurrentHashMap` uses internal locks that never call back into our code. |
| Eligibility writes | They also take the lock, so a promotion decision and an eligibility update are linearizable |
| Fairness | A non-fair lock is sufficient. FIFO is defined as the order of lock acquisition. |
| Exception safety | `finally` releases the lock. The aggregate checks preconditions before mutating. |

### 6.3 Race analysis

| Race | How it is prevented |
|------|---------------------|
| Two enrolls, one seat | The capacity check and the add happen in one critical section |
| Same learner enrolls twice at once | The first adds. The second finds them present and returns `created=false`. |
| Drop frees a seat while a newcomer enrolls | Drop and promotion are one critical section. The newcomer sees the state before or after, never in between. |
| Two drops promote the same head | Promotion removes the head inside the lock before the second drop can run |
| Two drops of the same learner | The second sees them absent and gets 404 |
| Status read during promotion | Reads take the same lock |
| Eligibility flipped mid-promotion | The flip waits for the lock and takes effect on the next decision |

### 6.4 "The aggregate is reachable only through the service"
Java cannot enforce this with visibility alone, because the classes sit in different packages, and the repository interfaces are public. A reflection-based test was considered and **rejected** (Revision 3): it can inspect signatures but not method bodies, so it cannot prove that nothing else reaches the repositories. No such test exists. The convention rests on these things:
1. **Documentation.** `EnrollmentService` is documented as the **sole intended consumer** of `OfferingRepository` and `LearnerEligibilityRepository`. The same statement appears in the javadoc of the repository interfaces, of `InMemoryOfferingRepository` and of `EnrollmentService`.
2. **Structure.** Only `EnrollmentService` depends on the repositories. Controllers depend on `EnrollmentService` and DTOs. Records returned to controllers are immutable, so a controller cannot reach the aggregate through a result. The aggregate's state is private and exposed only through behavior methods. In production the aggregate is not even a Spring bean (§9).
3. **A web-slice check (T8).** The controller tests use `@WebMvcTest` with a mocked `EnrollmentService`, the only collaborator available in that slice. A controller that declared a constructor dependency on `OfferingRepository`, `LearnerEligibilityRepository` or `CourseOffering` could not start there, and its tests would fail. This was demonstrated once during T8 by temporarily adding each of the three dependencies to `OfferingController`: the slice failed to start every time, and the source was restored. **Limits:** it catches a *declared* Spring dependency only. It does not catch a bypass inside a method body (for example `new CourseOffering(...)`), and it does not stop a future class outside the controllers from using the repositories. Those remain a matter for code review.

Behavior is verified through service-level tests (§10). This is a stated convention, enforced by the checks above and by code review.

## 7. DTOs (`dto`)

All are records. JSON names match DESIGN §6. **None carries validation annotations (C3).**

| DTO | Fields | Notes |
|-----|--------|-------|
| `EnrollRequest` | `String learnerId` | No validation, so `new EnrollRequest(null)` is valid. A null or missing value reaches `LearnerIds` and becomes a 400 `INVALID_LEARNER_ID`. |
| `PrerequisiteRequest` | `Boolean completed` | Boxed so that a missing value stays detectable. A null is rejected as 400 `MALFORMED_REQUEST` by `LearnerController`, before the service is called. This is a payload-shape check, not an id rule. |
| `RegistrationResponse` | `String learnerId`, `RegistrationStatus status`, `Integer position` | `@JsonInclude(NON_NULL)`, so an `ENROLLED` response omits `position`. Built by `from(Registration)`. It carries no `created` flag: that only decides the HTTP status. |
| `DropResponse` | `String learnerId`, `RegistrationStatus dropped`, `String promotedLearnerId`, `List<String> removedIneligible` | `promotedLearnerId` is serialized as null, not omitted. The list is copied with `List.copyOf` in the compact constructor, so it is never null, is unmodifiable, and keeps queue order. Built by `from(DropResult)`. |
| `OfferingResponse` | `int capacity`, `int enrolled`, `int waitlisted`, `String prerequisite` | No offering id. Built by `from(OfferingSummary)`. |
| `PrerequisiteResponse` | `String learnerId`, `boolean completed` | A plain record: it has no domain source. |
| `ErrorResponse` | `ErrorCode code`, `String message`, `Instant timestamp` | `of(code, message)` stamps `Instant.now()`, and an overload takes an explicit `Instant`. Spring Boot's JSON configuration writes the timestamp as ISO-8601 text. |

Domain records are never serialized directly. The mapping is explicit, so a domain change cannot silently change the API. No DTO carries a validation annotation.

## 8. Controller Layer

| Controller | Endpoint | Behaviour |
|------------|----------|-----------|
| `EnrollmentController` | `POST /api/v1/enrollments` | `enroll`. 201 for a new `ENROLLED`, 202 for a new `WAITLISTED`, 200 when `created=false`. |
| | `DELETE /api/v1/enrollments/{learnerId}` | `drop`. 200 with `DropResponse`. |
| | `GET /api/v1/enrollments/{learnerId}` | `getRegistration`. 200, or 404. |
| `OfferingController` | `GET /api/v1/offering` | `getSummary` |
| `LearnerController` | `PUT /api/v1/learners/{learnerId}/prerequisite` | `setPrerequisiteCompleted`. **Setup/simulation only (Q2)**, documented as such in the javadoc and README. |
| `GlobalExceptionHandler` | | See below. |

`GlobalExceptionHandler` (`@RestControllerAdvice`) is the only place that maps an `ErrorCode` to an HTTP status. Every response body is an `ErrorResponse`:

| Exception | HTTP | `code` | Message |
|-----------|------|--------|---------|
| `InvalidLearnerIdException` (body and path variables alike) | 400 | `INVALID_LEARNER_ID` | the exception's own message (never echoes the input) |
| `MalformedRequestException` | 400 | `MALFORMED_REQUEST` | the exception's own fixed text |
| `HttpMessageNotReadableException` (malformed JSON, missing body, wrong shape) | 400 | `MALFORMED_REQUEST` | fixed text, because a parser message can quote the payload |
| `NotRegisteredException` | 404 | `NOT_REGISTERED` | the exception's own message |
| `PrerequisiteNotMetException` | 422 | `PREREQUISITE_NOT_MET` | the exception's own message |
| any other `Exception` | 500 | `INTERNAL_ERROR` | fixed text. The exception is logged at ERROR with its stack trace and **no request payload**. |

Spring's own HTTP errors (405, 415 and similar) implement `org.springframework.web.ErrorResponse`. The catch-all handler **rethrows** them, so Spring answers them exactly as it would without this advice. Without that rethrow the catch-all turned them into 500s. This was found by the T8 tests and is covered by `GlobalExceptionHandlerTest`.

Controllers hold no state, take no locks, validate nothing, and make no decisions beyond mapping results to status codes. `EnrollmentController` chooses 201, 202 or 200 from `created` and the status. The only check a controller makes is `LearnerController`'s test for a null `completed`. They never receive or return the aggregate, and each has exactly one constructor dependency, `EnrollmentService`.

## 9. Configuration

- `OfferingProperties(String id, int capacity, String prerequisite)`: a record bound from `course.offering.*` with `@ConfigurationProperties`. **No validation annotations and no defaults.** The `CourseOffering` constructor is the single validator. A property that is not set is bound as `null` (`id`, `prerequisite`) or `0` (`capacity`), and the constructor then rejects it.
- `AppConfig` (`@Configuration`, with `@EnableConfigurationProperties(OfferingProperties.class)`) defines **exactly three beans**:
  - `OfferingRepository`. The one `CourseOffering` is built inside this bean method from the three properties and passed to `InMemoryOfferingRepository`.
  - `LearnerEligibilityRepository` (`InMemoryLearnerEligibilityRepository`).
  - `EnrollmentService`, built from those two repositories.
- **There is no `CourseOffering` bean.** This is deliberate: the aggregate is reachable only through the repository that `EnrollmentService` consumes, which supports §6.4. There is one live aggregate per application context, and the service keeps its single lock.
- `application.properties` supplies the production values: `course.offering.id=CS-101`, `course.offering.capacity=30`, `course.offering.prerequisite=JAVA-101`. They are not hard-coded in Java.
- **Startup failure reporting.** If the `CourseOffering` constructor rejects the settings, `AppConfig` keeps its exception as the cause of a package-private `InvalidOfferingConfigurationException`. `OfferingConfigurationFailureAnalyzer`, registered in `META-INF/spring.factories`, recognises exactly that type and produces Spring Boot's "APPLICATION FAILED TO START" report: the aggregate's own message, the three bound values (an unset value shows as `<not set>`), and an action line. It restates no validation rule. Without it the cause would sit at the bottom of a six-level bean-creation stack trace.
- A capacity that is not a whole number never reaches the aggregate. Spring Boot's own binding report applies, naming `course.offering.capacity` and the offending value, and the analyzer deliberately does not claim it. `AppConfigTest` checks that it does not.
- A missing `capacity` is bound as `0`, so it is reported as "capacity must be at least 1". The action line says that an unset capacity is bound as 0.

## 10. Test Responsibilities

This is the inventory of what exists, with the number of test cases per class for the current code, which is unchanged since the T9 commit `6f867b1` (**491 in total across 17 classes**). The counts come from the `<testcase>` elements of the surefire reports. Surefire's per-suite `tests` attribute under-counts classes that use `@Nested` groups (it sums to 488), so it is not used.

| Level | Class | Tests | Responsible for | Spring? |
|-------|-------|------:|-----------------|---------|
| Unit | `LearnerIdsTest` | 73 | Accepts and rejects the id patterns, never trims, and never echoes the rejected input in the message | No |
| Unit | `DomainExceptionsTest` | 5 | Error codes and messages of the exception types | No |
| Unit | `ModelRecordsTest` | 72 | Compact-constructor rules, defensive copies, unmodifiable lists, equality | No |
| Unit | `CourseOfferingTest` | 70 | Every row of DESIGN §7. FIFO order, idempotence, no mutation on rejection, predicate not evaluated for duplicates or invalid ids, a throwing predicate leaves state unchanged, invariants after each step, constructor validation, and a seeded random sequence (25 seeds of 2,000 steps) compared with an independent reference model | No |
| Unit | `InMemoryLearnerEligibilityRepositoryTest` | 46 | Unknown is false, set and read, last write wins, null handling, unusual ids stored as given | No |
| Unit | `InMemoryOfferingRepositoryTest` | 9 | One instance, live in both directions, null rejected | No |
| Unit | `EnrollmentServiceTest` | 64 | Wiring and locking: the predicate reaches the aggregate, exceptions surface unchanged, the lock is held during each repository call and released after every failure (checked from a second thread), `setPrerequisiteCompleted` validates the id. Mockito for the repositories, plus three tests with the real in-memory ones. Does not repeat aggregate rules. | No |
| Concurrency | `EnrollmentServiceConcurrencyTest` | 24 | Real service, repositories and aggregate under contention (scenarios A to H): capacity safety, duplicate enrolls, concurrent drops, enroll/drop races and eligibility updates checked against every serial order, FIFO under concurrency, consistent snapshots, a mixed workload, and self-tests of the checker. See the note below. | No |
| DTO | `DtoMappingTest`, `DtoSerializationTest` | 29 + 21 | Mapping factories, defensive copying, and the exact JSON shape (omitted `position`, null `promotedLearnerId`, ISO-8601 timestamp, request binding) | No |
| Web | `EnrollmentControllerTest` (24), `LearnerControllerTest` (9), `OfferingControllerTest` (2), `GlobalExceptionHandlerTest` (11) | 46 | Status codes, JSON shape, error mapping, 400 for body and path ids, no stack trace or input echoed, the logged 500, 405 and 415 left to Spring, and an ISO-8601 timestamp from the real Boot mapper. `@WebMvcTest` with a mocked service. | Slice |
| Config | `AppConfigTest` | 26 | `AppConfig` alone with explicit properties: binding, one of each bean, no `CourseOffering` bean, the same live aggregate on every `find()`, and every invalid configuration with the report the operator sees | No web layer |
| Smoke | `CourseWaitlistApplicationTests` | 1 | The full application context starts with the production configuration and `application.properties`, and no substitute bean | Full |
| End to end | `ProductionWiringEndToEndTest` | 5 | The whole application over MockMvc with no mocks: the production beans, the configured values, and a full flow of grant, fill, waitlist, FIFO promotion and a lazily skipped waiter. Expected values are read from the injected `OfferingProperties`. | Full |

Concurrency tests use fixed thread and trial counts and bounded waits. A finite number of trials does not prove the absence of races: the primary evidence is that every assertion is a property that must hold under every interleaving, and the likelihood of catching a broken lock was measured by mutation testing during T6 (removing the lock from `enroll`, `drop`, the reads or the eligibility write was detected, with `getSummary` detected in 9 of 10 runs).

**Automated versus manual.** Everything above is automated. The packaged-jar `curl` run in T9, and the `curl` examples in the README, are separate **manual** checks.

## 11. Implementation Plan

### Final dependency order

```
T0 ──► T1 ──► T2 ──► T3 ──► T4b ──► T5 ──► T6
 │                    │             │
 └────► T4a ──────────┴─────────────┤
                                    ├──► T8 ──► T9 ──► T10
              T2 ──► T7 ────────────┘
```
Recommended linear order: **T0, T1, T2, T3, T4a, T4b, T5, T6, T7, T8, T9, T10**.

| ID | Task | Depends on | Reviewable alone | Can run in parallel with |
|----|------|-----------|------------------|--------------------------|
| T0 | Project setup and toolchain | none (needs JDK 21) | yes | none |
| T1 | Exceptions and `LearnerIds` | T0 | yes | none |
| T2 | Value records and enum | T1 | yes | T4a |
| T3 | `CourseOffering` aggregate | T1, T2 | yes | T4a, T7 |
| T4a | `LearnerEligibilityRepository` | T0 | yes | T1 to T3, T7 |
| T4b | `OfferingRepository` | T3 | yes | T7 |
| T5 | `EnrollmentService` | T3, T4a, T4b | yes | T7 |
| T6 | Concurrency tests | T5 | yes | T7, T8 |
| T7 | DTOs | T2 | yes | T3 to T6 |
| T8 | Controllers and handler | T5, T7 | yes | T6 |
| T9 | Configuration and wiring | T4b, T5 | yes | T8 |
| T10 | README and final doc reconciliation | all | yes | none |

Each task ended with a green `.\mvnw.cmd clean test` on JDK 21.

### Task status (historical record)

The plan below is kept as approved. This table records what was delivered, from the git history.

| Task | Commit | Delivered |
|------|--------|-----------|
| T0 | `fd6cda1`, `360a09b` | Project skeleton on Java 21 and Spring Boot 3.5.16, wrapper commands documented |
| T1 | `6ebf56f`, `e50ae1e` | Exceptions and `LearnerIds`. A follow-up stopped echoing the rejected id in the message. |
| T2 | `065d7e6` | Value records and enum |
| T3 | `9552da8`, `c5ff5ce` | `CourseOffering` (a later commit corrected one comment) |
| T4a | `53db790` | `LearnerEligibilityRepository` and the in-memory implementation |
| T4b | `f5f2d4a` | `OfferingRepository` and the in-memory implementation |
| T5 | `2796b24` | `EnrollmentService` |
| T6 | `fd01b15` | Concurrency tests |
| T7 | `fe9df30` | DTOs |
| T8 | `533ceab` | Controllers and `GlobalExceptionHandler` |
| T9 | `6f867b1` | Production configuration, startup failure report, and removal of T8's temporary test wiring |
| T10 | `f26a35e` | Documentation reconciliation of README, DESIGN and LLD: complete |

### T0: Project setup and toolchain
- **Objective:** a compiling Spring Boot 3.5.x, Java 21 skeleton with the layout in §2.
- **Files:** `pom.xml`, `CourseWaitlistApplication.java`, `application.properties`, `.gitignore`, `README.md`, `package-info.java` for each empty package. The existing `com.example.demo` scaffold and `HELP.md` are removed (approved earlier in principle: please confirm when T0 starts).
- **Dependencies:** a JDK 21. The machine originally had only JDK 18, so Amazon Corretto 21.0.13.1 was downloaded, its MD5 checksum was verified against Amazon's published value, and it was installed beside JDK 18 and selected per shell through `JAVA_HOME`, without changing the machine-wide setting.
- **Tests:** `CourseWaitlistApplicationTests` (context loads).
- **Acceptance:** `mvn -v` reports Java 21. `mvn clean test` passes. The pom lists only `starter-web` and `starter-test`, with `java.version` 21.
- **Verification:** run both commands and report the real output.
- **As delivered:** met. The Maven Wrapper (Apache Maven 3.10.2) was verified as well as the installed Maven 3.9.2.

### T1: Exceptions and `LearnerIds`
- **Objective:** the error vocabulary and the single id validator.
- **Files:** `ErrorCode`, `CourseWaitlistException`, three subclasses, `LearnerIds`, `LearnerIdsTest`.
- **Acceptance:** null, empty, blank, padded, over-long (65 characters) and illegal-character ids are rejected. Valid ids, including 1 and 64 characters, pass unchanged. The regex appears in exactly one file.
- **Verification:** `LearnerIdsTest`, plus a search of the source to confirm the pattern appears once.
- **As delivered:** met, with one change made after review: `InvalidLearnerIdException` takes only the rule description and no longer echoes the rejected id, because sanitising control characters did not cover invisible Unicode. `MalformedRequestException` was added later, in T8.

### T2: Value records and enum
- **Objective:** immutable result types.
- **Files:** `RegistrationStatus`, `Registration`, `EnrollmentResult`, `DropResult`, `OfferingSummary`, `ModelRecordsTest`.
- **Acceptance:** `Registration` rejects a position on `ENROLLED` and a missing or non-positive one on `WAITLISTED`. `DropResult` lists are unmodifiable and defensively copied.
- **Verification:** `ModelRecordsTest`.

### T3: `CourseOffering` aggregate
- **Objective:** every business rule in one framework-free class.
- **Files:** `CourseOffering`, `CourseOfferingTest`.
- **Acceptance:**
  - Each row of the DESIGN §7 edge-case table has a test.
  - Rejected calls leave the state identical.
  - Promotion removes ineligible heads, promotes the first eligible learner and stops. A fully ineligible queue is emptied and the seat stays free.
  - The predicate is not called for invalid ids or duplicates.
  - `assertInvariants` runs after each mutation, matching the table in §3.4.
- **Verification:** unit tests, including a seeded random sequence of enroll, drop and eligibility flips with the invariants checked after every step.
- **As delivered:** met, with promotion implemented as scan-then-apply (§3.4), which was approved during T3 in place of the single loop first drawn in DESIGN §5. A throwing predicate therefore leaves the aggregate unchanged.

### T4a: `LearnerEligibilityRepository`
- **Objective:** the flag store.
- **Files:** interface, in-memory implementation, `InMemoryLearnerEligibilityRepositoryTest`.
- **Acceptance:** unknown learners are ineligible. A later `setCompleted(id, false)` overrides an earlier true. No list or delete operations exist.
- **Verification:** unit tests.

### T4b: `OfferingRepository`
- **Objective:** access to the single aggregate with the contract written down.
- **Files:** interface, `InMemoryOfferingRepository`, a small test.
- **Acceptance:** the javadoc states the live, shared, not-thread-safe contract. `find()` returns the same instance every time.
- **Verification:** unit test.

### T5: `EnrollmentService`
- **Objective:** the single lock and the orchestration.
- **Files:** `EnrollmentService`, `EnrollmentServiceTest`.
- **Acceptance:** every public method goes through `locked`. The lock is released after an exception. `setPrerequisiteCompleted` rejects invalid ids through `LearnerIds` without touching the repository. No other class acquires a lock.
- **Verification:** Mockito tests. One test makes a mocked repository throw and checks that the lock is not held afterwards (`ReentrantLock.isLocked()` through a package-visible accessor or a second-thread probe).
- **As delivered:** met, using the second-thread probe (a probe on the calling thread would pass even if a reentrant lock had leaked), so no accessor was added to production code. The lock is also shown to be held while each repository call is in progress, using latches and no fixed sleeps.

### T6: Concurrency tests
- **Objective:** evidence that the lock closes the races in §6.3.
- **Files:** `EnrollmentServiceConcurrencyTest`.
- **Acceptance:** all five scenarios in §10 pass across repeated runs, and each ends by asserting the invariants through the public API.
- **Verification:** run the class repeatedly. As a sanity check I temporarily remove the lock, confirm that at least one scenario fails, restore it, and report the result honestly. If the tests do not fail without the lock, that is a finding and the tests need strengthening.
- **As delivered:** met and extended to 24 tests in scenarios A to H (§10). Every assertion is a property that holds under every interleaving, or "the outcome equals some serial execution", so a correct implementation cannot fail them. The class passed 8 of 8 repeated runs. Mutation checks removed the lock from each public method, and every such mutant was detected. Detection was measured over repeated runs for three of them: `getRegistration` unlocked in 10 of 10 runs, `setPrerequisiteCompleted` unlocked in 10 of 10, and `getSummary` unlocked in 9 of 10. The mutants for `enroll` and `drop` were each detected in the run made. A finite number of trials does not prove the absence of races.

### T7: DTOs
- **Objective:** the API shapes.
- **Files:** the seven records with `from(...)` mappers, and a JSON serialization test.
- **Acceptance:** JSON names match DESIGN §6. `position` is omitted for `ENROLLED`. `promotedLearnerId` is written as null. No DTO has validation annotations.
- **Verification:** the serialization test.
- **As delivered:** met, as `DtoMappingTest` and `DtoSerializationTest`. One correction to the plan: a mapper built from `Jackson2ObjectMapperBuilder` alone writes an `Instant` as a number. Spring Boot's application context disables that, which was checked against the real context, so the serialization test disables `WRITE_DATES_AS_TIMESTAMPS` by hand and a web-layer test confirms the ISO-8601 text from Boot's own mapper.

### T8: Controllers and handler
- **Objective:** the HTTP layer.
- **Files:** three controllers, `GlobalExceptionHandler`, `@WebMvcTest` classes.
- **Acceptance:** the status table in §8 holds. A bad id in the body and a bad id in the path both return 400 `INVALID_LEARNER_ID` with the `ErrorResponse` shape. Malformed JSON returns 400 `MALFORMED_REQUEST`. No stack trace reaches a client. Controllers depend only on `EnrollmentService` and DTOs.
- **Verification:** MockMvc tests per endpoint and per error code.
- **As delivered:** met, as 46 `@WebMvcTest` tests. Two points beyond the plan:
  - `MalformedRequestException` and `ErrorCode.INTERNAL_ERROR` were added, and the catch-all handler rethrows Spring's own `ErrorResponse` exceptions (§8). Without that, it answered a 405 or 415 with a 500, which the tests caught.
  - Once controllers existed, the full-context smoke test needed an `EnrollmentService` bean that T9 had not yet defined. T8 handled this with a clearly labelled **temporary** nested `@TestConfiguration` in `CourseWaitlistApplicationTests`, with nothing added to `src/main`. **T9 removed it** (below).

### T9: Configuration and wiring
- **Objective:** a working application.
- **Files:** `OfferingProperties`, `AppConfig`, `application.properties`, context tests.
- **Acceptance:** valid properties start the app. Capacity 0, negative and non-numeric each stop startup with a readable cause.
- **Verification:** context tests, then a manual run with `curl` covering the call order: PUT prerequisite, enroll, fill capacity, waitlist, drop and promotion.
- **As delivered:** met, and extended.
  - **Files:** also `OfferingConfigurationFailureAnalyzer` and `META-INF/spring.factories`, and a package-private wrapper exception inside `AppConfig`. They were added because the documented design satisfied "stop startup" but, for capacity 0, a missing id and similar, left the cause at the bottom of a raw stack trace. Measured on the packaged jar, only a non-numeric capacity produced a readable report.
  - **Temporary wiring removed.** `TemporaryTestWiring` and its `@Import` no longer exist. `CourseWaitlistApplicationTests` supplies no beans of its own and runs on the production beans and `application.properties`.
  - **Tests:** `AppConfigTest` (26) and `ProductionWiringEndToEndTest` (5), plus the adapted smoke test.
  - **Manual verification:** the packaged jar was started on a free port with the shipped properties and driven with `curl` through the full sequence (PUT prerequisite, enroll, fill all 30 seats, waitlist, a duplicate, drop with FIFO promotion, lazy removal of a revoked waiter, a waitlisted drop, and the error cases), then stopped. It was also started with each invalid property to see the startup reports. This is manual and separate from the automated suite.

### T10: README and final reconciliation
- **Objective:** keep the docs truthful.
- **Files:** `README.md`, final edits to DESIGN.md and LLD.md.
- **Acceptance:** every command in the README was run and its output matches. DESIGN.md and LLD.md agree with the code. The README explains that every learner starts ineligible, so a `PUT` must come before the first enroll.
- **Verification:** follow the README from a clean checkout.

## 12. Consistency Review: DESIGN.md vs LLD.md (historical record)

**This section is historical.** Findings 1 to 7 were made while the plan was reviewed (Revisions 2 and 3), before any code existed. It records those findings and how each was resolved. It does not describe current behaviour: the sections above do. Finding 8 was added by the T10 reconciliation.

Differences found while preparing that revision, and how each was resolved:

| # | Finding | Resolution |
|---|---------|------------|
| 1 | **DESIGN invariant 4 was wrong.** It allowed a free seat with only ineligible entries queued. That state cannot occur: a waitlist entry is created only when the offering is full, and the promotion walk only stops with a free seat when the queue is empty. | Fixed in DESIGN §4. The invariant is now "waitlist non-empty ⇒ enrolled == capacity", and `assertInvariants` checks exactly that. |
| 2 | **LLD draft 1 evaluated eligibility before validating the id.** `enroll(learnerId, boolean eligible)` forced the service to call `isEligible` first. A null id would throw `NullPointerException` in the `ConcurrentHashMap`, giving a 500 instead of a 400, and duplicates would trigger a pointless lookup. | Changed to `enroll(String, Predicate<String>)`, evaluated lazily after validation and only for new learners. |
| 3 | **LLD draft 1 put `@Min` and `@NotBlank` on `OfferingProperties`** and listed the validation starter, which duplicates the constructor's rules and contradicts the single-source principle in C3. | Removed. The constructor is the only validator, and the validation starter is dropped from the pom. DESIGN N4 and §9 were amended to match. |
| 4 | **LLD draft 1 said `assertInvariants` costs O(capacity).** | Corrected to O(min(E, W)), with a full complexity table in DESIGN §5. |
| 5 | **DESIGN's domain model listed a `LearnerRecord` entity** that LLD never creates, which sat awkwardly with C4's "no learner management abstractions". | DESIGN §3 now describes eligibility as a map with no class. |
| 6 | **DESIGN §9 (old) said "no repository"** and said the service owns the state. | Rewritten for C1 and C2. Responsibilities are now split between decide, serialize and supply. |
| 7 | **LLD draft 1 listed a duplicate enroll's position as free.** A duplicate of a waitlisted learner needs O(W) to compute the position. | Documented in both documents. |
| 8 | **Found in T10, after implementation.** The documents had drifted from the code: the status lines still said "awaiting approval" and "no code exists yet"; §5.1 said the offering repository was "built from `OfferingProperties`" (its constructor takes a `CourseOffering`); promotion was described as one loop (the code scans, then applies); the exception, handler, configuration and test sections omitted what T8 and T9 added; and DESIGN §8 said no callbacks run under the lock although the eligibility predicate does. | Corrected in this document and in DESIGN.md, and the README was rewritten. |

**Items that were open during planning, and their outcome:**
1. **JDK 21 was not installed.** Resolved in T0: Amazon Corretto 21.0.13.1 was installed beside JDK 18 and is used per shell.
2. **Removal of the generated scaffold in T0.** Resolved in T0, with approval: `HELP.md` and the generated `com.example.demo` classes were deleted.
3. **A leaked-reference risk remains by design (still true).** `OfferingRepository.find()` is public, so "EnrollmentService is the sole consumer" (§6.4) is a documented convention. It is supported by the structure, by the `@WebMvcTest` declared-dependency check and by code review, and it is not enforced by the compiler or by a test of method bodies.
