# T6: Concurrency tests

## Prompt 1: plan the concurrency tests (19:14 UTC)

**Prompt [Local transcript]**

> Your task is to prepare a detailed T6 concurrency-testing proposal only.
>
> **Do not write or modify any code yet. Do not create a commit.**

**Response excerpt [Local transcript]**, 19:21 UTC

> **Production defect check: none found.**
>
> With a lock it only slows things down. Without one it widens the race window. No assertion depends on it.

## Prompt 2: approval with refinements (19:24 UTC)

**Prompt [Local transcript]**

> Do not compare a summary with registration results obtained in separate calls while writers are active, because those calls can observe different serialized states. […]
>
> Do not claim that a finite number of trials proves race freedom. […]
>
> Require five successful control runs with the exact expected test count.

**Response excerpt [Local transcript]**, 19:54 UTC

> T6 is committed as `94df5b8fd86e5531cc6d2f11acf6d0ed5cf8982c` (`test: add enrollment service concurrency tests`). The full suite on JDK 21 through the Maven Wrapper ran **364 tests: 0 failures, 0 errors, 0 skipped**, and the working tree is clean. I haven't started T7.
>
> **The M11 survivor.** I labelled it equivalent too quickly, and it turned out to be mislabeled: it added a delay *inside* the service lock, so it never tested promotion atomicity.
>
> **Finite trials:** these tests don't prove race freedom.

## Decisions

| Item | Outcome |
|------|---------|
| One dedicated test class, a serial-outcome checker, a test-side probing decorator | **Assistant's proposal, approved** with refinements. |
| Do not compare a summary with separate registration reads while writers are active | **Developer's refinement**, applied in scenario G1. |
| Do not claim that a finite number of trials proves race freedom | **Developer's requirement.** The tests and the log say so. |
| A mutant first labelled "equivalent" | **The assistant's own correction.** It replaced the mutant with two, one killed 5 of 5 and one argued equivalent. |

## Files affected [Repo]

`EnrollmentServiceConcurrencyTest.java` (24 tests). No production file changed.

## Verification evidence

- **[Repo]** Commit `fd01b15`.
- **[Local transcript]** 364 tests as reported. The class passed 8 of 8 repeated runs. Five control runs
  each showed exactly 24 tests. Of the first 12 mutants, 10 were killed, one (a lock that never unlocks)
  was killed by timeout, and one survived and was re-examined as above. The assistant measured the
  detection rate of three lock mutants over repeated runs, and said it measured nothing beyond that.
- **Limit [Local transcript].** The assistant reported that two scenarios (D2 and E2) observed only a few of
  their possible serial outcomes per run, and left them as they were.
