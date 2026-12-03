# Low-Level Design and Implementation Plan

Status: **Revision 3, approved** (adds the failure-model note in §3.4 and removes the reflection-based test). Builds on `docs/DESIGN.md` (Revision 2). No code exists yet.
Base package: `com.example.coursewaitlist`.

**Toolchain caveat.** This machine has JDK 18. The target is Java 21. Nothing in this plan may be reported as compiled or tested on Java 21 until a JDK 21 is installed and `mvn -v` shows it.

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
  config/       OfferingProperties, AppConfig
  model/        CourseOffering, RegistrationStatus, Registration,
                EnrollmentResult, DropResult, OfferingSummary, LearnerIds
  exception/    CourseWaitlistException (base), InvalidLearnerIdException,
                PrerequisiteNotMetException, NotRegisteredException, ErrorCode
  repository/   OfferingRepository, InMemoryOfferingRepository,
                LearnerEligibilityRepository, InMemoryLearnerEligibilityRepository
  service/      EnrollmentService
  dto/          EnrollRequest, PrerequisiteRequest, RegistrationResponse,
                DropResponse, OfferingResponse, PrerequisiteResponse, ErrorResponse
  controller/   EnrollmentController, OfferingController, LearnerController,
                GlobalExceptionHandler
```
Dependencies point inward only: `controller → service → repository → model`. `dto` is used by `controller` only. `model` and `exception` know nothing about Spring.

**Dependencies in the pom:** `spring-boot-starter-web` and `spring-boot-starter-test`. The validation starter is dropped, because C3 leaves no Bean Validation annotations to evaluate.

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
| `DropResult drop(String learnerId, Predicate<String> eligible)` | 1. `LearnerIds.requireValid`. 2. If in `enrolled`: removes, then runs the private `promoteNext`. 3. Else if in `waitlist`: removes only. 4. Otherwise rejects with `NotRegisteredException` before any mutation. | `InvalidLearnerIdException`, `NotRegisteredException` |
| `Optional<Registration> registrationOf(String learnerId)` | Read-only lookup after validation. | `InvalidLearnerIdException` |
| `OfferingSummary summary()` | Read-only snapshot. | none |
| `private PromotionOutcome promoteNext(Predicate<String>)` | The loop from DESIGN §5. | none |

Eligibility is passed as a `Predicate`, not a boolean. It is evaluated only after validation and only for a genuinely new learner. This ordering matters: an eager lookup would run on a null id (a `ConcurrentHashMap` throws `NullPointerException` on a null key) and would waste work on duplicates. A duplicate request never re-checks eligibility, so a waitlisted learner who has since lost eligibility is still reported as waitlisted until promotion reaches them (Q1).

**Encapsulation rules:**
- The sets are never returned, and there are no getters for them. Results are immutable records.
- The aggregate does not know where eligibility comes from, which keeps it independent of storage.
- Every mutating method validates and checks preconditions before it mutates, so a rejected request leaves no partial state. The one multi-step mutation, `promoteNext`, only calls the predicate. The in-memory eligibility lookup cannot throw for a validated id, so the walk cannot be interrupted midway. A persistent implementation would need to revisit this.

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

- `ErrorCode` (enum): `INVALID_LEARNER_ID`, `MALFORMED_REQUEST`, `PREREQUISITE_NOT_MET`, `NOT_REGISTERED`.
- `CourseWaitlistException extends RuntimeException` (abstract): carries an `ErrorCode`.
- Subclasses: `InvalidLearnerIdException`, `PrerequisiteNotMetException`, `NotRegisteredException`. Each builds its own message from the learner id.

Unchecked exceptions are used because each is a request-level failure that the web layer translates, and nothing in the service recovers from them.

## 5. Repository Layer

### 5.1 `OfferingRepository`
- `CourseOffering find()`: returns the single offering.

No `save`, because the aggregate is mutated in place and nothing is persisted. A `save` would imply durability the system does not have.

**Javadoc contract:** the returned aggregate is live, shared and not thread-safe. Only `EnrollmentService` may call `find()`, and only while holding its lock. The abstraction does not protect the invariants. The service lock does. A persistent implementation would need a load-modify-save cycle with a transaction or version check, which is out of scope.

`InMemoryOfferingRepository` holds one `final CourseOffering`, built from `OfferingProperties`.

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
| `Registration getRegistration(String learnerId)` | `offerings.find().registrationOf(learnerId).orElseThrow(NotRegisteredException)` |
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
Java cannot enforce this with visibility alone, because the classes sit in different packages, and the repository interfaces are public. A reflection test could not prove otherwise, so none is used. The convention rests on two things:
1. **Documentation.** `EnrollmentService` is documented as the **sole intended consumer** of `OfferingRepository` and `LearnerEligibilityRepository`. The same statement appears in the javadoc of `CourseOffering` and of both repository interfaces.
2. **Structure.** Only `EnrollmentService` depends on the repositories. Controllers depend on `EnrollmentService` and DTOs. Records returned to controllers are immutable, so a controller cannot reach the aggregate through a result. The aggregate's state is private and exposed only through behavior methods.

Behavior is verified through service-level tests (§10), not by inspecting class structure. This is a stated convention, enforced by code review.

## 7. DTOs (`dto`)

All are records. JSON names match DESIGN §6. **None carries validation annotations (C3).**

| DTO | Fields | Notes |
|-----|--------|-------|
| `EnrollRequest` | `String learnerId` | A null or missing value reaches `LearnerIds` and becomes a 400 `INVALID_LEARNER_ID` |
| `PrerequisiteRequest` | `Boolean completed` | A null value is rejected as 400 `MALFORMED_REQUEST` by the controller. This is a payload-shape check, not an id rule. |
| `RegistrationResponse` | `learnerId`, `status`, `position` | `@JsonInclude(NON_NULL)`. Built by `from(Registration)`. |
| `DropResponse` | `learnerId`, `dropped`, `promotedLearnerId`, `removedIneligible` | `promotedLearnerId` is serialized as null, not omitted. |
| `OfferingResponse` | `capacity`, `enrolled`, `waitlisted`, `prerequisite` | |
| `PrerequisiteResponse` | `learnerId`, `completed` | |
| `ErrorResponse` | `code`, `message`, `timestamp` | |

Domain records are never serialized directly. The mapping is explicit, so a domain change cannot silently change the API.

## 8. Controller Layer

| Controller | Endpoint | Behaviour |
|------------|----------|-----------|
| `EnrollmentController` | `POST /api/v1/enrollments` | `enroll`. 201 for a new `ENROLLED`, 202 for a new `WAITLISTED`, 200 when `created=false`. |
| | `DELETE /api/v1/enrollments/{learnerId}` | `drop`. 200 with `DropResponse`. |
| | `GET /api/v1/enrollments/{learnerId}` | `getRegistration`. 200, or 404. |
| `OfferingController` | `GET /api/v1/offering` | `getSummary` |
| `LearnerController` | `PUT /api/v1/learners/{learnerId}/prerequisite` | `setPrerequisiteCompleted`. **Setup/simulation only (Q2)**, documented as such in the javadoc and README. |
| `GlobalExceptionHandler` | | See below. |

`GlobalExceptionHandler` (`@RestControllerAdvice`):
- `InvalidLearnerIdException` (body and path variables alike) → 400 `INVALID_LEARNER_ID`.
- `NotRegisteredException` → 404. `PrerequisiteNotMetException` → 422.
- `HttpMessageNotReadableException` → 400 `MALFORMED_REQUEST`.
- Any other exception → generic 500 with no internals leaked.
- Spring's own 405 and 415 keep their defaults.

Controllers hold no state, take no locks, validate nothing, and make no decisions beyond mapping results to status codes. They never receive or return the aggregate.

## 9. Configuration

- `OfferingProperties`: a `@ConfigurationProperties("course.offering")` record with `id`, `capacity` and `prerequisite`. **No validation annotations.** The `CourseOffering` constructor is the single validator.
- `AppConfig`: defines the `OfferingRepository` (building the aggregate from the properties), the `LearnerEligibilityRepository` and the `EnrollmentService`.
- `application.properties`: `course.offering.id`, `course.offering.capacity`, `course.offering.prerequisite`.
- Startup with capacity 0 or negative fails with an error whose cause is the constructor's message. A non-numeric capacity fails at property binding.

## 10. Test Responsibilities

| Level | Class | Responsible for | Spring? |
|-------|-------|-----------------|---------|
| Unit | `LearnerIdsTest` | Accepts and rejects the id patterns. Never trims. | No |
| Unit | `ModelRecordsTest` | Compact-constructor rules and unmodifiable lists | No |
| Unit | `CourseOfferingTest` | Every row of DESIGN §7. FIFO order, idempotence, no mutation on rejection, predicate not evaluated for duplicates or invalid ids, invariants after each step, constructor validation, a seeded random operation sequence | No |
| Unit | `InMemoryLearnerEligibilityRepositoryTest` | Unknown is false, set and read | No |
| Unit | `EnrollmentServiceTest` | Wiring only: the predicate reaches the aggregate, exceptions surface, the lock is released after an exception, `setPrerequisiteCompleted` validates the id. Mockito for the repositories. Does not repeat aggregate rules. | No |
| Concurrency | `EnrollmentServiceConcurrencyTest` | Real repositories, `ExecutorService`, a start latch. Many learners vs a small capacity; one learner from many threads; interleaved drops and enrolls; concurrent drops of one learner; eligibility flips during drops. Invariants checked at the end through the public API. | No |
| Web | `EnrollmentControllerTest`, `LearnerControllerTest`, `OfferingControllerTest`, `GlobalExceptionHandlerTest` | Status codes, JSON shape, error mapping, 400 for body and path ids. `@WebMvcTest` with a mocked service. | Slice |
| Smoke | `CourseWaitlistApplicationTests` | Context loads. Invalid capacity fails startup. | Full |

Concurrency tests use a fixed thread count and iteration count and a hard timeout. A passing run does not prove the absence of races, but a missing or broken lock should make them fail.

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

Each task ends with a green `mvn test` for its own tests. That statement applies only after JDK 21 is in place.

### T0: Project setup and toolchain
- **Objective:** a compiling Spring Boot 3.5.x, Java 21 skeleton with the layout in §2.
- **Files:** `pom.xml`, `CourseWaitlistApplication.java`, `application.properties`, `.gitignore`, `README.md`, `package-info.java` for each empty package. The existing `com.example.demo` scaffold and `HELP.md` are removed (approved earlier in principle: please confirm when T0 starts).
- **Dependencies:** a JDK 21. **Blocked on this machine until one is installed.**
- **Tests:** `CourseWaitlistApplicationTests` (context loads).
- **Acceptance:** `mvn -v` reports Java 21. `mvn clean test` passes. The pom lists only `starter-web` and `starter-test`, with `java.version` 21.
- **Verification:** run both commands and report the real output.

### T1: Exceptions and `LearnerIds`
- **Objective:** the error vocabulary and the single id validator.
- **Files:** `ErrorCode`, `CourseWaitlistException`, three subclasses, `LearnerIds`, `LearnerIdsTest`.
- **Acceptance:** null, empty, blank, padded, over-long (65 characters) and illegal-character ids are rejected. Valid ids, including 1 and 64 characters, pass unchanged. The regex appears in exactly one file.
- **Verification:** `LearnerIdsTest`, plus a search of the source to confirm the pattern appears once.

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

### T6: Concurrency tests
- **Objective:** evidence that the lock closes the races in §6.3.
- **Files:** `EnrollmentServiceConcurrencyTest`.
- **Acceptance:** all five scenarios in §10 pass across repeated runs, and each ends by asserting the invariants through the public API.
- **Verification:** run the class repeatedly. As a sanity check I temporarily remove the lock, confirm that at least one scenario fails, restore it, and report the result honestly. If the tests do not fail without the lock, that is a finding and the tests need strengthening.

### T7: DTOs
- **Objective:** the API shapes.
- **Files:** the seven records with `from(...)` mappers, and a JSON serialization test.
- **Acceptance:** JSON names match DESIGN §6. `position` is omitted for `ENROLLED`. `promotedLearnerId` is written as null. No DTO has validation annotations.
- **Verification:** the serialization test.

### T8: Controllers and handler
- **Objective:** the HTTP layer.
- **Files:** three controllers, `GlobalExceptionHandler`, `@WebMvcTest` classes.
- **Acceptance:** the status table in §8 holds. A bad id in the body and a bad id in the path both return 400 `INVALID_LEARNER_ID` with the `ErrorResponse` shape. Malformed JSON returns 400 `MALFORMED_REQUEST`. No stack trace reaches a client. Controllers depend only on `EnrollmentService` and DTOs.
- **Verification:** MockMvc tests per endpoint and per error code.

### T9: Configuration and wiring
- **Objective:** a working application.
- **Files:** `OfferingProperties`, `AppConfig`, `application.properties`, context tests.
- **Acceptance:** valid properties start the app. Capacity 0, negative and non-numeric each stop startup with a readable cause.
- **Verification:** context tests, then a manual run with `curl` covering the call order: PUT prerequisite, enroll, fill capacity, waitlist, drop and promotion.

### T10: README and final reconciliation
- **Objective:** keep the docs truthful.
- **Files:** `README.md`, final edits to DESIGN.md and LLD.md.
- **Acceptance:** every command in the README was run and its output matches. DESIGN.md and LLD.md agree with the code. The README explains that every learner starts ineligible, so a `PUT` must come before the first enroll.
- **Verification:** follow the README from a clean checkout.

## 12. Consistency Review: DESIGN.md vs LLD.md

Differences found while preparing this revision, and how each was resolved:

| # | Finding | Resolution |
|---|---------|------------|
| 1 | **DESIGN invariant 4 was wrong.** It allowed a free seat with only ineligible entries queued. That state cannot occur: a waitlist entry is created only when the offering is full, and the promotion walk only stops with a free seat when the queue is empty. | Fixed in DESIGN §4. The invariant is now "waitlist non-empty ⇒ enrolled == capacity", and `assertInvariants` checks exactly that. |
| 2 | **LLD draft 1 evaluated eligibility before validating the id.** `enroll(learnerId, boolean eligible)` forced the service to call `isEligible` first. A null id would throw `NullPointerException` in the `ConcurrentHashMap`, giving a 500 instead of a 400, and duplicates would trigger a pointless lookup. | Changed to `enroll(String, Predicate<String>)`, evaluated lazily after validation and only for new learners. |
| 3 | **LLD draft 1 put `@Min` and `@NotBlank` on `OfferingProperties`** and listed the validation starter, which duplicates the constructor's rules and contradicts the single-source principle in C3. | Removed. The constructor is the only validator, and the validation starter is dropped from the pom. DESIGN N4 and §9 were amended to match. |
| 4 | **LLD draft 1 said `assertInvariants` costs O(capacity).** | Corrected to O(min(E, W)), with a full complexity table in DESIGN §5. |
| 5 | **DESIGN's domain model listed a `LearnerRecord` entity** that LLD never creates, which sat awkwardly with C4's "no learner management abstractions". | DESIGN §3 now describes eligibility as a map with no class. |
| 6 | **DESIGN §9 (old) said "no repository"** and said the service owns the state. | Rewritten for C1 and C2. Responsibilities are now split between decide, serialize and supply. |
| 7 | **LLD draft 1 listed a duplicate enroll's position as free.** A duplicate of a waitlisted learner needs O(W) to compute the position. | Documented in both documents. |

**Still open, and not inconsistencies:**
1. **JDK 21 is not installed.** T0 and every later verification step wait on it. Documentation work is unaffected.
2. **Removal of the generated scaffold in T0.** The existing `com.example.demo` classes and `HELP.md` will be deleted when T0 starts. I will confirm that with you again before deleting.
3. **A leaked-reference risk remains by design.** `OfferingRepository.find()` is public, so "EnrollmentService is the sole consumer" (§6.4) is a documented convention enforced by review, not by the compiler or a test.
