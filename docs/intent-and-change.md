# C08 / CR-08 — Controlled change card

## Frozen baseline

- **Repository state:** `main`, commit `895acdbe05da74aa58f6f811d53433a1c004dfd5` (2026-11-16); clean before this exercise branch.
- **Specification:** [C02 baseline v0.2](02_requirements_and_spec/baseline_v0.2/c02_baseline_v0.2.md), especially BR-06, BR-08, BR-09 and OP-05; [domain rules](01_domain_and_frame/DOMAIN_RULES.md).
- **Runtime:** project targets Java 21; baseline check ran on Temurin Java 25.0.2 with Maven Wrapper 3.9.16. The project README requires JDK 21+.
- **Database:** H2. Tests use isolated `jdbc:h2:mem:cinema-test`; the default profile uses file-backed H2 and Hibernate `ddl-auto: update`. No numbered schema migration/version is present.
- **Approval timeout:** `demo.approval-timeout`, default `PT60S`; the deadline is capped at screening start. The 30-minute value in the C08 teaching example is illustrative, not this project's accepted timeout.
- **Before behavior:** pending rows with a deadline expire when the observed time is at or after the deadline. The persisted state becomes `EXPIRED`, `expiredAt` equals the deadline, seats are released from active allocation, and a late approval returns 409 while the expiration transaction commits. A pending row whose deadline is null currently reaches the policy's required-input check and fails with `NullPointerException` during reconciliation. Such a row can result from an older file-backed H2 schema after Hibernate adds the nullable deadline column.
- **Configuration and data setup:** tests use `ReservationIntegrationTests` with a fixed UTC clock and fixture data. No credentials are needed. Test configuration and evidence are in [evidence-and-evolution.md](evidence-and-evolution.md).

## Request and need

**Source:** C08's controlled-change exercise, adapted to the existing cinema reservation lifecycle. The application already has finite approval expiry. The identified gap is compatibility with a pre-existing `PENDING_APPROVAL` row that has no `approvalDeadline` after an in-place schema update.

**Need:** old pending rows must not become confirmable without a valid deadline, and their missing deadline must not make availability, approval or expiration reconciliation fail with an unhandled exception.

**Accepted observable rule:** a legacy `PENDING_APPROVAL` row with a null deadline is treated as invalid and expires on its first guarded reconciliation. The system records that first observation time in `expiredAt`, releases the hold through the existing lifecycle, and rejects a subsequent approval with 409. Normal rows keep the accepted rule `now >= approvalDeadline` and record the contractual deadline in `expiredAt`.

**Out of scope:** changing the normal timeout from its configured value; adding a worker, new endpoint, database engine or durable notification transport; claiming behavior for direct SQL writers; guaranteeing immediate expiry while the application is stopped.

## Acceptance conditions

| ID | Condition |
|---|---|
| AC-01 | A valid approval at `approvalDeadline - 1 ns` may become `CONFIRMED` if authority, screening and allocation checks pass. |
| AC-02 | At `now == approvalDeadline`, a pending reservation becomes `EXPIRED`; approval returns 409; it never becomes `CONFIRMED`. |
| AC-03 | After the deadline, the result remains `EXPIRED`; repeated or delayed approval cannot resurrect the reservation or its old seat hold. |
| AC-04 | A legacy pending row with a null deadline is failed closed at the first locked reconciliation, becomes `EXPIRED`, and records `expiredAt = observedAt`. |
| AC-05 | Expiring a hold releases all seats atomically; the existing `(screeningId, seatId)` exclusivity rule continues to reject a conflicting live allocation. |
| AC-06 | `DRAFT`, cancellation, authorization and valid non-expired approval behavior remain unchanged. |

## Impact analysis (C08 baseline)

This matrix records the impact forecast against the frozen C08 baseline. Actual post-change behavior and implementation evidence are recorded in the C09 sections below and in [the C09 status report](06_reviews_and_status/STATUS_REPORT_C09.md).

