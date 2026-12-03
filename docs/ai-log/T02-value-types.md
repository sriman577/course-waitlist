# T2: Immutable model value types

## Prompt 1: the T2 brief (17:44 UTC)

**Prompt [Local transcript]**

> 4. Use defensive copies for collection components. For `OfferingSummary`, ensure callers cannot mutate the internal list through either the constructor argument or accessor.

**Response excerpt [Local transcript]**, 17:44 UTC

> I've read the approved sections (LLD §3.2, §3.3, T2, and DESIGN §3 and §6). I haven't written any code. One point in your brief doesn't match the LLD, so please check my reading.
>
> Your requirement 4 says to stop callers mutating `OfferingSummary`'s internal list. The approved LLD gives it only scalar fields (`String id`, `int capacity`, `int enrolled`, `int waitlisted`, `String prerequisite`). The only list in T2 is `DropResult.removedIneligible`.

**Also in that proposal [Local transcript].** The assistant proposed extra relational rules for
`DropResult` ("If `dropped == WAITLISTED`, then `promotedLearnerId` must be null and `removedIneligible` must be empty") and
a reflection check that each type is a record ("I'd check this with reflection").

## Prompt 2: approval with edits (17:46 UTC)

**Prompt [Local transcript]**

> 1. `OfferingSummary` must retain exactly the five scalar fields in the approved LLD. Do not add a list.
> 2. Apply defensive copying to `DropResult.removedIneligible` using `List.copyOf`.
> […]
> 5. Do not add the proposed relational invariants to `DropResult`. The aggregate owns those business rules. Test the documented waitlisted-drop behaviour later in T3.
> 6. Do not add a reflection-based record-shape test. Focus on constructor behaviour, equality/hash code, and defensive copying.

**Response excerpt [Local transcript]**, 17:56 UTC

> T2 is committed as `5da87057dc782c1fe6cfefdbb1ec720d0b7ad2ed` (`feat: add immutable model value types`). The full suite on JDK 21 through the Maven Wrapper ran **151 tests: 0 failures, 0 errors, 0 skipped**, and the build succeeded. I haven't started T3.
>
> My first two harness runs were wrong, and I want that on record.
>
> I'd run Maven with `-q`, which suppresses the test-summary line I was parsing, and the script treated "no line found" as "tests failed". Those labels were not evidence.
>
> I classified from Maven's real totals line. All 14 mutants were killed, with 0 survivors, 0 compile errors and 0 not applied

## Decisions

| Item | Outcome |
|------|---------|
| List in `OfferingSummary` (the brief) versus the approved LLD | **The developer's instruction was edited** on the assistant's evidence. Decision E4. |
| Relational rules in `DropResult` (assistant's proposal) | **Rejected by the developer.** Decision E5. |
| Reflection check that the types are records (assistant's optional extra) | **Rejected by the developer.** Decision R6. |
| `List.copyOf` on `DropResult.removedIneligible` | **Developer's requirement, accepted.** |

## Files affected [Repo]

`RegistrationStatus`, `Registration`, `EnrollmentResult`, `DropResult`, `OfferingSummary`,
`ModelRecordsTest` (72 tests).

## Verification evidence

- **[Repo]** Commit `065d7e6`.
- **[Local transcript]** 151 tests as reported by the assistant. The first mutation run printed "killed"
  for every mutant because of a harness fault. The assistant said so, added a control run that had to
  pass 72 tests, and reported the corrected result: 14 of 14 killed.
