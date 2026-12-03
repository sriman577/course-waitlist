# Course Enrollment and FIFO Waitlist: Design

Status: **Approved and implemented.** Application tasks T0 to T9 are complete, and T10 completed the documentation reconciliation of this document with the committed code. Companion document: `docs/LLD.md`, which records the classes, configuration, test inventory and task history.

This document keeps the original design rationale. Where the implementation refined the design, the text says so (for example the scan-then-apply form of promotion in §5, and the failure reporting in §6 and §9).

### Approved decisions (incorporated below)

| Ref | Decision |
|-----|----------|
| C1 | A repository layer exists (`OfferingRepository`, `LearnerEligibilityRepository`). |
| C2 | The `CourseOffering` aggregate owns the domain invariants. `EnrollmentService` owns the single `ReentrantLock`. |
| C3 | `LearnerIds` is the only implementation of learner-id validation. HTTP-level id failures surface as 400 through it. |
| C4 | Eligibility has its own small repository. No learner-management abstractions. |
| C5 | Enroll returns a result with a `created` flag, to tell new registrations from duplicates. |
| Q1 | Ineligible learners are rejected at request time. A learner who loses eligibility while waitlisted stays queued until promotion reaches them, is then removed, and the walk continues. |
| Q2 | `PUT /learners/{id}/prerequisite` is a setup/simulation API, not learner management. |
| Q3 | Dropping a non-registered learner returns 404. |
| Q4 | Java 21, Spring Boot 3.5.x, Maven. |

## 1. Scope

### In scope
- One course offering with a fixed, positive capacity and one prerequisite.
- Enroll, drop and status operations for learners.
- A FIFO waitlist with automatic promotion when a seat frees up.
- Idempotent duplicate requests.
- In-memory storage, safe under concurrent requests.

### Out of scope
- Multiple offerings, learner profiles, authentication, persistence, notifications.
- Capacity changes at runtime.
- Waitlist limits, since the queue is unbounded.
- Learner management of any kind. Eligibility is a simulation input (see F12).

## 2. Requirements

### Functional
| ID | Requirement |
|----|-------------|
| F1 | A learner can request enrollment. If a seat is free and the learner is eligible, they are `ENROLLED`. |
| F2 | If the offering is full and the learner is eligible, they are appended to the waitlist as `WAITLISTED`. |
| F3 | A learner holds at most one registration, either enrolled or waitlisted. |
| F4 | A learner who has not completed the prerequisite cannot enroll or join the waitlist. |
| F5 | Repeating an enroll request for a learner who is already enrolled or waitlisted changes nothing and returns the current status. |
| F6 | Dropping an enrolled learner frees a seat and triggers promotion. |
| F7 | Dropping a waitlisted learner removes them from the queue. It does not trigger promotion. |
| F8 | Dropping a learner with no registration is an error and changes nothing. |
| F9 | Promotion walks the queue from the head. Ineligible entries are removed. The first eligible learner is promoted and the walk stops. |
| F10 | A learner's status and waitlist position can be queried. |
| F11 | The offering summary shows capacity, enrolled count and waitlist length. |
| F12 | A setup/simulation operation that marks a learner's prerequisite as completed or not completed. It stands in for a real prerequisite source, which is out of scope. Eligibility has to be changeable, otherwise F9 could never be exercised. |

### Non-functional
| ID | Requirement |
|----|-------------|
| N1 | **Correctness under concurrency.** Enrolled count never exceeds capacity. No learner appears twice. FIFO order is never violated. |
| N2 | **Atomicity.** Each operation, including promotion, is all-or-nothing and observed as one step. |
| N3 | **Validation.** Bad input is rejected with a 4xx and never mutates state. |
| N4 | **Simplicity.** Single JVM, no external stores, no frameworks beyond Spring Web. Bean Validation is not used, because id validation lives in `LearnerIds` (C3). |
| N5 | **Testability.** Domain logic is separate from HTTP so it can be unit tested without Spring. |
| N6 | Performance is not a goal. Operations are O(waitlist length) at worst. |

## 3. Domain Model

```
CourseOffering (singleton, configured at startup)
  id            String
  capacity      int  (>= 1, immutable)
  prerequisite  String  (course code a learner must have completed)

Registration (derived, one per learner at most)
  learnerId     String
  status        ENROLLED | WAITLISTED
  position      Integer  (1-based when WAITLISTED; null, meaning "not applicable", when ENROLLED)

Eligibility (no class; a map held by LearnerEligibilityRepository)
  learnerId  ->  completedPrerequisite  boolean   (absent means false)
```