| Dimension / artifact | Decision and reason | Required delta or verification | Evidence |
|---|---|---|---|
| Requirement and lifecycle: BR-06/BR-08, OP-05, C02 v0.2 | **CHANGE:** define fail-closed behavior for legacy pending rows without a deadline. Normal deadline semantics remain unchanged. | Add a C08 compatibility rule and C09 implementation handoff. | This card; test plan below. |
| State model: `docs/03_architecture/views/STATE_OWNERSHIP.md` | **CHECK:** normal `PENDING_APPROVAL → EXPIRED` exists; the current null-deadline failure is not represented. | Show the current failure in the AS-IS view and the proposed C09 transition separately. | Current service and policy source; reviewed state diagram. |
| Expiration design: C05 policy, contracts and sequence | **CHANGE:** current precondition assumes a non-null deadline; old rows violate it. | Specify the legacy branch, observed-time timestamp and one-event behavior; keep the pure normal deadline policy strict. | `ExpirationService`, `FinitePendingExpirationPolicy`, C05 design docs. |
| Persistence and old data | **CHECK:** `approvalDeadline` is nullable and there is no migration version. Hibernate `update` can add a null column to existing rows. | Fail closed on first reconciliation; do not infer a deadline from an undocumented historical timestamp. | `Reservation` mapping, `application.yaml`; no migration scripts found. |
| API and authorization | **CHECK:** late/invalid rows must still return 409 after authorized approver checks; unauthorized calls must not mutate state. | Verify 409 + committed `EXPIRED`, 403 without mutation, and subsequent GET/readback. | `ReservationService.approval`, `ReservationController`, existing test references. |
| Seat allocation | **NO CHANGE to invariant:** expiry releases all seats; active allocation is scoped to a screening-seat pair. | Re-run conflict and release regression tests. | BR-02 and `ReservationRepository.findActiveSeatIds`. |
| Notification behavior | **CHECK / documentation correction:** current notification listener logs an AFTER_COMMIT response; there is no durable outbox or delivery retry. | Describe the actual log event; keep durable outbox as a TO-BE architecture decision, not an AS-IS claim. | `NotificationService`, C05 contracts, ADR-02. |
| Build, tests and release | **CHECK:** baseline integration tests require a loopback HTTP server, which the current sandbox denies. | Run persistence-level integration tests in a normal local environment or hosted CI after C09. | Test output and blocked reason in [evidence-and-evolution.md](evidence-and-evolution.md). |
| Operation and recovery | **CHANGE:** a legacy pending row is finalized at first service-mediated reconciliation; no hard real-time guarantee is introduced. | Document trigger points and the stopped-process limitation. | C05 expiration sequence, this card. |

## Alternatives

| Option | Meets AC? | Benefit | Cost / risk / rollback | Verification |
|---|---|---|---|---|
| **A — expire missing-deadline rows on first locked reconciliation (recommended)** | Yes. Invalid legacy rows cannot be approved; holds are released and history remains. | Small change to the existing expiration owner; no new infrastructure or guessed historical deadline. | Some old requests may expire immediately even if they were recently created; that is the explicit fail-closed policy. Rollback would reintroduce reconciliation failure. | Unit tests for null-deadline rows and database-backed tests for status, `expiredAt`, 409 and released seats. |
| **B — backfill a deadline during migration** | Potentially, if the original approval request time is trustworthy. | Preserves legacy rows that are still within the intended timeout. | Existing rows may lack `approvalRequestedAt`; choosing `createdAt` or a new timeout can silently extend or shorten approval windows. Needs migration/versioning and deployment coordination. | Migration test against a copy of the old H2 schema and readback of each backfilled row. |
| **C — leave rows unchanged and reject every operation** | No; it prevents approval but does not reconcile status or release the hold. | No code or data change. | Availability and reads can continue failing; stale holds remain. | Reproduce null-deadline failure and manual-cleanup procedure. |

**Inaction consequence:** the first reconciliation of a null-deadline pending row can fail before completing the request, leaving the reservation pending and its lifecycle hard to observe. There is no evidence that current production data contains such a row; the file-backed schema makes the case plausible, so the implementation should be defensive.

## Decision and review

- **Project decision:** Option A was selected on 2026-11-30 by the project decision maker (user). This records the decision made in the project conversation; it does not close the outstanding independent peer review.
- **Decision authority:** Project decision maker (user; name not recorded in this artifact). **Decision date:** 2026-11-30. **Disposition:** `ACCEPT` Option A, recorded in the project conversation.
- **Peer reviewer:** **pending**. A different team member must review the acceptance conditions, impact analysis and chosen fallback. This document does not claim that review has occurred.
- **Review challenge to resolve:** whether immediate expiry at first reconciliation is acceptable for old records with unknown request time. If not, the team must provide a trustworthy source timestamp before selecting Option B.
- **C08 status:** Option A was selected and recorded; independent peer review remains open. Formal review completion is not claimed.

## C09 handoff

C09 implements only this selected delta:

1. Treat a `PENDING_APPROVAL` reservation with null `approvalDeadline` as due in `ExpirationService` before calling the strict pure policy.
2. Transition it to `EXPIRED`, set `expiredAt` to the first locked observation time, publish the existing response event once, and preserve the existing transaction/seat-release rules.
3. Add deterministic tests for the legacy null-deadline case and keep the normal `deadline - 1 ns`, exact-deadline and post-deadline behavior.
4. Run the database-backed integration suite in an environment where the embedded HTTP server can bind its loopback pipe; record the clean-checkout result and CI/build evidence.
5. Update the state/sequence diagrams and AS-IS contract only after the code matches this handoff.

Do not report the acceptance or peer review as complete until the team fills in the owner, reviewer, date and disposition above.
