# T8: Controllers, exception handler and the encapsulation question

## Prompt 1: a proposal framed as "encapsulation verification" (20:14 UTC)

**Prompt [Local transcript]**

> Prepare a proposal for T8, focused on verifying architectural encapsulation.

**Response excerpt [Local transcript]**, 20:15 UTC

> I need to flag a conflict before presenting the proposal: **your brief doesn't match the approved documents**, so I won't present it as an uncontroversial T8.

**Summary.** The assistant pointed out that the approved LLD defined T8 as the controllers and the handler,
that §6.4 had already dropped the reflection test, and that the developer had rejected that test earlier
(see `00-design-and-planning.md`). It asked for a decision rather than choosing.

## Prompt 2: the developer's decisions (20:16 UTC)

**Prompt [Local transcript]**

> 3. Do not introduce a standalone reflection-based `EncapsulationTest`.
> 4. Use web-slice tests with mocked `EnrollmentService` as the practical check against controllers declaring direct dependencies on repositories or the aggregate.
>
> - Do not add temporary or duplicate production configuration.

**Response excerpt [Local transcript]**, 20:19 UTC

> **What happens, measured on a scratch copy.** As soon as a controller with an `EnrollmentService` constructor parameter exists, `CourseWaitlistApplicationTests.contextLoads()` fails with `UnsatisfiedDependencyException … No qualifying bean of type 'EnrollmentService'`.

## Prompt 3: implement (20:20 UTC)

**Prompt [Local transcript]**

> A temporary test-only configuration in `CourseWaitlistApplicationTests` to keep the full application context test passing before T9 production wiring exists.

**Response excerpt [Local transcript]**, 20:36 UTC

> T8 is committed as `fa77524d386ad13d5a2278d8856c4f3eecf7ce68` (`feat: add REST controllers and exception handler`). The full suite on JDK 21 through the Maven Wrapper ran **460 tests: 0 failures, 0 errors, 0 skipped**, and the working tree is clean. I haven't started T9.
>
> **Real defect, now fixed.** My catch-all `@ExceptionHandler(Exception.class)` was intercepting Spring's own 405 and 415 and turning them into **500**s, which broke your decision to preserve Spring's defaults.
>
> **What this does not prove**, as agreed: it catches a *declared* Spring dependency only. It does not catch a bypass inside a method body, such as `new CourseOffering(...)`, and it does not stop a future class outside the controllers from using the repositories.

## Decisions

| Item | Outcome |
|------|---------|
| Reflection-based `EncapsulationTest` | **Rejected** (again) by the developer. Decisions R1 and X2. |
| `@WebMvcTest` slices with a mocked service as the practical check | **Assistant's recommendation, accepted.** Decision A4. |
| Temporary test-only wiring until T9 | **Developer approved** after the assistant measured the smoke-test failure. |
| A catch-all handler that turned Spring's 405 and 415 into 500s | **The assistant's defect, caught by the tests and fixed**: Spring's `ErrorResponse` exceptions are rethrown. |

## Files affected [Repo]

`EnrollmentController`, `OfferingController`, `LearnerController`, `GlobalExceptionHandler`,
`MalformedRequestException`, four `@WebMvcTest` classes, `ErrorCode` (one constant added),
`CourseWaitlistApplicationTests` (temporary wiring, removed in T9).

## Verification evidence

- **[Repo]** Commit `533ceab`. The commit message records the 405 and 415 fix.
- **[Local transcript]** 460 tests as reported. The control run showed exactly 46 tests and all 21
  mutants were killed. The assistant gave one controller each of three forbidden constructor
  dependencies, and the slice failed to start every time. It reported the limits quoted above.