Internal state:
- Inside the `CourseOffering` aggregate:
  - `LinkedHashSet<String> enrolled`: membership checks are O(1).
  - `LinkedHashSet<String> waitlist`: gives FIFO order, O(1) membership, O(1) removal by id and O(1) removal of the head.
- Inside `LearnerEligibilityRepository`: a `ConcurrentHashMap<String, Boolean>` of learner records.

The aggregate is mutable and not thread-safe. It may only be reached through `EnrollmentService`, and only while that service holds its lock (see §8 and §9). The eligibility map is individually thread-safe, but every use of it still happens under the same lock, so a decision sees one consistent snapshot.

"Not registered" is the absence of the learner from both sets. It is not a stored state.

### Lifecycle

```mermaid
stateDiagram-v2
    [*] --> NOT_REGISTERED
    NOT_REGISTERED --> ENROLLED: enroll [eligible, seat free]
    NOT_REGISTERED --> WAITLISTED: enroll [eligible, full]
    NOT_REGISTERED --> NOT_REGISTERED: enroll [ineligible] rejected
    ENROLLED --> ENROLLED: enroll again (idempotent)
    WAITLISTED --> WAITLISTED: enroll again (idempotent)
    ENROLLED --> NOT_REGISTERED: drop (then promote head)
    WAITLISTED --> NOT_REGISTERED: drop
    WAITLISTED --> ENROLLED: promoted [reached at head, eligible]
    WAITLISTED --> NOT_REGISTERED: removed [reached at head, ineligible]
    NOT_REGISTERED --> NOT_REGISTERED: drop rejected (404)
```

## 4. Invariants

These hold at all times. They are enforced in two different ways:
- **Invariants 1, 2 and 4** are checked at runtime by the aggregate's private `assertInvariants()` at the end of every operation that changes state. It is an internal tripwire, not a rollback mechanism.
- **Invariants 3 and 5** span more than one operation (a position only improving over time, and a rejected request changing nothing), so a check of a single state cannot see them. They are verified by tests, including a seeded random sequence compared with an independent reference model.
- **Invariant 6** is structural: capacity is a `final` field validated once in the constructor.

Uniqueness within each collection and arrival order are structural too, because both are insertion-ordered sets.

1. `|enrolled| <= capacity`.
2. `enrolled ∩ waitlist = ∅`, so a learner is in at most one set.
3. The waitlist keeps insertion order. A learner's position only improves, never worsens.
4. If the waitlist is non-empty, then `|enrolled| == capacity`. This is the "no idle seat while anyone waits" rule. *(Revision 2 correction: the earlier wording allowed a free seat with only ineligible entries queued. That state cannot exist, because the promotion walk removes ineligible heads until a seat is filled or the queue is empty, and a waitlist entry is only created when the offering is full.)*
5. A rejected request (validation, ineligible, not registered) leaves all state identical.
6. Capacity is >= 1 and never changes.

## 5. Algorithms

### Enroll(learnerId)
```
validate(learnerId)
lock:
  if learnerId in enrolled   -> return ENROLLED   (idempotent, no change)
  if learnerId in waitlist   -> return WAITLISTED (idempotent, same position)
  if not eligible(learnerId) -> reject PREREQUISITE_NOT_MET
  if |enrolled| < capacity   -> add to enrolled, return ENROLLED
  else                       -> append to waitlist, return WAITLISTED(position)
```

### Drop(learnerId)
```
validate(learnerId)
lock:
  if learnerId in enrolled:
      plan = planPromotion()          -> {promoted?, skipped[]}   (reads only)
      remove learnerId from enrolled
      applyPromotion(plan)
  elif learnerId in waitlist:
      remove from waitlist
  else:
      reject NOT_REGISTERED   (no mutation)
```

### Promotion: scan, then apply (always under the lock)
The first design drew promotion as one loop that removed each head and then asked whether it was eligible. The implementation does the same thing in two steps, so that every call to the eligibility predicate happens **before** the aggregate changes. If the predicate threw, the aggregate would be unchanged. The observable results are identical.
```
planPromotion():                      // changes nothing
    skipped = []
    for candidate in waitlist, from the head:
        if eligible(candidate): return (candidate, skipped)
        skipped.add(candidate)
    return (none, skipped)            // nobody eligible: the whole queue is skipped

applyPromotion(plan):                 // calls no user-supplied code
    remove every entry of plan.skipped from the waitlist
    if plan.promoted: move it from the waitlist to enrolled
```
Ineligible entries are removed lazily, only when the walk reaches them. Learners behind the promoted one are never examined. Ineligible entries stay in the queue, and in everyone's position count, until the walk reaches them. Each promotion fills one seat, and a drop frees one, so one drop promotes at most one learner.

