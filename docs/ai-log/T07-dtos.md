# T7: The seven DTO records

## Prompt 1: plan the DTOs (19:56 UTC)

**Prompt [Local transcript]**

> Your task is to prepare a detailed T7 implementation proposal.
>
> **Do not write or modify any code. Do not create a commit.**

**Response excerpt [Local transcript]**, 19:58 UTC

> **Bean Validation:** **absent.** No `jakarta.validation` and no Hibernate Validator on the classpath.

## Prompt 2: approval with the exact records (20:00 UTC)

**Prompt [Local transcript]**

> Create exactly seven Java records in:
>
> `com.example.coursewaitlist.dto`
>
> 3. `RegistrationResponse(String learnerId, RegistrationStatus status, Integer position)`

**Response excerpt [Local transcript]**, 20:11 UTC

> T7 is committed as `e4c2a69d0fbca47d5ca5892470e4c072e512092a` (`feat: add API DTOs`). The full suite on JDK 21 through the Maven Wrapper ran **414 tests: 0 failures, 0 errors, 0 skipped**, and the working tree is clean. I haven't started T8.
>
> My proposal said the Spring builder-based mapper would write an `Instant` as ISO-8601 text. **That was wrong.**
>
> **Three missing-null-check mutants (Registration, Drop, Offering) were a weak assertion of mine.**

## Decisions

| Item | Outcome |
|------|---------|
| No validation annotations on DTOs (one validator for ids) | **Developer's design decision**, applied. |
| A test-side mapper that writes timestamps as numbers | **The assistant's error**, found by the first test run, checked against the real application context, and corrected in the test setup. |
| Three null-check mutants that survived | **The assistant's weak assertions**, strengthened, and all three then killed. |

## Files affected [Repo]

The seven records in `dto`, `DtoMappingTest` (29 tests), `DtoSerializationTest` (21 tests).

## Verification evidence

- **[Repo]** Commit `fe9df30`.
- **[Local transcript]** 414 tests as reported. The control run showed exactly 50 tests. Of 20 mutants,
  13 were killed on the first run and 4 survived. Three of the survivors were fixed as above, and the
  assistant measured the fourth (`NON_EMPTY` instead of `NON_NULL`) as genuinely equivalent.
- **[Local transcript]** To check the timestamp claim, the assistant started the real Spring Boot context
  and read its auto-configured mapper.
