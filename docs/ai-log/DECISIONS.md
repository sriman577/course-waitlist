# Decisions: proposed, accepted, edited and rejected, with evidence

This file lists the decisions behind the project. It answers four questions:

1. Which decisions did the **developer** propose or require?
2. Which **AI suggestions** did the developer accept?
3. Which did the developer **edit**?
4. Which were **rejected**, and which design alternatives were considered and not adopted?

**Evidence labels** are explained in [`README.md`](README.md). In short, **[Local transcript]** is exact
text from the session transcript, which is outside this repository. **[Repo]** is checkable from the
repository. The task files named in each row hold the quoted text.

**Selective, not complete.** The table lists decisions that can be tied to a quoted passage or to the
code. It omits routine approvals.

**What the transcript can and cannot show.** It shows who asked for what, and what the assistant said in
reply. It does not show who first thought of an idea. A row says "assistant proposed" only where an
assistant reply contains the proposal, and "developer required" only where a developer prompt contains
the requirement.

## 1. Decisions the developer proposed or required

| # | Decision | Task | Evidence |
|---|----------|------|----------|
| P1 | One offering, in-memory storage, no database, Docker, frontend or authentication. "Never claim tests passed unless executed." | T0 | [Local transcript] opening prompt, `T00-project-setup.md` |
| P2 | Design and low-level plan approved before any code. Every task held at a review gate. | all | [Local transcript] the prompts in every task file end with "wait for my review" or similar; [Repo] one commit per task |
| P3 | A repository interface with an in-memory implementation. | Planning | [Local transcript] prompt 2 and the assistant's reply, `00-design-and-planning.md` |
| P4 | `CourseOffering` owns the invariants; `EnrollmentService` owns the one lock; `LearnerIds` is the only id validator; eligibility has its own repository (C2 to C4). | Planning | [Local transcript] `00-design-and-planning.md` prompt 3; [Repo] LLD §1 |
| P5 | `assertInvariants()` is a correctness check, not a rollback mechanism. | Planning | [Local transcript] `00-design-and-planning.md` prompt 4 |
| P6 | Ineligible learners are rejected on entry; a waitlisted learner who loses eligibility stays until promotion reaches them. | Planning | [Local transcript] the answers to Q1 to Q4 in the planning round (`00-design-and-planning.md`); [Repo] DESIGN §11 |
| P7 | Boot 3.5.x and Java 21, installed locally without touching JDK 18 or the machine `JAVA_HOME`. | T0 | [Local transcript] `T00-project-setup.md` prompt 2 |
| P8 | Remove the rejected id from `InvalidLearnerIdException` messages. | T1 | [Local transcript] `T01-exceptions-and-learner-ids.md` prompt 2; [Repo] `e50ae1e` |
| P9 | Keep the stronger waitlist invariant: a non-empty waitlist requires a full offering (Revision 2). | T3 | [Local transcript] `T03-course-offering.md` prompt 2; [Repo] DESIGN §4 invariant 4 |
| P10 | No test seam for `assertInvariants()`; verify it by mutation. | T3 | [Local transcript] `T03-course-offering.md` prompt 2 |
| P11 | Repositories check only for null; id format stays in `LearnerIds`. | T4 | [Local transcript] `T04-repositories.md` prompt 2 |
| P12 | Latch coordination and bounded waits in lock tests, not a fixed sleep. | T5 | [Local transcript] `T05-enrollment-service.md` prompt 2 |
| P13 | Never claim a finite number of trials proves race freedom; control runs must show the exact expected test count. | T6 | [Local transcript] `T06-concurrency-tests.md` prompt 2 |
| P14 | No standalone reflection-based test; web-slice tests with a mocked service instead. | T8 | [Local transcript] `T08-controllers.md` prompt 2 |
| P15 | `CourseOffering` is not a Spring bean of its own. | T9 | [Local transcript] `T09-production-wiring.md` prompt 2 |
| P16 | Label 491 as a baseline, not a guarantee. Do not mention the capacity-31 survivor in the README. | T10 | [Local transcript] `T10-documentation.md` prompt 2 |

## 2. AI suggestions the developer accepted

