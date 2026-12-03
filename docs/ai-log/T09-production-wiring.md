# T9: Production configuration and startup failure report

## Prompt 1: plan the wiring (20:39 UTC)

**Prompt [Local transcript]**

> T8 introduced a temporary test-only configuration in `CourseWaitlistApplicationTests`. T9 must replace that temporary wiring with the actual production configuration.

**Response excerpt [Local transcript]**, 20:43 UTC

> This is a proposal only. I changed no repository file. Everything I measured ran on a scratch copy outside the repository, which I deleted.
>
> One thing to note: the aggregate is a **bean in its own right**

**Summary.** The assistant proposed to keep `CourseOffering` as a bean of its own. It measured on a
scratch copy what an operator sees for each kind of bad configuration, and proposed a failure analyzer
for the cases that would otherwise print a raw stack trace.

## Prompt 2: approval (20:46 UTC)

**Prompt [Local transcript]**

> - Do not add validation annotations.
> - Do not introduce Bean Validation dependencies.
> - Do not invent defaults.
> - Keep `CourseOffering` as the single source of domain validation.
>
> **Do not expose `CourseOffering` as a separate Spring bean.**
> Construct it inside the `OfferingRepository` bean method:

**Response excerpt [Local transcript]**, 21:04 UTC

> T9 is committed as `556cd8f5d4c413018572bf5213ea976660b2c9cf` (`feat: add production configuration and wiring`). The full suite on JDK 21 through the Maven Wrapper ran **491 tests: 0 failures, 0 errors, 0 skipped**, and the working tree is clean. I haven't started T10.
>
> The control was exactly 32 tests. Of 19 mutants, **17 were killed, 1 survived and 1 was invalid.** I then replaced the invalid one with a valid mutant, which was killed.
>
> **Survived, 1:** changing `capacity=30` to `31` in `application.properties`.

## Decisions

| Item | Outcome |
|------|---------|
| A separate `CourseOffering` bean for easier identity tests | **Assistant's recommendation, rejected by the developer.** Decision R5. |
| A wrapper exception and a `FailureAnalyzer` for readable startup reports | **Assistant's proposal, accepted.** The analyzer is kept as optional infrastructure. Decision A5. |
| No Bean Validation annotations, no defaults | **Developer's requirement.** |
| Property values `CS-101`, `30`, `JAVA-101` | **Developer's choice.** |

## Files affected [Repo]

`OfferingProperties`, `AppConfig`, `OfferingConfigurationFailureAnalyzer`, `META-INF/spring.factories`,
`application.properties`, `AppConfigTest` (26 tests), `ProductionWiringEndToEndTest` (5 tests),
`CourseWaitlistApplicationTests` (temporary wiring removed).

## Verification evidence

- **[Repo]** Commit `6f867b1`.
- **[Local transcript]** 491 tests as reported. 17 of 19 mutants killed, one invalid (a compile error,
  replaced), and the survivor was the shipped capacity value, which no test pins.
- **[Local transcript]** The assistant also started the packaged jar and drove it with `curl`. Its first
  attempt was invalid because Windows PowerShell strips quotes from inline JSON, and the assistant
  redid it with file-based bodies. The developer states that they also started the JAR themselves
  ([Developer statement]).
