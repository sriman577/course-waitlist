# Design and planning (`docs/DESIGN.md`, `docs/LLD.md`)

Four rounds before any code existed: the design, the low-level plan, a review that approved the plan with
changes, and a second review that settled two points.

## Prompt 1: the design (17:08 UTC)

**Prompt [Local transcript]**

> Act as a Business Analyst and Senior Solution Architect. Analyze the Course Enrollment and Waitlist
> assignment without writing implementation code. […] Include Mermaid state transitions. Avoid
> overengineering. Present design for approval before implementation.

**Response excerpt [Local transcript]**, 17:09 UTC

> I wrote the design to `docs/DESIGN.md`. It is analysis only, with no code and no changes to the project scaffold. It includes the Mermaid state diagram.
>
> - **Layers:** controller and service only. I skipped a repository layer because splitting the state would only add ways to break atomicity.

**Summary.** The assistant produced `docs/DESIGN.md` and asked questions, including when ineligible
learners enter the queue.

## Prompt 2: the low-level plan (17:10 UTC)

**Prompt [Local transcript]**

> Act as a Java Technical Lead. Review the approved docs/DESIGN.md and produce a low-level design and
> implementation plan. […] Do not generate code yet. Explain any design changes before applying them.

**Response excerpt [Local transcript]**, 17:11 UTC

> The brief asks for a repository layer, which DESIGN.md §9 deliberately left out. That's a design change, so I've listed the changes in section 1 of the new document and haven't touched DESIGN.md. I'll write the plan to `docs/LLD.md`.

**Summary.** The developer's brief asked for a repository interface and an in-memory implementation. The
assistant's own first design had no repository layer. The assistant listed the difference as design
changes C1 to C5 and held DESIGN.md until they were approved.

## Prompt 3: approval with decisions (17:16 UTC)

**Prompt [Local transcript]**

> I approve the overall architecture and want to proceed with the following decisions.
>
> **Approved design changes:**
>
> 1. C1 – Introduce the repository layer.
> 2. C2 – CourseOffering owns domain invariants; EnrollmentService owns the single ReentrantLock.
> […]
> **Answers to the open questions:**
>
> 1. Prerequisite policy: Reject ineligible learners at enrollment request time. If a learner subsequently loses eligibility while waitlisted, retain them until promotion reaches them, then remove them and continue to the next eligible learner.
> 2. Approve PUT /learners/{learnerId}/prerequisite as a setup/simulation API. This simulates prerequisite completion for the assignment; it is not intended to be a production learner management feature.
> 3. Approve HTTP 404 for dropping a learner who is not currently registered.

**Response excerpt [Local transcript]**, 17:20 UTC

> Both documents are revised. I changed only `docs/DESIGN.md` and `docs/LLD.md`. There is no code, and the scaffold is untouched.
>
> - **One id validator (refinement 4):** `LearnerIds` is the only code that knows the id rule. DTOs, controllers and properties carry no validation annotations, and path and body ids both return 400. I dropped the validation starter from the pom.

**Also in that reply [Local transcript].** The revised LLD still contained a reflection-based
`EncapsulationTest`: "An `EncapsulationTest` in T8 checks by reflection that controllers can't see the aggregate or the repositories."

## Prompt 4: two clarifications and a rejection (17:21 UTC)

**Prompt [Local transcript]**

> 1. Invariant failure and rollback:
> Document that assertInvariants() is an internal correctness check, not a transaction rollback mechanism. Expected validation and business-rule failures must happen before mutation and must leave state unchanged. An unexpected invariant failure is an internal programming error. Do not introduce unnecessary rollback infrastructure for this prototype.
>
> 2. EncapsulationTest:
> I don't think a reflection-based test is necessary. It cannot prove that public repository interfaces are inaccessible to every other component. Instead, document EnrollmentService as the sole intended repository consumer, keep aggregate mutation methods encapsulated, and verify business behavior through service-level tests.

**Response excerpt [Local transcript]**, 17:22 UTC

> I've made the two documentation changes. LLD.md is now Revision 3: it has the failure-model note, and the reflection test is removed.

## Decisions in this phase

| Item | Outcome | Who |
|------|---------|-----|
| Repository layer (C1) | The assistant's first design had none. The developer's brief asked for one. **Developer's requirement, accepted.** | See `DECISIONS.md` R2 |
| Reflection-based `EncapsulationTest` | The assistant's LLD draft included it. **Rejected by the developer.** | See `DECISIONS.md` R1 |
| `assertInvariants()` as a correctness check, not a rollback | **Developer's requirement.** | |
| Bean Validation annotations in the first LLD | **Superseded** by the one-validator decision. | See `DECISIONS.md` R3 |

## Files affected [Repo]

`docs/DESIGN.md`, `docs/LLD.md`. Both are already in their reviewed form in the first commit, `fd6cda1`,
so git does not hold the earlier drafts. The excerpts above are the only record of what the drafts said.

## Verification evidence

None is applicable: no code existed. The review is the evidence. The developer read both documents and
answered with the decisions above ([Local transcript]).