| # | Suggestion | Task | Evidence |
|---|------------|------|----------|
| A1 | The assistant recommended that repositories check only for null, and that id format be checked in the model and service. | T4 | [Local transcript] the proposal table in `T04-repositories.md`, accepted in prompt 2. [Repo] `InMemoryLearnerEligibilityRepository` calls `Objects.requireNonNull` and nothing else; `InMemoryLearnerEligibilityRepositoryTest`. |
| A2 | "Scan then apply" promotion (Option B): every eligibility call before any change to the aggregate. | T3 | [Local transcript] the assistant's "my recommendation" in `T03-course-offering.md`, chosen in prompt 2. [Repo] `CourseOffering.planPromotion` and `applyPromotion`; a test where the predicate throws mid-walk and state is unchanged. |
| A3 | One `ReentrantLock` in `EnrollmentService` and one private `locked(Supplier)` helper for every public method. | T5 | [Local transcript] `T05-enrollment-service.md` prompt 2 (D1). [Repo] `EnrollmentService.locked`; `EnrollmentServiceTest`; `EnrollmentServiceConcurrencyTest`. |
| A4 | Verify encapsulation with `@WebMvcTest` slices and a mocked service. | T8 | [Local transcript] `T08-controllers.md` prompt 2 (item 4). [Repo] the four `@WebMvcTest` classes; LLD §6.4. |
| A5 | A wrapper exception and a `FailureAnalyzer`, because only a non-numeric capacity gave a readable startup report. | T9 | [Local transcript] `T09-production-wiring.md`. [Repo] `AppConfig.InvalidOfferingConfigurationException`, `OfferingConfigurationFailureAnalyzer`, `META-INF/spring.factories`, `AppConfigTest`. |

## 3. Suggestions and instructions the developer edited

| # | What was proposed, and what changed | Task | Evidence |
|---|-------------------------------------|------|----------|
| E1 | The first `InvalidLearnerIdException` echoed a sanitized copy of the rejected id. The developer asked for the echo to be removed. | T1 | [Local transcript] `T01-exceptions-and-learner-ids.md` prompts 1 and 2. [Repo] commits `6ebf56f` then `e50ae1e`; `LearnerIdsTest`. |
| E2 | The comment "from here on nothing can throw" was replaced by one that claims less. | T3 | [Local transcript] `T03-course-offering.md` prompt 3. [Repo] commit `c5ff5ce`. |
| E3 | The T5 lock test would have waited about 300 ms. The developer required latches and a bounded timeout. | T5 | [Local transcript] `T05-enrollment-service.md`. [Repo] the `Gate` class in `EnrollmentServiceTest`. |
| E4 | The developer's T2 brief asked for a list in `OfferingSummary`. The assistant showed that the approved LLD gives it only scalar fields, and the developer confirmed the LLD. | T2 | [Local transcript] `T02-value-types.md`. [Repo] `OfferingSummary` (five scalar components). |
| E5 | The assistant proposed relational rules in `DropResult`. The developer asked for them to be left out, because the aggregate owns those rules. | T2 | [Local transcript] `T02-value-types.md` ("Also in that proposal", then prompt 2 item 5). [Repo] `DropResult` has none of them. |
| E6 | After E1, the developer asked for a focused test that the rejected input is not in the message. | T1 | [Local transcript] `T01-exceptions-and-learner-ids.md` prompt 2. [Repo] `LearnerIdsTest`, `rejectedInputIsNeverExposedInTheMessage`. |

## 4. Rejected

Three different kinds of "rejected" appear here, and they are kept apart.

### Kind 1: AI suggestions rejected by the developer