### Complexity
Let `W` be the waitlist length, `E` the enrolled count (at most capacity) and `r` the number of ineligible entries removed by one promotion.

| Operation | Cost |
|-----------|------|
| Enroll, new enrolled or new waitlisted | O(1). A new waitlist position is the new size. |
| Enroll, duplicate of an enrolled learner | O(1) |
| Enroll, duplicate of a waitlisted learner | O(W), to compute the current position |
| Drop of an enrolled learner | O(r + 1), each step being O(1) |
| Drop of a waitlisted learner | O(1) |
| Status query, waitlisted | O(W) |
| Status query, enrolled | O(1) |
| Summary | O(1) |
| Invariant check after a mutation | O(min(E, W)) |

## 6. API Contract

Base path `/api/v1`. JSON only. There is one offering, so it is implicit in the path.

| Method | Path | Purpose | Success |
|--------|------|---------|---------|
| POST | `/enrollments` | Enroll or join the waitlist | 201 new enrolled, 202 new waitlisted, 200 duplicate |
| DELETE | `/enrollments/{learnerId}` | Drop enrollment or waitlist entry | 200 with drop result |
| GET | `/enrollments/{learnerId}` | Status and position | 200 |
| GET | `/offering` | Summary | 200 |
| PUT | `/learners/{learnerId}/prerequisite` | Set completion flag. **Setup/simulation only**, not a learner-management API. | 200 |

### Examples

`POST /enrollments`, request `{"learnerId": "L-100"}`
```json
{ "learnerId": "L-100", "status": "WAITLISTED", "position": 3 }
```
For `ENROLLED`, `position` is omitted.

`DELETE /enrollments/L-001`
```json
{ "learnerId": "L-001", "dropped": "ENROLLED",
  "promotedLearnerId": "L-042", "removedIneligible": ["L-017"] }
```
When nothing is promoted, `promotedLearnerId` is null. When dropping a waitlisted learner, `promotedLearnerId` is null and `removedIneligible` is empty.

`GET /offering`
```json
{ "capacity": 30, "enrolled": 30, "waitlisted": 4, "prerequisite": "JAVA-101" }
```

`PUT /learners/L-100/prerequisite`, request `{"completed": true}` returns `{"learnerId":"L-100","completed":true}`.

### Error contract
```json
{ "code": "NOT_REGISTERED", "message": "Learner L-9 has no registration", "timestamp": "..." }
```

| Condition | HTTP | code |
|-----------|------|------|
| `learnerId` (request body or path variable) null, blank, too long or not `[A-Za-z0-9_-]{1,64}` | 400 | `INVALID_LEARNER_ID` |
| Malformed JSON, a missing body, or a body of the wrong shape | 400 | `MALFORMED_REQUEST` |
| `PUT .../prerequisite` with a null or missing `completed` | 400 | `MALFORMED_REQUEST` |
| Prerequisite not completed (or learner unknown) | 422 | `PREREQUISITE_NOT_MET` |
| Drop or status for a learner with no registration | 404 | `NOT_REGISTERED` |
| Any unexpected failure | 500 | `INTERNAL_ERROR` |
| Capacity < 1 or not a number in configuration | startup failure | n/a (see §9) |

The id rule is implemented once, in `LearnerIds`. Controllers and DTOs carry no copy of it, so every entry point (body and path) is judged by the same code and answers with the same 400. Framework-level failures such as 405 or 415 keep Spring's default responses and are outside this contract: the catch-all handler rethrows them rather than turning them into 500s.

Error messages never repeat the request. The rejected learner id is not echoed, malformed JSON and the 500 get fixed text, and an unexpected exception is logged on the server at ERROR with its stack trace and without the request payload.

Duplicates are not errors, which satisfies the idempotency rule. Capacity is configuration, not an API input. An invalid value stops the application at startup (fail fast).

## 7. Edge Cases

| Case | Behaviour |
|------|-----------|
| Seats available | Enrolled immediately, 201 |
| Offering full | Waitlisted at the tail, 202 |
| Duplicate enroll, already enrolled | 200, unchanged |
| Duplicate enroll, already waitlisted | 200, same position |
| Drop an enrolled learner | Seat freed, head of queue promoted |
| Drop a waitlisted learner | Removed, later learners move up, nobody promoted |
| Drop a non-registered learner | 404, no mutation |
| Drop twice in a row | First 200, second 404 |
| Enrolled learner drops while the queue is empty | Seat stays free |
| Head ineligible, next eligible | Head removed and reported, next promoted |
| Whole queue ineligible | All removed, seat stays free |
| Learner's prerequisite revoked while enrolled | Stays enrolled. Eligibility is only checked on entry and on promotion. |
| Learner's prerequisite revoked while waitlisted | Stays queued until the walk reaches them, then removed |
| Learner removed as ineligible completes the prerequisite later | Former position is not restored. They must send a new enrollment request and join at the tail (or are enrolled if a seat is free) |
| Dropped learner re-enrolls | Treated as new and goes to the tail of the queue |
| Learner id with surrounding whitespace | Rejected as invalid, not trimmed |
| Capacity 0, negative or non-numeric | App refuses to start |

