# T10: Documentation reconciliation

## Prompt 1: plan the reconciliation (21:09 UTC)

**Prompt [Local transcript]**

> Documentation must describe what actually exists in the repository, not what an earlier proposal intended to implement.

**Response excerpt [Local transcript]**, 21:10 UTC

> **README** is the most stale: it still says "project skeleton only (task T0). No business functionality is implemented yet."
>
> **DESIGN §8 says "No I/O or callbacks while holding the lock."** This is not just awkward wording.

**Summary.** The assistant read every document against the committed code and reported the stale
statements. It also found that the design's concurrency sentence was untrue: the eligibility predicate
is called while the lock is held.

## Prompt 2: approval with decisions (21:12 UTC)

**Prompt [Local transcript]**

> Do not mention the capacity-31 mutation survivor in the README.
>
> Label the 491-test count as the verified T9 baseline, not as a permanent guarantee.
>
> "No I/O or additional application lock is acquired while holding the service lock. The eligibility predicate is invoked under that lock and performs an in-memory lookup in InMemoryLearnerEligibilityRepository, backed by ConcurrentHashMap. Promotion uses a scan-then-apply approach: all eligibility checks complete before aggregate state is mutated."

**Response excerpt [Local transcript]**, 21:41 UTC

> T10 is committed as `d576d914799446ab476df0e08b653051ff3c6f87` (`docs: reconcile README, DESIGN and LLD with the implementation`). `.\mvnw.cmd clean test` ran **491 tests: 0 failures, 0 errors, 0 skipped**, the same as the T9 baseline, and the working tree is clean.

## Prompt 3: mark T10 complete (21:44 UTC)

**Prompt [Local transcript]**

> T10 has now been committed as `d576d914799446ab476df0e08b653051ff3c6f87` and its verification is complete. Update its status from "in progress" to "complete"

**Response excerpt [Local transcript]**, 21:44 UTC

> Committed as `1c2aa4005a209ecd910e0822dfdd059e3a654ff3` (`docs: mark T10 documentation reconciliation complete`). The working tree is clean.

## Decisions

| Item | Outcome |
|------|---------|
| Rewrite the README, with verified PowerShell examples only | **Developer approved.** |
| Mention that the shipped capacity is not pinned by any test | **Assistant's suggestion, rejected by the developer.** Decision R4. |
| Replace "No I/O or callbacks while holding the lock" in DESIGN §8 | **The developer supplied the replacement wording**, which states the real behaviour. |
| Label 491 as a baseline, not a guarantee | **Developer's requirement.** |

## Files affected [Repo]

`README.md`, `docs/DESIGN.md`, `docs/LLD.md`. Commit `f26a35e` changed nothing else, and `c04127e`
changed two lines of `docs/LLD.md`.

## Verification evidence

- **[Repo]** Commits `f26a35e` and `c04127e`.
- **[Local transcript]** 491 tests as reported, from `.\mvnw.cmd clean test`. The assistant ran the
  README's `curl` sequences against the packaged jar, found that the `java` on `PATH` must be JDK 21,
  and wrote that into the README.

## After T10

The final assignment audit, the AI usage log, the requirements-traceability audit and the readiness work
that produced this folder are not part of T0 to T10. They are summarised in
[`../AI_USAGE_LOG.md`](../AI_USAGE_LOG.md).
