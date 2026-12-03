# AI log: prompts, responses, decisions and evidence

This folder is the detailed record of how Claude (Claude Sonnet 5.5, used through Claude Code) was used
to build this project. [`../AI_USAGE_LOG.md`](../AI_USAGE_LOG.md) is the summary and entry point. This
folder holds the detail behind it.

## Contents

| File | Covers |
|------|--------|
| [`00-design-and-planning.md`](00-design-and-planning.md) | `docs/DESIGN.md` and `docs/LLD.md`: the design, the plan, and the review that revised them |
| [`T00-project-setup.md`](T00-project-setup.md) | Project setup, JDK 21, git initialization |
| [`T01-exceptions-and-learner-ids.md`](T01-exceptions-and-learner-ids.md) | Domain exceptions, `LearnerIds`, and the no-echo hardening |
| [`T02-value-types.md`](T02-value-types.md) | Immutable model records |
| [`T03-course-offering.md`](T03-course-offering.md) | The `CourseOffering` aggregate and a comment correction |
| [`T04-repositories.md`](T04-repositories.md) | The two repositories (T4a, T4b) |
| [`T05-enrollment-service.md`](T05-enrollment-service.md) | `EnrollmentService` and its lock |
| [`T06-concurrency-tests.md`](T06-concurrency-tests.md) | Concurrency tests and their mutation checks |
| [`T07-dtos.md`](T07-dtos.md) | The seven DTO records |
| [`T08-controllers.md`](T08-controllers.md) | Controllers, exception handler, encapsulation question |
| [`T09-production-wiring.md`](T09-production-wiring.md) | Production configuration and startup failure report |
| [`T10-documentation.md`](T10-documentation.md) | README, DESIGN and LLD reconciliation |
| [`DECISIONS.md`](DECISIONS.md) | Every decision proposed, accepted, edited or rejected, with evidence |

## What each task file contains

1. **Prompts.** Exact excerpts of the developer's prompts, with `[…]` where text is left out.
2. **Responses.** Exact excerpts of the assistant's replies, with `[…]` where text is left out.
3. **Summary.** What happened, in the author's words. It is not a quotation.
4. **Decision.** What was accepted, edited or rejected, and by whom.
5. **Files affected.**
6. **Verification evidence.** The commit, the test result, and who ran the check.

## Evidence labels

| Label | Meaning |
|-------|---------|
| **[Local transcript]** | Exact text from the Claude Code session transcript for this project. The transcript is a file on the developer's machine, **outside this repository**, so a reader of the repository cannot open it. |
| **[Repo]** | Verifiable from this repository: a commit, a committed file, or a build anyone can rerun. |
| **[Developer statement]** | Stated by the developer. The repository and the transcript cannot confirm it. |

## Limits

- **Excerpts, not a full transcript.** The session held more than 35 prompts and many long replies.
  Each file quotes only the passages that carry the decision. The full transcript is not published.
- **Prompt timestamps are UTC.** The dates are all 2026-12-03. Times label each excerpt so it can be
  found in the transcript.
- **The test counts are the assistant's reports at the time.** The commit hashes are checkable with
  `git log`. The only counts re-verified here are the final ones in `../AI_USAGE_LOG.md`.
- **Authorship of ideas.** The transcript shows what was asked and what was answered. It does not show
  who first thought of an idea. Where "proposed by" is filled in, the transcript supports it.
- **Not reproduced:** the pasted brief's local file paths, the developer's e-mail address (it appears
  once in a reply about git configuration), and tool output.

## Commit hashes

The repository history was rewritten after this log was first written: three consecutive documentation
commits were squashed into one, and the author email was removed from every commit. That changed every
commit hash. Hashes in prose and tables in this folder use the current hashes. The **quoted
excerpts keep the hashes the assistant reported at the time**, because they are verbatim. Use this table to
match an old hash in a quotation to the current one.

| Hash in a quotation | Current hash |
|---|---|
| `1c2aa40` | `c04127e` |
| `d576d91` | `f26a35e` |
| `556cd8f` | `6f867b1` |
| `fa77524` | `533ceab` |
| `e4c2a69` | `fe9df30` |
| `94df5b8` | `fd01b15` |
| `b11c63e` | `2796b24` |
| `38feecf` | `f5f2d4a` |
| `f2ddc47` | `53db790` |
| `8567453` | `c5ff5ce` |
| `5c9d2b6` | `9552da8` |
| `5da8705` | `065d7e6` |
| `c21772d` | `e50ae1e` |
| `54bfcad` | `6ebf56f` |
| `7aa5d6e` | `360a09b` |
| `e4a9b38` | `fd6cda1` |
| `1240d28`, `c5d5373`, `5abd2e1` | squashed into the final commit (see `git log`) |
