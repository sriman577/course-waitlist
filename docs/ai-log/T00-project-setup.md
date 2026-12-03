# T0: Project setup, JDK 21 and git initialization

## Prompt 1: the opening request (17:07 UTC)

**Prompt [Local transcript]**

> Before modifying files, explain the proposed structure, dependencies and assumptions. Wait for
> approval. After approval, create the project, run Maven compilation and tests, and report actual
> output. Never claim tests passed unless executed.

**Response excerpt [Local transcript]**, 17:08 UTC

> **JDK on this machine is 18** (Corretto 18.0.2). Your spec says Java 21. A Java 21 build will **fail to compile** until a JDK 21 is installed or selected.
>
> Parent is Spring Boot **4.2.0**, not 3.x.

**Summary.** The assistant inspected the working folder before proposing anything. It found a generated
Spring Initializr skeleton on Boot 4.2.0 and Java 17, and a machine with only JDK 18.

## Prompt 2: JDK 21 and the scaffold removals (17:23 UTC)

**Prompt [Local transcript]**

> You may download and configure Amazon Corretto JDK 21.
>
> Requirements:
> - Use the official Amazon Corretto distribution.
> - Verify the downloaded distribution before using it.
> - Install it locally without uninstalling or overwriting JDK 18.
> - Do not change the machine-wide JAVA_HOME.
>
> I approve deleting:
> - src/main/java/com/example/demo/DemoApplication.java
> - src/test/java/com/example/demo/DemoApplicationTests.java
> - HELP.md

**Response excerpt [Local transcript]**, 17:32 UTC

> T0 is complete. Both builds pass on Java 21. I did not start T1.
>
> The download from `corretto.aws` matched Amazon's published MD5 (`346402f739b8ab2e9346f3e179abb873`).

## Prompt 3: git initialization (17:34 UTC)

**Prompt [Local transcript]**

> Before starting T1, please complete two housekeeping tasks.
>
> **Task A: Git initialization**
>
> 1. Initialize Git in the project root.

**Response excerpt [Local transcript]**, 17:37 UTC

> Both housekeeping tasks are done, and I'm not starting T1.
>
> **Baseline commit:** `e4a9b38ced9e3b822dd72a77764d86594c59a544`, titled `chore: initialize course waitlist project`. It holds 19 files.

## Decisions

| Item | Outcome |
|------|---------|
| Spring Boot 3.5.x and Java 21 instead of the scaffold's Boot 4.2.0 and Java 17 | **Developer's requirement.** The assistant raised the mismatch. |
| Download Corretto 21 without touching JDK 18 or the machine-wide `JAVA_HOME` | **Developer approved, with conditions.** |
| Delete the three scaffold files | **Developer approved**, after the assistant listed them. |

## Files affected [Repo]

`pom.xml`, `CourseWaitlistApplication.java`, `application.properties`, the package-info files, `README.md`
and `.gitignore` (appended). The scaffold's `HELP.md`, `DemoApplication.java` and
`DemoApplicationTests.java` were removed. The Maven Wrapper, `.gitattributes` and `.gitignore` were kept.
See "Starter project" in [`../AI_USAGE_LOG.md`](../AI_USAGE_LOG.md).

## Verification evidence

- **[Local transcript]** The JDK download's MD5 matched Amazon's published checksum. `mvn -v` reported
  Java 21.0.13.1. `clean test` and `clean package` both passed. The assistant ran them. The developer
  states that they also ran the Maven suite themselves ([Developer statement]).
- **[Repo]** Commits `fd6cda1` (initialize) and `360a09b` (wrapper commands).