## 8. Concurrency

### Risks
1. **Check-then-act overbooking.** Two threads both see one free seat and both enroll.
2. **Duplicate registration.** The same learner enrolls twice at once and appears in both sets.
3. **Drop and enroll race.** A newcomer takes the seat a drop just freed, jumping ahead of waitlisted learners.
4. **Concurrent drops.** Two drops each promote the same head learner.
5. **Torn reads.** A status read sees a learner in neither set mid-promotion.

### Approach
One `ReentrantLock`, owned by `EnrollmentService`, guards the whole offering state and the eligibility data. Every enroll, drop, eligibility update and read runs entirely inside it. With a single offering and in-memory data there is nothing to gain from finer locking, and one lock rules out all five risks:
- Check and mutate become one atomic step (risks 1, 2 and 4).
- Drop and promotion are one critical section, so a seat is never visible as free while someone eligible waits. A concurrent enroll either runs before the drop (sees full, queues behind everyone) or after the promotion (sees full again). This fixes risk 3.
- Reads take the lock too, which fixes risk 5.

Rules to keep it safe:
- The eligibility lookup happens inside the lock and takes no other lock, so there is no lock-ordering or deadlock risk. The eligibility map is a `ConcurrentHashMap` that is only ever used while the service lock is held.
- The `CourseOffering` aggregate is reachable only through `EnrollmentService`, and only under the lock. Controllers and other components get no reference to it and no access to its mutating methods.
- No I/O or additional application lock is acquired while holding the service lock. The eligibility predicate is invoked under that lock and performs an in-memory lookup in `InMemoryLearnerEligibilityRepository`, backed by `ConcurrentHashMap`. Promotion uses a scan-then-apply approach: all eligibility checks complete before aggregate state is mutated.
- Fair lock ordering is not required for correctness. FIFO is defined by the order in which requests acquire the lock.

"FIFO" means the order of lock acquisition. Requests that arrive at the same instant have no meaningful order beyond that.

## 9. Service Boundaries

```
controller   HTTP mapping, DTOs, error translation. No logic, no locks, no id validation.
service      EnrollmentService: orchestration and the single lock
model        CourseOffering aggregate (invariants, algorithms), immutable result records, LearnerIds
exception    domain exceptions and error codes
repository   OfferingRepository, LearnerEligibilityRepository and in-memory implementations
```
Dependencies point inward only: `controller → service → repository → model`.

Responsibilities are split deliberately:
- **`CourseOffering` decides.** It holds the invariants and the enroll, drop and promotion rules, and it has no knowledge of threads, Spring or storage.
- **`EnrollmentService` serializes.** It takes the lock, fetches the aggregate and the eligibility data, makes one call and releases the lock.
- **Repositories supply.** The offering repository returns the one live aggregate. The eligibility repository answers `isEligible` and records `setCompleted`.

The lock sits above the repositories, not inside them. A lock inside a repository would make each call atomic while a whole enroll or drop was not. The repository interface documents this contract, because handing out a live mutable aggregate means the abstraction itself protects nothing. A persistent implementation would need a load-modify-save cycle with a transaction or version check, which is out of scope.

Domain exceptions are mapped to HTTP codes in one `@RestControllerAdvice`.

**Production wiring (`config` package).** The offering configuration (`id`, `capacity`, `prerequisite`) is bound from `application.properties` (`course.offering.*`) into `OfferingProperties`, which has no validation annotations and no defaults. `AppConfig` defines three beans: the `OfferingRepository`, the `LearnerEligibilityRepository` and the `EnrollmentService`. The one `CourseOffering` is built inside the `OfferingRepository` bean method and is deliberately **not** a bean of its own, so it is reachable only through that repository. There is one live aggregate per application context.

The `CourseOffering` constructor is the only place the settings are validated, so an invalid value stops the application at startup. To keep that failure readable, `AppConfig` keeps the constructor's exception as the cause of a package-private wrapper exception, and `OfferingConfigurationFailureAnalyzer` (registered in `META-INF/spring.factories`) turns exactly that type into Spring Boot's "APPLICATION FAILED TO START" report. It shows the constructor's own message and the bound values, and restates no rule. A capacity that is not a whole number is reported by Spring Boot's own property-binding report, which names the property and the value. See LLD §9.

