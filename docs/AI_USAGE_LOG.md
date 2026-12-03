# AI Usage Log

This log records how AI assistance was used to build this project. It is written to be checked, so
every statement is labelled with the kind of evidence behind it.

## How to read this log

| Label | Meaning |
|-------|---------|
| **[Session]** | Reconstructed from the working session between the developer and the AI assistant. The session transcript is **not stored in this repository**, so these statements are a summary written afterwards. They cannot be checked from the repo alone. |
| **[Local transcript]** | Read from the Claude Code session transcript for this project, a file on the developer's machine **outside this repository**. It is the original record, but a reviewer of the repository alone cannot open it. |
## Detailed record

This file is the summary. The detail is in [`ai-log/`](ai-log/README.md), one file per task from the
design phase through T10. Each task file quotes the developer's prompts and the assistant's replies
from the session transcript, then states the decision, the files affected and the verification
evidence. Every quotation was checked mechanically against the transcript text.

- [`ai-log/DECISIONS.md`](ai-log/DECISIONS.md) lists the decisions the developer proposed or required,
  and the AI suggestions that were accepted, edited or rejected, each with its evidence.
- The quotations are excerpts, not the full transcript. The transcript stays on the developer's machine.
  Anything not quoted in `ai-log/` is still a **[Session]** summary.

## Who did what: developer versus Claude

This table separates the two parties. It only restates what the sections below already record.

| | Developer | Claude (the assistant) |
|---|---|---|
| **Decisions** | Set the scope and the ground rules; approved or rejected each design and task proposal; chose the waitlist policy (reject ineligible learners on entry, remove a revoked waiter only when promotion reaches them); chose Revision 2 of the invariant and scan-then-apply promotion. **[Local transcript]** | Made none that were binding. It proposed options, and the developer decided. |
| **Suggestions** | Asked for changes after review (E1 to E6 below). | Drafted the designs, the code, the tests and the documents, and proposed the alternatives that are listed as accepted, edited or rejected below. **[Session]** |
| **Verification** | States that they ran `.\mvnw.cmd clean test` and started the jar themselves, and reviewed the code diffs. **[Developer statement]**: the repository holds no record of these runs. | Ran the builds and test suites, the mutation checks, the audits and the `curl` checks against the jar, and reported the results. **[Session]** The final 491-test run is described under "Test results". |
| **Not independent** | A second Claude session used as a reviewer is AI feedback, not human review. | Its own checks were requested by the developer, and it is the same tool that wrote the code. They show the code behaves as tested. They are not an independent audit. |

## My review and verification

*The decisions and statements in this section are the developer's. The wording was drafted with the
assistant's help, as the assistant's co-author trailer on its commits shows, so read it as the
developer's account reviewed and kept by them, not as a contemporaneous note. Each item states its
evidence. Items the repository cannot show are the developer's own statements and are labelled
**[Developer statement]**.*

**Decisions and requirements I gave [Local transcript].**
- I fixed the scope in my opening prompt: one offering, in-memory storage, no database, Docker,
  frontend or authentication, and "Never claim tests passed unless executed".
- I required a design for approval (`docs/DESIGN.md`), then a low-level design (`docs/LLD.md`), before
  any implementation, and I held each later task at an approval gate.
- I approved the repository layer, `CourseOffering` owning the invariants, a single id validator, and a
  separate eligibility repository, and chose to reject ineligible learners at request time while
  keeping waitlisted learners who lose eligibility until promotion reaches them.
- I asked for the rejected learner id to be removed from the exception message (T1 follow-up), and for a
  focused test of that.
- I reviewed the waitlist invariant alternatives and selected Revision 2, including the rule that a
  non-empty waitlist implies the offering is full. I also chose scan-then-apply promotion and refused a
  test-only seam for the invariant check.
- I declined a reflection-based encapsulation test and preferred testing through the service's public
  behavior.
- I required latch-based coordination in lock tests, and an exact-count control run before any
  mutation result was trusted.

