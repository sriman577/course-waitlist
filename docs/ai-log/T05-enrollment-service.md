# T5: `EnrollmentService` and its lock

## Prompt 1: plan the service (18:48 UTC)

**Prompt [Local transcript]**

> Your task is to prepare a detailed implementation proposal for T5. **Do not write or modify any code yet.**

**Response excerpt [Local transcript]**, 18:51 UTC

> A search of `src` finds no `ReentrantLock`, `synchronized` or `.lock()` anywhere, so the service will be the first and only class to take a lock.

**Also in that proposal [Local transcript].** The proposal's lock-held test would have the probe thread
"still be blocked after about 300 ms".

## Prompt 2: approval with refinements (18:54 UTC)

**Prompt [Local transcript]**

> Accept D1–D8 as proposed:
>
> - D1: Use the single private `locked(Supplier<T>)` helper. For `setPrerequisiteCompleted`, return null from the supplier after the repository operation.
> - D2: Perform validation inside the lock.
>
> 1. Avoid relying only on arbitrary sleeps or a 300 ms timing assertion for lock-held tests.
>
>    Use `CountDownLatch` coordination:

**Response excerpt [Local transcript]**, 19:12 UTC

> T5 is committed as `b11c63e4541eaf15894fb3407506ff47f79d06e8` (`feat: add enrollment service`). The full suite on JDK 21 through the Maven Wrapper ran **340 tests: 0 failures, 0 errors, 0 skipped**, and the working tree is clean. I haven't started T6.
>
> The control run showed exactly `Tests run: 64, Failures: 0, Errors: 0, Skipped: 0`, and the harness would have aborted otherwise.
>
> **The survivor:** moving `lock.lock()` inside the `try` is an equivalent mutant. It only differs if `lock()` itself throws, which it can't in practice.

## Decisions

| Item | Outcome |
|------|---------|
| One private `ReentrantLock` and one `locked(Supplier)` helper through which every public method runs | **Assistant's proposal, accepted** (D1). Decision A3. |
| Lock-held test relying on a 300 ms wait | **Edited.** The developer required latch coordination and a bounded timeout. Decision E3. |
| Validation inside the lock | **Accepted** (D2). |

## Files affected [Repo]

`EnrollmentService.java`, `EnrollmentServiceTest.java` (64 tests).

## Verification evidence

- **[Repo]** Commit `2796b24`.
- **[Local transcript]** 340 tests as reported. The mutation run, after a control run that had to show
  exactly 64 passing tests, killed 24 of 25 mutants. The assistant replaced one invalid mutant (a compile
  error) with two valid ones, and argued that the one survivor was equivalent.
- **[Repo]** The `Gate` class in `EnrollmentServiceTest` implements the latch coordination.
