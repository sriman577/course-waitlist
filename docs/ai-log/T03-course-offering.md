# T3: The `CourseOffering` aggregate

## Prompt 1: plan the aggregate (17:57 UTC)

**Prompt [Local transcript]**

> Implement the framework-independent `CourseOffering` aggregate that owns the enrollment and FIFO waitlist business rules.
>
> 10. Any ambiguity or inconsistency you find between the current DESIGN.md and LLD.md. Do not silently resolve it.

**Response excerpt [Local transcript]**, 18:00 UTC

> I re-read DESIGN.md and LLD.md in full and haven't written any code. One of your requirements contradicts the approved design, so that is the first item below.
>
> Your brief says an all-ineligible remaining waitlist can coexist with an empty seat, "as described in the approved design". The approved design says the opposite:

**Also in that proposal [Local transcript].** The assistant compared two promotion algorithms and
recommended one: "**Option B, scan then apply (my recommendation).**"

## Prompt 2: approval with decisions (18:02 UTC)

**Prompt [Local transcript]**

> 1. **Idle-seat invariant:** Keep Revision 2. A non-empty waitlist requires `enrolled.size() == capacity`. Follow DESIGN §4 #4, LLD §3.4 and LLD §12. Do not implement the weaker invariant.
>
> 2. **Promotion:** Implement Option B (scan then apply). Evaluate the eligibility predicate and prepare the promotion plan before mutating the aggregate. If the predicate throws, the aggregate must remain unchanged.
>
> 4. **Invariant test seam:** Do not introduce a reflection hook, package-private test method, or other test seam. Keep `assertInvariants()` private and verify it through mutation testing.

**Response excerpt [Local transcript]**, 18:21 UTC

> T3 is committed as `5c9d2b67906907d720e7f014ab533fc73ea1c53d` (`feat: add CourseOffering aggregate`). The full suite on JDK 21 through the Maven Wrapper ran **221 tests, 0 failures, 0 errors, 0 skipped**, and the build succeeded. I haven't started T4.
>
> **Main run:** 21 mutants, of which 19 were killed and 2 survived. The harness was correct only on the second attempt.
>
> I had put single quotes in the `-Dtest` pattern, which reached Maven as literal characters. The harness reported `NO-RESULT` rather than claiming kills, so no false result entered this report.

## Prompt 3: a comment correction (18:28 UTC)

**Prompt [Local transcript]**

> In `CourseOffering.java`, locate the comment immediately after:
>
> `enrolled.remove(learnerId);`
>
> It currently says:
>
> `// from here on nothing can throw`
>
> Replace it with:
>
> `// No user-supplied code or expected validation runs after this point.`

**Response excerpt [Local transcript]**, 18:30 UTC

> Part 1 is done. The comment correction is committed as `8567453d76b366305c8ca39774a310642736edeb`. It changes one line in `CourseOffering.java`, no logic or tests. All 221 tests passed on JDK 21 before the commit, and the working tree is clean.

## Decisions

| Item | Outcome |
|------|---------|
| Developer's brief (a free seat can coexist with an ineligible queue) versus the approved design | **The developer's instruction was declined on the assistant's evidence**, and the developer kept the stronger invariant. Decision X1. |
| Scan-then-apply promotion | **Assistant's recommendation, accepted.** Decision A2. |
| No test seam for `assertInvariants()` | **Developer's requirement.** |
| An over-broad comment ("nothing can throw") | **Edited at the developer's request.** Decision E2. |

## Files affected [Repo]

`CourseOffering.java`, `CourseOfferingTest.java` (70 tests).

## Verification evidence

- **[Repo]** Commits `9552da8` and `c5ff5ce`.
- **[Local transcript]** 221 tests as reported. The assistant reported 21 mutants, 19 killed and 2
  survived, and argued that both survivors were equivalent.
- **[Local transcript]** The first mutation run produced no result at all because of a quoting fault in
  the script. The assistant reported that, and fixed the script so a control run must show exactly 70
  passing tests.