**Evidence I reviewed.**
- The proposals, diffs, test totals and mutation results that the assistant reported before each
  approval, as shown by my approval prompts referring to them (for example "T1 review", "T2 has been
  reviewed", "We have completed and reviewed T3"). **[Local transcript]**
- I personally reviewed the code diffs. **[Developer statement]**

**Checks I personally performed [Developer statement].** During the project I ran
`.\mvnw.cmd clean test` myself and started the application JAR myself. The repository cannot show
these runs, and I have not recorded their output here.

**Checks the assistant performed [Session].** The mutation checks, the audits, and the `curl`/API
checks against the packaged jar. I asked for these and read the reports. I did not perform them, and
I do not claim to have. The assistant also ran Maven test runs for each task, which I asked for.

**Second Claude session as an AI review [Local transcript, Developer statement].** I also used a
second, separate Claude Code session (one prompt, 2026-12-03 22:15 to 22:18 UTC) in which I asked
Claude to act as a reviewer of the project and give honest feedback, and I considered its findings.
That is **AI-generated feedback, not an independent human review**. It is not proof of correctness,
and this log does not reproduce its content or say which of its points led to a change.

**Where my review changed the outcome [Repo].** Commits `e50ae1e` (id no longer echoed) and `c5ff5ce`
(comment corrected) follow review requests of mine.

## Working method

**[Session]** The work followed one repeating cycle for each task, and the committed documents
`docs/DESIGN.md` and `docs/LLD.md` record its results:

1. **Plan before code.** The assistant first wrote the design (`DESIGN.md`), then a low-level design
   with a task breakdown (`LLD.md`). Both were revised after developer feedback before any
   implementation began. LLD section 1 and the "Approved decisions" table at the top of DESIGN list the
   decisions the developer settled (labelled C1 to C5 and Q1 to Q4).
2. **Proposal for each task.** For most tasks the assistant presented a proposal first (files,
   signatures, tests, open questions) and implemented only after the developer's answer.
3. **Implementation and verification.** The assistant implemented the task, ran the full build and
   reported the real output.
4. **Mutation checks.** For several tasks the assistant temporarily broke the production code to see
   whether the tests would notice, then restored it and compared file hashes.
5. **One commit per task**, with a message describing what changed.

**[Repo]** The commit messages and the LLD "as delivered" notes are consistent with this cycle. They
do not by themselves prove who approved what.

## Task log

Commit times are from `git log` and are local to the developer's machine.

### T0: Project setup and toolchain
- **Objective [Repo, LLD T0]:** a compiling Spring Boot 3.5 and Java 21 skeleton with the approved
  package layout.
- **AI assistance:** **[Session]** created the Maven project, `.gitignore` additions and README, and
  downloaded Amazon Corretto 21 after the developer approved it. The machine had only JDK 18.
- **Verification [Repo/Session]:** the JDK download was checked against Amazon's published MD5, and
  `.\mvnw.cmd -v`, `clean test` and `clean package` were run with JDK 21 and reported. The wrapper
  commands in the README were run before being documented.
- **Commits:** `fd6cda1` (initialize), `360a09b` (wrapper commands).

### T1: Exceptions and learner-id validation
- **Objective [Repo, LLD T1]:** the error vocabulary and a single authority for learner-id rules.
- **AI assistance:** **[Session]** wrote `LearnerIds`, the exception types and 73 tests.
- **Design change after review [Repo]:** the commit `e50ae1e` removed the rejected id from the error
  message, because sanitising control characters did not cover invisible Unicode. **[Session]** the
  developer asked for this change after reviewing T1.
- **Verification:** **[Session]** mutation checks on the id pattern (padding allowed, 65 characters
  allowed) were detected by the tests, and the source was restored.
- **Commits:** `6ebf56f`, `e50ae1e`.

### T2: Immutable value types
- **Objective [Repo, LLD T2]:** `Registration`, `EnrollmentResult`, `DropResult`, `OfferingSummary`
  and `RegistrationStatus`.
- **AI assistance:** **[Session]** the assistant noticed that the developer's brief mentioned a list in
  `OfferingSummary` that the approved LLD did not contain, and asked before proceeding. The developer
  confirmed the LLD shape.
- **Verification:** **[Session]** 72 tests. A first mutation run produced misleading output because of
  a harness fault (the "killed" labels were not backed by real results); the assistant re-ran it with
  a validated control count and reported both the fault and the corrected result.
- **Commit:** `065d7e6`.

### T3: The `CourseOffering` aggregate
- **Objective [Repo, LLD T3]:** every enrollment rule in one framework-free class.
- **AI assistance:** **[Session]** the proposal flagged an inconsistency between the developer's brief
  and the approved design (whether a free seat can coexist with an all-ineligible queue). The
  developer chose to keep the design's stronger invariant. The developer also chose scan-then-apply
  promotion (all eligibility checks before any change to the aggregate).
- **Verification:** **[Session]** 70 tests, including a seeded random-sequence comparison against an
  independent reference model. Mutation checks found that two surviving mutants were equivalent, and
  one was a harness mistake that the assistant corrected before reporting.
- **Commits:** `9552da8`, plus `c5ff5ce` (a comment corrected at the developer's request).

### T4a and T4b: Repositories
- **Objective [Repo, LLD T4]:** the flag store for eligibility and the holder of the single offering.
- **AI assistance:** **[Session]** proposal, then implementation. The developer decided that
  repositories only check for null and leave id validation to `LearnerIds`, and that the work be
  committed in two separate steps.
- **Verification:** **[Session]** 46 and 9 tests. A mutation check on the eligibility repository
  validated its null checks by message, not only by exception type.
- **Commits:** `53db790` (T4a), `f5f2d4a` (T4b).

### T5: `EnrollmentService`
- **Objective [Repo, LLD T5]:** the single lock and the orchestration.
- **AI assistance:** **[Session]** proposal with eight decisions, which the developer approved with
  refinements (for example, coordinate lock tests with latches, not fixed sleeps).
- **Verification:** **[Session]** 64 tests. Lock behaviour is checked from a second thread because the
  lock is reentrant. 24 of 25 mutants were killed. The survivor (`lock()` moved inside `try`) was
  judged equivalent with an argument.
- **Commit:** `2796b24`.

### T6: Concurrency tests
- **Objective [Repo, LLD T6]:** evidence that the single lock closes the races.
- **AI assistance:** **[Session]** designed the scenarios and a serial-outcome checker that replays
  every interleaving, as approved in a proposal.
- **Verification:** **[Session]** 24 tests, run 8 times without failure. Mutants that removed the
  lock were detected. An earlier mutant labelled equivalent was shown by the assistant to be
  mislabelled, and a stronger replacement was killed. A finite number of trials does not prove the
  absence of races, and the tests say so.
- **Commit:** `fd01b15`.

### T7: DTOs
- **Objective [Repo, LLD T7]:** the API request and response records.
- **AI assistance:** **[Session]** proposal and implementation. The assistant's proposal claimed that a
  Spring-built JSON mapper would write timestamps as ISO-8601 text. The first test run showed this was
  wrong, the assistant checked the real application context, and the test setup was corrected.
- **Verification:** **[Session]** 50 tests. Three weakly asserted null checks were found by mutation
  and strengthened.
- **Commit:** `fe9df30`.

### T8: Controllers and exception handler
- **Objective [Repo, LLD T8]:** the HTTP layer.
- **AI assistance:** **[Session]** the developer first described T8 as an encapsulation test. The
  assistant checked the approved LLD, pointed out the conflict with the earlier decision to drop a
  reflection test, and recommended web-slice tests instead, which the developer approved.
- **Defect found by tests [Repo]:** the catch-all handler turned Spring's own 405 and 415 into 500
  responses. The commit message records the fix.
- **Verification:** **[Session]** 46 tests. 21 mutants killed. A controller given a forbidden
  dependency failed to start in the web slice.
- **Commit:** `533ceab`.

### T9: Production configuration and wiring
- **Objective [Repo, LLD T9]:** replace T8's temporary test wiring with real configuration.
- **AI assistance:** **[Session]** measured on a scratch copy what an operator sees for invalid
  configuration and found that only a non-numeric capacity gave a readable report. A startup failure
  analyzer was proposed, and the developer approved it.
- **Verification:** **[Session]** 31 new tests. The packaged jar was started and driven with `curl`
  through enroll, fill, waitlist, FIFO promotion and lazy removal, then stopped. The first manual
  attempt was invalid because Windows PowerShell stripped quotes from inline JSON. The assistant
  diagnosed this and redid the run.
- **Commit:** `6f867b1`.

### T10: Documentation reconciliation
- **Objective [Repo, LLD T10]:** make README, DESIGN and LLD match the code.
- **AI assistance:** **[Session]** a full README rewrite and targeted edits to DESIGN and LLD. The
  README examples were run against the packaged jar. This found that the `java` used to run the jar
  must be JDK 21, which the README now states.
- **Verification:** **[Session]** 491 tests, stale-phrase search, a check that every class and file
  named in the documents exists, and a check that only the three documents changed.
- **Commits:** `f26a35e`, `c04127e`.

### Final audits, this log, and its completion
- **[Session]** An audit-only pass checked the delivered work against the requirements. It found two
  small items and one missing artifact (this log). That pass made no change to the repository.
- **[Repo]** Former commit `1240d28` (since squashed into the final commit when history was rewritten; "docs: add AI usage log and clarify
  error responses") added the first version of this log and a README correction about framework error
  responses.
- **[Session]** A second, requirements-traceability audit checked the work against the supplied
  requirements baseline. It found that the first version of this log did not explicitly separate
  accepted, edited and rejected AI suggestions, and that its commit count had become stale. It made no
  change to the repository.
- **[Repo]** The commit that adds the "Decision traceability" section below, and corrects the count,
  is the one that completes this log. Its hash is not written here, because a commit cannot contain its
  own hash. Find it with `git log -- docs/AI_USAGE_LOG.md`.

## Test results

- **[Repo, reproducible] The verified run.** On 2026-12-04, `.\mvnw.cmd clean test` ran
  **491 tests, 0 failures, 0 errors, 0 skipped** (BUILD SUCCESS) on JDK 21 (Corretto 21.0.13.1) with
  Maven 3.10.2. It ran on former commit `c5d5373` (since squashed into the final commit when history was rewritten) plus documentation changes that were not yet committed.
  Later documentation wording edits were not part of that run. No Java source, test, build
  configuration or `application.properties` changed after it. The assistant performed the run at the
  developer's request.
- **Code versus documentation commits [Repo].** The last commit that changed Java source or `pom.xml` is
  `6f867b1`. Every later commit changes only documentation, which `git diff 6f867b1 HEAD -- src pom.xml`
  confirms is empty. Markdown files are not part of the build, so documentation edits cannot change the
  test result. Anyone can rerun the suite.
- **[Repo]** The per-class counts are in `docs/LLD.md` section 10.
- **[Session]** The per-task test counts in the task log above come from the reports made at the time.
  Only the final total of 491 is the verified run described here.
- **Manual checks** against the packaged jar (T9 and T10) used `curl.exe` on Windows PowerShell. They
  are not part of the automated suite.

## Decision traceability: accepted, edited and rejected suggestions

This section answers directly: which AI suggestions were **accepted**, which were **edited** after
developer review, and which were **rejected**. It is selective, not a complete list of every
suggestion. [`ai-log/DECISIONS.md`](ai-log/DECISIONS.md) carries the same items (same identifiers) with
the supporting transcript excerpts, and adds the decisions the developer proposed or required.
Where this section says an item is **[Session]**, the matching task file in `ai-log/` quotes the
transcript passage behind it. Each entry gives what was proposed, what the developer decided, where it shows up in the
repository, and how it was verified.

**How attribution is labelled.** Whether a suggestion came from the assistant or the developer, and what
the developer decided, is **[Session]** evidence: the transcript is not in the repository, so it is a
reconstruction. What is **[Repo]** is the outcome: the code, the documents, the commit history and the
tests. An entry whose origin is not established by the session is labelled as a **design alternative**
and not attributed to the AI.

**A limit that matters here.** The first commit (`fd6cda1`) already contains the design documents in
their reviewed form. Git therefore does not hold the earlier drafts, and the original wording of the
suggestions below is **[Not available]**. Where an entry says what was proposed, that is a description,
not a quotation.

### Accepted

| # | Suggestion (origin) | What the developer accepted | Where it is in the repository | Verification |
|---|---|---|---|---|
| A1 | **[Session]** In T4 the assistant recommended that repositories check only for null and leave learner-id format validation to `LearnerIds`. The transcript shows the recommendation. It does not show an alternative being offered. | Accepted, with the developer's decision to keep format validation centralized. | **[Repo]** `InMemoryLearnerEligibilityRepository` calls `Objects.requireNonNull` and nothing else; its Javadoc says callers must supply validated ids. | **[Repo]** `InMemoryLearnerEligibilityRepositoryTest` checks null handling, and that unusual non-null ids are stored as given. The assistant also ran mutation checks, including one removing the null check. |
| A2 | **[Session]** In T3 the assistant proposed "scan then apply" promotion (Option B): make every eligibility call before changing the aggregate, so a throwing predicate leaves it unchanged. | Accepted, in the developer's reply that approved the T3 plan. | **[Repo]** `CourseOffering.planPromotion` and `applyPromotion` (lines 174 and 185); LLD §3.4; DESIGN §5. | **[Repo]** `CourseOfferingTest` has a test where a predicate throws mid-walk and state is unchanged. The assistant also ran mutation checks that injected non-atomic promotion. |
| A3 | **[Session]** A single `ReentrantLock` owned by `EnrollmentService`, with one private `locked(Supplier)` helper through which every public method runs. | Accepted. The developer then added refinements, which are recorded under E3 below. | **[Repo]** `EnrollmentService.locked` (line 105); the only lock in `src/main`. | **[Repo]** `EnrollmentServiceTest` (lock held and released, checked from a second thread) and `EnrollmentServiceConcurrencyTest`. |
| A4 | **[Session]** In T8 the assistant recommended verifying encapsulation with `@WebMvcTest` slices and a mocked service, rather than a reflection test. | Accepted. | **[Repo]** The four `@WebMvcTest` classes; LLD §6.4. | **[Session]** The assistant temporarily gave a controller each of three forbidden dependencies and showed the slice failed to start every time. The source was restored. |
| A5 | **[Session]** In T9 the assistant measured the startup failure output on a scratch copy and proposed a wrapper exception plus a `FailureAnalyzer`, because only a non-numeric capacity gave a readable report. | Accepted. | **[Repo]** `AppConfig.InvalidOfferingConfigurationException`, `OfferingConfigurationFailureAnalyzer`, `META-INF/spring.factories`; LLD §9. | **[Repo]** `AppConfigTest`. **[Session]** The packaged jar was started with each invalid property and the reports were read. |
### Edited

These are suggestions the developer reviewed and changed, or asked the assistant to change.

| # | What was proposed, and what changed | Where it is in the repository | Why |
|---|---|---|---|
| E1 | **T1 error message.** **[Repo]** The first T1 commit (`6ebf56f`) had `InvalidLearnerIdException(String rejectedId, String ruleDescription)`, which put a quoted, truncated copy of the rejected id in the message and replaced control characters. After review, commit `e50ae1e` changed the constructor to take only `ruleDescription`, so the message no longer contains the input at all. **[Session]** The developer asked for this change. | **[Repo]** `InvalidLearnerIdException`; `LearnerIdsTest` (tests that the message is identical for every invalid input and never contains the input, including zero-width and bidirectional characters). | Sanitising control characters did not cover invisible Unicode, so echoing the input was removed rather than patched. |
| E2 | **T3 comment.** **[Repo]** The comment after `enrolled.remove(learnerId)` read `// from here on nothing can throw`. Commit `c5ff5ce` replaced it with `// No user-supplied code or expected validation runs after this point.` **[Session]** The developer specified the replacement. | **[Repo]** `CourseOffering.java` line 128; the commit message of `c5ff5ce`. | The old claim was broader than what the code guaranteed. Only the comment changed, with no logic change. |
| E3 | **T5 lock tests.** **[Session]** The assistant's T5 proposal included a lock-held test that asserted a probing thread was still blocked after about 300 ms. The developer approved the plan but required latch coordination instead of relying on a fixed timing assertion. The original proposal text is **[Not available]**, so only the outcome can be cited. | **[Repo]** `EnrollmentServiceTest`: the `Gate` class with two `CountDownLatch`es and `awaitParkedOrFinished`, which waits on the probe thread's state with a bounded timeout. | A fixed sleep-based assertion depends on scheduler timing. |
| E4 | **T2 `OfferingSummary` and `DropResult`.** **[Session]** The developer's T2 brief asked for a defensive copy of the list in `OfferingSummary`. The assistant pointed out that the approved LLD gave `OfferingSummary` only scalar fields and asked before proceeding. The developer confirmed that `OfferingSummary` keeps its five scalar fields and the copy applies to `DropResult.removedIneligible`. This edits the developer's instruction on the assistant's evidence. | **[Repo]** `OfferingSummary` (five scalar components); `DropResult` (`List.copyOf` in the compact constructor). | The brief and the approved design disagreed. |
| E5 | **T2 relational rules.** **[Session]** The assistant proposed extra consistency checks in `DropResult` (for example, that a waitlisted drop promotes nobody). The developer asked for them to be left out. **[Repo]** `DropResult` contains none of them. | **[Repo]** `DropResult.java`; LLD §3.3 note on `DropResult`. | `CourseOffering` owns those business rules. |
| E6 | **T1 follow-up, test shape.** **[Session]** After the T1 change in E1, the developer asked for a focused test showing the rejected input is not exposed in the message. **[Repo]** `LearnerIdsTest` contains it, including inputs with zero-width and bidirectional characters. | **[Repo]** `LearnerIdsTest` (`rejectedInputIsNeverExposedInTheMessage`, `messageIsIdenticalForEveryKindOfInvalidInput`). | Requested as part of the same edit. |

### Rejected

**Three different kinds of "rejected" appear here, and they are kept apart.** The first kind is an AI
suggestion that the developer rejected. The second is a design alternative that was considered and not
adopted, where the session does not establish that it was an AI suggestion. The third is a developer
request that was declined on the assistant's evidence. Only the first kind is an "AI suggestion
rejected".

R3 is borderline and is labelled that way in its row. Two further items are **not** listed as
developer rejections, because they were the assistant correcting its own first draft: evaluating
eligibility before validating the id, and describing the invariant check as costing O(capacity)
(LLD §12 findings 2 and 4). They are covered in "What the AI got wrong" below.

#### Kind 1: AI suggestions rejected by the developer

| # | What was suggested | Decision and evidence | Cross-reference |
|---|---|---|---|
| R1 | **[Session]** The assistant's first LLD draft proposed a reflection-based `EncapsulationTest` that would assert controllers hold no field, parameter or return type of the aggregate or repositories. | **[Session]** The developer rejected it in the review that produced LLD Revision 3, on the ground that reflection cannot prove that other components cannot reach the public repository interfaces. **[Repo]** No such test exists; the LLD header at that revision and §6.4 record the removal. | **[Repo]** LLD §6.4 ("A reflection-based test was considered and rejected (Revision 3)"). |
| R2 | **[Session]** The assistant's first design (DESIGN as first drafted) kept the offering state inside the service with **no repository layer**. | **[Session]** The developer asked for a repository layer (approved change C1). **[Repo]** The repositories exist. | **[Repo]** DESIGN §12, the "Repository layer" row (alternative: "No repository, state inside the service"); LLD §1 (C1); LLD §12 finding 6. |
| R3 | **[Session]** The assistant's first LLD draft put Bean Validation annotations (`@Min`, `@NotBlank`) on `OfferingProperties` and listed the validation starter. | **[Repo]** LLD §12 finding 3 records it as "LLD draft 1" and records its removal. **[Session]** It was removed in the revision that followed the developer's C3 decision (one validator for ids) and the instruction that the `CourseOffering` constructor be the single validator. The assistant, not the developer, wrote the removal into the documents, so this is an AI suggestion **superseded under** a developer decision, not a rejection the developer stated in those words. | **[Repo]** LLD §12 finding 3; DESIGN N4; `pom.xml` (no validation starter); `OfferingProperties` (no annotations). |
| R4 | **[Session]** In T10 the assistant's proposal (decision E) asked whether the README should also mention that the shipped capacity of 30 is not pinned by any automated test. | **[Session]** The developer decided the README should not mention it. **[Repo]** The README contains no such statement. This is a rejected AI suggestion about documentation scope, and not about the code. | **[Repo]** `README.md` (absence). |
| R5 | **[Session]** In T9 the assistant's proposal recommended a **separate `CourseOffering` Spring bean**, for easier identity tests. | **[Session]** The developer decided against it (decision D3): the aggregate is built inside the `OfferingRepository` bean method. **[Repo]** `AppConfig` defines three beans and no `CourseOffering` bean; `AppConfigTest.theAggregateIsNotExposedAsABeanOfItsOwn` asserts it. | **[Repo]** LLD §9. |
| R6 | **[Session]** The assistant offered two optional extras that the developer declined: in T4a, a small concurrency smoke test for the eligibility repository, and in T2, a reflection check that the model types are records. | **[Session]** Both were declined. In T4a the developer said real concurrency verification belongs in the service-level tests (T6). In T2 the developer said not to add a reflection-based record-shape test. **[Repo]** neither exists: a search of `InMemoryLearnerEligibilityRepositoryTest` finds no thread, executor or latch, and a search of `ModelRecordsTest` finds no `getRecordComponents`, `isRecord` or `getDeclaredFields`. | **[Repo]** the two test classes (absence of the code). |

#### Kind 2: Design alternatives considered and not adopted, with no AI attribution

For these, the repository records the alternative, but the session does not establish that the AI
suggested it, so they are not counted above.

| # | Alternative not adopted | Where it is recorded |
|---|---|---|
| D1 | Per-structure locks, or atomics with `ConcurrentHashMap`, instead of one lock | **[Repo]** DESIGN §12, "Locking" row |
| D2 | Eagerly purging ineligible waiters when eligibility changes | **[Repo]** DESIGN §12, "Ineligible removal" row |
| D3 | A `Deque` plus a separate set instead of `LinkedHashSet` | **[Repo]** DESIGN §12, "Waitlist structure" row |
| D4 | `409 Conflict` for a duplicate request instead of `200` | **[Repo]** DESIGN §12, "Duplicate handling" row |
| D5 | Restoring a re-enrolling learner's old position | **[Repo]** DESIGN §12, "Re-enroll after drop" row |
| D6 | Invariants in the service instead of the aggregate | **[Repo]** DESIGN §12, "Where invariants live" row |
| D7 | Addressing the offering by id in the URL | **[Repo]** DESIGN §12, "Offering in the API" row |

#### Kind 3: Developer requests declined on the assistant's evidence (not AI suggestions)

| # | The request | What happened |
|---|---|---|
| X1 | **[Session]** The developer's T3 brief said an all-ineligible remaining waitlist could coexist with an empty seat "as described in the approved design". | The assistant showed that the approved DESIGN §4 #4, LLD §3.4 and LLD §12 said the opposite. **[Session]** The developer decided to keep the stronger invariant. **[Repo]** DESIGN §4 invariant 4 and `CourseOffering.assertInvariants` (check 2) enforce "a non-empty waitlist implies a full offering". |
| X2 | **[Session]** The developer's T8 brief described the task as encapsulation verification with a reflection test as the initial idea. | The assistant pointed out that the approved LLD defined T8 as the controllers and that the reflection test had already been rejected (R1), and asked for a decision. **[Session]** The developer confirmed T8 as the controllers and handler, and no reflection test. |

**What this section does not establish.** It does not prove that the AI "suggested" each item in the
form described, or that the developer decided at a particular moment. Those are **[Session]**
reconstructions. What the repository establishes is the outcome in each case: the code, the tests, the
commits and the documents named above.

## Representative prompts from the local Claude Code transcript

The task files in [`ai-log/`](ai-log/README.md) quote more prompts, and the assistant's replies as
well. The nine below were selected earlier and are kept here as a quick sample.

These are **[Local transcript]** excerpts of the developer's own prompts, in chronological order, with
the date and time (UTC, 2026-12-03). The wording is exact, and `[…]` marks text left out. They are
**representative, not a complete prompt history** (when they were extracted, the transcript held 41
user-role entries, several of them tool notifications, and it has grown since). They are prompts only. They are not Claude's responses, and they are not
proof that any check passed. Results are recorded in the sections above and under "Test results".

**1. Setup and ground rule (17:07).**
> Before modifying files, explain the proposed structure, dependencies and assumptions. Wait for
> approval. After approval, create the project, run Maven compilation and tests, and report actual
> output. Never claim tests passed unless executed.

**2. Design (17:08).**
> Act as a Business Analyst and Senior Solution Architect. Analyze the Course Enrollment and Waitlist
> assignment without writing implementation code. […] Include Mermaid state transitions. Avoid
> overengineering. Present design for approval before implementation.

**3. Low-level design (17:10).**
> Act as a Java Technical Lead. Review the approved docs/DESIGN.md and produce a low-level design and
> implementation plan. […] Do not generate code yet. Explain any design changes before applying them.

**4. Implementation, T1 (17:38).**
> You may now proceed with T1 only. […]
> 4. Do not silently trim or normalize IDs. […]
> - Run .\mvnw.cmd clean test using JDK 21.
> - Report actual test count and results. […]
> Stop before T2 and wait for my review.

**5. Validation decision after review, T1 (17:41).**
> For this bounded assignment, I prefer not to include the rejected ID in the exception message at
> all. […]
> Do not modify the existing validation pattern or weaken its rules.

**6. Waitlist design decision, T3 (18:02).**
> 1. **Idle-seat invariant:** Keep Revision 2. A non-empty waitlist requires `enrolled.size() ==
> capacity`. […]
> 2. **Promotion:** Implement Option B (scan then apply). […]
> 4. **Invariant test seam:** Do not introduce a reflection hook, package-private test method, or other
> test seam.

**7. Testing, T6 (19:24).**
> Do not compare a summary with registration results obtained in separate calls while writers are
> active, because those calls can observe different serialized states. […]
> Do not claim that a finite number of trials proves race freedom. […]
> Require five successful control runs with the exact expected test count.

**8. Review and rejection, T8 (20:16).**
> 3. Do not introduce a standalone reflection-based `EncapsulationTest`. […]
> - Do not add temporary or duplicate production configuration.

**9. Audit (21:47).**
> Do not mark a requirement PASS solely because a test name suggests it is covered. Inspect the
> implementation and test assertions.

## What the AI got wrong, and how it was caught

**[Session]** These are recorded because they show the review process working, and they are the
assistant's own errors:

- The first draft of the low-level design evaluated eligibility before validating the learner id, so a
  null id would have failed inside a `ConcurrentHashMap` and produced a 500 instead of a 400, and it
  described the invariant check as O(capacity) when it is O(min(enrolled, waitlisted)). The assistant
  found both while reconciling the documents, and they are recorded as LLD §12 findings 2 and 4.
- A mutation-testing script in T2 reported "killed" for every mutant because it parsed output that the
  quiet flag had suppressed. It was caught by comparing against a control run.
- A mutation script in T3 passed a quoted test pattern to Maven that matched nothing. It reported
  "no result" for all mutants, which is why none was counted.
- The T6 first "equivalent mutant" label was wrong: the mutant did not test what it claimed.
- The T7 proposal predicted ISO-8601 timestamps from an unconfigured mapper. The first test run
  disproved it.
- The T8 handler converted Spring's 405 and 415 into 500s. The tests caught it.
- In T10 the assistant overstated that a locally installed Maven had been verified, and wrote a
  README run section that omitted the need for JDK 21 on the `PATH`. Both were corrected before the
  commit.

## Limits of this log

- It is a summary written after the work, not a contemporaneous record.
- It cannot show who wrote any given line, or that a particular approval happened at a particular
  time. In the decision-traceability section, the attribution of a suggestion to the assistant or to
  the developer, and each decision, are **[Session]** summaries. [`ai-log/`](ai-log/README.md) quotes
  the transcript passages behind most of them, which can be checked by whoever holds the transcript.
  Only the outcomes are **[Repo]**.
- The original wording of the early design drafts is **[Not available]**: the first commit already
  contains the reviewed documents, so the entries describe what was proposed and do not quote it.
- The decision-traceability section is selective. It lists decisions that could be tied to the
  committed design records or to the code, and it omits suggestions that could not.
- It does not claim that the AI independently verified anything. The builds, test runs, mutation
  checks and `curl` runs recorded above were started by the assistant at the developer's request. The
  developer states that they also ran the Maven suite and started the JAR themselves, reviewed the
  code diffs, and used a second Claude session as an AI review.