| # | What was suggested | Task | Evidence |
|---|--------------------|------|----------|
| R1 | A reflection-based `EncapsulationTest` in the first LLD draft. The developer rejected it because reflection cannot prove that other components cannot reach the public repository interfaces. | Planning, T8 | [Local transcript] `00-design-and-planning.md` prompt 4 and the assistant's earlier reply. [Repo] LLD §6.4; no such test exists. |
| R2 | The assistant's first design had no repository layer. The developer's brief asked for one. | Planning | [Local transcript] `00-design-and-planning.md` prompts 1 to 2. [Repo] DESIGN §12, the "Repository layer" row; the repositories exist. |
| R3 | Bean Validation annotations on `OfferingProperties`, in the first LLD draft. They were removed after the single-validator decision. This is a suggestion superseded under a developer decision. It is not a rejection the developer stated in those words. | Planning | [Local transcript] the assistant's reply to prompt 3 ("I dropped the validation starter from the pom"). [Repo] LLD §12 finding 3; `pom.xml` has no validation starter; `OfferingProperties` has no annotations. |
| R4 | Mentioning in the README that the shipped capacity of 30 is not pinned by any test. | T10 | [Local transcript] `T10-documentation.md` prompt 2. [Repo] the README has no such statement. |
| R5 | A separate `CourseOffering` Spring bean. | T9 | [Local transcript] `T09-production-wiring.md`. [Repo] `AppConfig` defines three beans and none for `CourseOffering`; `AppConfigTest.theAggregateIsNotExposedAsABeanOfItsOwn`. |
| R6 | Two optional extras: a concurrency smoke test for the eligibility repository (T4a), and a reflection check that the model types are records (T2). | T2, T4 | [Local transcript] `T04-repositories.md` prompt 2 item 5 and `T02-value-types.md` prompt 2 item 6. [Repo] neither exists. |

### Kind 2: design alternatives considered and not adopted, with no AI attribution

The repository records the alternative. The session does not establish that the AI suggested it.

| # | Alternative not adopted | Where it is recorded |
|---|-------------------------|----------------------|
| D1 | Per-structure locks, or atomics with `ConcurrentHashMap`, instead of one lock | [Repo] DESIGN §12, "Locking" row |
| D2 | Eagerly purging ineligible waiters when eligibility changes | [Repo] DESIGN §12, "Ineligible removal" row |
| D3 | A `Deque` plus a separate set instead of `LinkedHashSet` | [Repo] DESIGN §12, "Waitlist structure" row |
| D4 | `409 Conflict` for a duplicate request instead of `200` | [Repo] DESIGN §12, "Duplicate handling" row |
| D5 | Restoring a re-enrolling learner's old position | [Repo] DESIGN §12, "Re-enroll after drop" row |
| D6 | Invariants in the service instead of the aggregate | [Repo] DESIGN §12, "Where invariants live" row |
| D7 | Addressing the offering by id in the URL | [Repo] DESIGN §12, "Offering in the API" row |

### Kind 3: developer requests declined on the assistant's evidence

| # | The request | What happened |
|---|-------------|---------------|
| X1 | The T3 brief said an all-ineligible remaining waitlist could coexist with an empty seat. | The assistant showed that DESIGN §4 #4 says the opposite. The developer kept the stronger invariant. [Local transcript] `T03-course-offering.md`. [Repo] DESIGN §4 invariant 4 and `CourseOffering.assertInvariants`. |
| X2 | The T8 brief framed the task as an encapsulation test with a reflection test as the initial idea. | The assistant pointed out that the LLD defined T8 as the controllers and that the reflection test had already been rejected. The developer confirmed controllers and no reflection test. [Local transcript] `T08-controllers.md`. |

## 5. Errors the assistant made, and how they were caught

These are the assistant's own errors, all recorded in the quoted replies.

| Task | Error | How it was caught | Evidence |
|------|-------|-------------------|----------|
| T2 | A mutation script printed "killed" for every mutant. It had parsed output that `-q` had suppressed. | The assistant compared against a control run. | [Local transcript] `T02-value-types.md` |
| T3 | A quoted `-Dtest` pattern matched nothing, so every mutant returned no result. | The script reported "no result" instead of "killed". | [Local transcript] `T03-course-offering.md` |
| T6 | A mutant first labelled "equivalent" added a delay inside the lock and tested nothing. | The assistant re-examined it. | [Local transcript] `T06-concurrency-tests.md` |
| T7 | The proposal said the Spring builder mapper writes ISO-8601 timestamps. It wrote a number. | The first test run failed. | [Local transcript] `T07-dtos.md` |
| T7 | Three null-check mutants survived a weak assertion. | Mutation testing. | [Local transcript] `T07-dtos.md` |
| T8 | The catch-all handler turned Spring's 405 and 415 into 500s. | The tests. | [Local transcript] `T08-controllers.md`; [Repo] the commit message of `533ceab` |
| T10 | A README run section left out the need for JDK 21 on the `PATH`, and one sentence overstated what had been verified. | Running the README's examples. | [Local transcript] `T10-documentation.md`; the earlier detail is in `../AI_USAGE_LOG.md` |
