# T1: Domain exceptions and learner-id validation

## Prompt 1: implement T1 (17:38 UTC)

**Prompt [Local transcript]**

> You may now proceed with T1 only. […]
> 4. Do not silently trim or normalize IDs. […]
> Stop before T2 and wait for my review.

**Response excerpt [Local transcript]**, 17:40 UTC

> T1 is committed as `54bfcad` (`feat: add domain exceptions and learner ID validation`). `.\mvnw.cmd clean test` on JDK 21.0.13.1 ran **74 tests, 0 failures, 0 errors, 0 skipped**, and the build succeeded. Nothing for T2 has been started.
>
> **`InvalidLearnerIdException(rejectedId, ruleDescription)`:** the message quotes the rejected id and states the rule. The echoed id is truncated at 32 characters and has control characters replaced with `?`.

## Prompt 2: the developer's review changes the design (17:41 UTC)

**Prompt [Local transcript]**

> Its sanitization handles ISO control characters but not all invisible Unicode formatting characters, such as zero-width spaces and bidirectional formatting characters.
>
> For this bounded assignment, I prefer not to include the rejected ID in the exception message at all.
>
> Do not modify the existing validation pattern or weaken its rules.

**Response excerpt [Local transcript]**, 17:43 UTC

> The hardening change is committed as `c21772d` (`fix: avoid echoing invalid learner identifiers`). The full suite on JDK 21.0.13.1 through the Maven Wrapper ran **79 tests with 0 failures, 0 errors and 0 skipped**, and the build succeeded. I haven't started T2.
>
> **Mutation check:** I temporarily made `LearnerIds` append `" got=" + id` to the rule description, and 8 of 73 `LearnerIdsTest` tests failed. I restored it and confirmed no mutant text remains in `src/main`.

## Decisions

| Item | Outcome |
|------|---------|
| The assistant's first `InvalidLearnerIdException` echoed a sanitized copy of the rejected id | **Edited.** The developer asked for the echo to be removed, not patched. Decision E1 in `DECISIONS.md`. |
| A focused test that the message never contains the input | **Developer's requirement.** Decision E6. |
| The id pattern `[A-Za-z0-9_-]{1,64}`, never trimmed | **Developer's requirement**, unchanged. |

## Files affected [Repo]

`ErrorCode`, `CourseWaitlistException`, `InvalidLearnerIdException`, `PrerequisiteNotMetException`,
`NotRegisteredException`, `LearnerIds`, `LearnerIdsTest`, `DomainExceptionsTest`.

## Verification evidence

- **[Repo]** Commits `6ebf56f` (T1) and `e50ae1e` (hardening).
- **[Local transcript]** Test totals as reported: 74 tests after T1, 79 after the hardening commit. The
  assistant ran them.
- **[Local transcript]** One mutation check on the exception message, as quoted above.
- **[Repo]** `LearnerIdsTest` has 73 tests and includes the no-echo checks for zero-width and
  bidirectional characters.