## 10. Test Strategy

The strategy was carried out as follows. LLD §10 lists every test class and its size: **491 automated tests in 17 classes** for the current code, run with `.\mvnw.cmd clean test`. The run that passed all 491 is recorded in the README "Status" section.

- **Unit.** Every row of the edge-case table in §7 is covered by `CourseOfferingTest`, which also checks the invariants after each step and compares thousands of random operations with an independent reference model. The value types, the id rule, both repositories and the DTOs have their own unit tests.
- **Service and locking.** `EnrollmentServiceTest` checks that each operation holds the lock for its whole body and releases it after every kind of failure.
- **Concurrency.** `EnrollmentServiceConcurrencyTest` drives the real service from many threads: enrolling many learners against a small capacity, one learner enrolling many times, concurrent drops of one learner, enroll and drop races, eligibility updates racing a promotion, FIFO under concurrency, and a mixed workload. Each assertion holds under every interleaving, or compares the outcome with the outcome of some serial execution. A finite number of trials cannot prove that races are impossible, so the likelihood of detecting a missing lock was measured by mutation testing.
- **Web layer.** The controllers and the error mapping are tested with `@WebMvcTest` and a mocked service. These tests also show that a controller declaring a dependency on a repository or the aggregate cannot start in the slice.
- **Configuration and whole application.** `AppConfigTest` covers the wiring and each invalid configuration. `CourseWaitlistApplicationTests` and `ProductionWiringEndToEndTest` run the whole application with the production configuration and no substitute beans.
- **Manual.** The packaged jar was started and driven with `curl` through the full flow, and was started with invalid properties to see the startup reports. These checks are manual and are not part of the automated suite.

## 11. Assumptions

1. Eligibility means "has completed the offering's prerequisite", held as a boolean per learner.
2. **Ineligible learners are rejected at request time** (confirmed, Q1). The only way an ineligible entry exists in the queue is that their eligibility was revoked after they joined. Such an entry is retained until promotion reaches it, then removed, and the walk continues. A removed learner is simply not registered: completing the prerequisite afterwards does not give back the old position, and they must enroll again and join at the tail.
3. A learner we have no record of counts as ineligible.
4. A dropped learner who re-enrolls goes to the back of the queue.
5. Learner identity is a client-supplied string. There is no authentication, and anyone can drop anyone.
6. There is one offering, so it is not addressed in URLs.
7. State is lost on restart.

## 12. Tradeoffs

| Decision | Chosen | Alternative | Why |
|----------|--------|-------------|-----|
| Locking | One coarse lock | `ConcurrentHashMap` and atomics, or per-structure locks | The invariants span two collections. A single lock makes them trivially correct, and load is not a requirement. |
| Ineligible removal | Lazy, at promotion | Eagerly purge when eligibility changes | Matches the brief and keeps the eligibility update O(1). The cost is that the queue can briefly count stale entries in positions. |
| Waitlist structure | `LinkedHashSet` | `Deque` plus a separate set | One structure gives FIFO, O(1) membership and O(1) drop. Position is O(n) to compute, which is fine here. |
| Duplicate handling | 200 with current state | 409 Conflict | The brief asks for idempotency. |
| Re-enroll after drop | Back of queue | Restore the old position | Simpler, and fair to those who stayed. |
| Repository layer | Interfaces plus in-memory implementations (C1) | No repository, state inside the service | Gives a seam for storage and keeps collection types out of the service. The cost is that a live mutable aggregate is handed out, so safety rests on the service lock (see §9). |
| Where invariants live | In the `CourseOffering` aggregate (C2) | In the service | Rules become testable single-threaded with no locks or mocks. The service stays a thin serializer. |
| Offering in the API | Implicit | `/offerings/{id}/...` | Only one exists. The path can be extended later without changing semantics. |

## 13. Resolved Questions and Remaining Open Items

Resolved by approval (see the table at the top): reject-on-entry (Q1), PUT as a simulation API (Q2), 404 on invalid drop (Q3), Java 21 with Spring Boot 3.5.x (Q4).

There are no open design items. Known limitations, all by design for this scope: state is in memory and lost on restart, there is one offering whose capacity cannot change at runtime, there is no authentication, a waitlisted learner who is removed as ineligible loses their original FIFO position and must re-enroll at the tail (§7, §11), and "`EnrollmentService` is the sole consumer of the repositories" is a documented convention supported by structure, a web-slice check and code review, and not enforced by the compiler (LLD §6.4).
