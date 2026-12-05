# Confirm Reservation through approval and expiration — implemented design

This describes the current demo implementation, complementing [expiration contracts](DESIGN_CONTRACTS.md) and [expiration sequences](EXPIRATION_SEQUENCE.md). Requirements are [OP-03](../02_requirements_and_spec/operations/OP-03_CONFIRM.md), [OP-05](../02_requirements_and_spec/operations/OP-05_APPROVE.md) and [C08 change](../intent-and-change.md). The [architecture conformance record](../03_architecture/CONFORMANCE.md) distinguishes the target outbox and database uniqueness from the implemented service lock and logged events.

## Operation contract and state

`ReservationController.confirm` accepts `POST /reservations/{id}/confirm` and `X-User-Id`; `ReservationService.confirm(id, userId)` requires an existing reservation owned by that supplied identity, in `DRAFT`, with a non-cancelled screening strictly before its start and no overlapping active allocation after reconciliation. Creation has already validated the user, screening and seats. The header is a demo identity, not authentication. A missing reservation is 404, a non-owner 403, and an invalid state, unavailable screening or conflicting seat is 409. A rejection leaves the requested draft unchanged, but earlier reconciliation of other pending rows can still commit.

On success, if no selected seat requires approval, `Reservation.confirm()` changes status to `CONFIRMED`. Otherwise `requestApproval` sets `PENDING_APPROVAL`, request time, finite deadline, required-seat IDs, policy text and demo approver ID. The deadline is the earlier of request plus configured timeout (default 60 seconds) and screening start. `ApprovalPolicy.requiresApproval` checks VIP type for seats associated with a cinema hall; legacy hall seats numbered 3 or 4 require approval. The existing reservation-seat associations are retained: the whole reservation is an allocation when confirmed or a live pending hold. There is no separate per-seat allocation write.

`approval(id, approverId, request)` requires the stored approver (or the demo fallback for legacy rows) and an `APPROVE` or `REJECT` decision. Authority and decision validation precede reconciliation. After reconciliation, it requires a live pending reservation, an uncancelled screening before start and no competing allocation, then rechecks expiration at a fresh clock instant. Approval sets `CONFIRMED`; rejection sets `REJECTED`; both record decision, actor and time. A rejection releases the whole hold from active queries while preserving seat links. Invalid authority is 403, invalid decision 400, and stale state, time or conflict 409. A due or legacy pending row can become `EXPIRED` even when the approval returns 409. Cancellation is a separate owner operation and also releases a hold while preserving history.

`ExpirationService.expireIfDueLocked` expires normal pending rows at or after their deadline, recording that deadline as `expiredAt`. A legacy null deadline expires at its first locked observation and records the observation time. Availability, lifecycle commands, GET reconciliation and the scheduled sweep provide reconciliation paths; details and their transaction differences are in [expiration sequences](EXPIRATION_SEQUENCE.md).

## Responsibilities and transaction boundary

```mermaid
classDiagram
    ReservationController --> ReservationService : confirm and approval
    ReservationService --> ReservationRepository : lookup and conflict query
    ReservationService --> ScreeningRepository : screening lock
    ReservationService --> ExpirationService : reconcile pending
    ReservationService --> ApprovalPolicy : requiresApproval
    ReservationService --> PendingExpirationPolicy : deadline
    FinitePendingExpirationPolicy ..|> PendingExpirationPolicy
    ExpirationService --> PendingExpirationPolicy : isDue
    ExpirationService --> ReservationRepository : pending lookup
    ExpirationService --> ScreeningRepository : lock for sweep
    ReservationService --> Reservation : transitions
    ExpirationService --> Reservation : expire
    Reservation --> Seat : selected seats
    ReservationService --> ApplicationEventPublisher : publish response
    ExpirationService --> ApplicationEventPublisher : publish response
    ApplicationEventPublisher ..> NotificationService : after commit listener
```

The service obtains a scalar screening ID, locks that screening with `PESSIMISTIC_WRITE`, and only then loads the reservation. The lock is held until transaction completion. `countOtherAllocations` checks all selected seat IDs against other pending or confirmed reservations after due rows have been reconciled. Conflicts reject the entire transition; application-mediated competing transitions on the same screening serialize. The join-table constraint is per reservation and seat, not a database-wide screening/seat uniqueness constraint; direct database writers bypass the service guarantee.

`confirm` and `approval` are transactional with `noRollbackFor = ReservationException.class`. Managed JPA entities are persisted by dirty checking. A business exception can commit prior expiration; other unchecked failures normally roll back. Confirmed, rejected and expired transitions publish `ReservationResponse` events; the after-commit listener logs them, without durable external delivery or retry. Entering pending does not publish an event. See [contracts](DESIGN_CONTRACTS.md) for rollback and GET details.

## Confirmation and decision sequences

```mermaid
sequenceDiagram
    actor Client
    participant C as ReservationController
    participant V as ReservationService
    participant R as ReservationRepository
    participant S as ScreeningRepository
    participant E as ExpirationService
    participant P as ApprovalPolicy
    participant T as PendingExpirationPolicy
    participant D as Reservation
    participant A as ApplicationEventPublisher
    Client->>C: confirm(id, X-User-Id)
    C->>V: confirm(id, userId)
    Note over V,S: Transaction begins
    V->>R: findScreeningId(id)
    V->>S: findLockedById(screeningId)
    V->>R: findById(id) and check owner
    V->>E: expireDueLocked(screeningId)
    Note over V: Check DRAFT and screening before start
    V->>R: countOtherAllocations for selected seats
    alt conflict or invalid state/time
        V-->>C: ReservationException (409)
        Note over V,E: Earlier reconciliation can commit
    else no conflict
        V->>P: requiresApproval for each seat
        alt no approval required
            V->>D: confirm()
            V->>A: publishEvent(response)
        else at least one requires approval
            V->>T: deadline(now, screeningStart)
            V->>D: requestApproval(now, deadline, required, approver)
        end
        Note over V,D: Commit state and release screening lock
        V-->>C: ReservationResponse
        C-->>Client: 200 and response
    end
```

Missing reservation/screening and non-owner exits occur before reconciliation; the diagram omits those exits. The service rechecks the start time after policy evaluation before changing status.

```mermaid
sequenceDiagram
    actor Approver
    participant C as ReservationController
    participant V as ReservationService
    participant R as ReservationRepository
    participant S as ScreeningRepository
    participant E as ExpirationService
    participant D as Reservation
    participant A as ApplicationEventPublisher
    Approver->>C: approval(id, X-User-Id, decision)
    C->>V: approval(id, approverId, request)
    Note over V,S: Transaction begins
    V->>R: findScreeningId(id)
    V->>S: findLockedById(screeningId)
    V->>R: findById(id)
    Note over V: Check approver and decision, else 403 or 400
    V->>E: expireDueLocked(screeningId)
    Note over V: Check pending state and screening time
    V->>R: countOtherAllocations for selected seats
    V->>E: expireIfDueLocked(reservation, now)
    alt expired or other state/time/conflict failure
        V-->>C: ReservationException (409)
        Note over V,E: Reconciled expiration can commit
    else live and valid
        V->>D: decide(decision, approverId, now)
        V->>A: publishEvent(response)
        Note over V,D: Commit decision and release lock
        V-->>C: ReservationResponse
        C-->>Approver: 200 and response
    end
```

In both sequences, expiration publishes its own response event when a transition occurs; the existing [expiration sequence](EXPIRATION_SEQUENCE.md) shows that nested behavior. Errors can exit before the later calls shown.

## Branch trace and verification oracles

All named tests below are in [ReservationIntegrationTests](../../backend/src/test/java/com/reservedbytes/cinema_reservation/ReservationIntegrationTests.java) unless otherwise stated. The [C09 follow-up evidence](../evidence-and-evolution.md#follow-up-verification--2026-12-05) records 87 passing backend executions at `0ae7a691e93f7c31d362c648745a95d59e770cb0`; the [final audit](../FINAL_AUDIT.md) records a later 87-test run. Those are historical executions, not a new run of this documentation revision.

| Requirement / branch | Design element and actual method | Existing test and expected oracle |
|---|---|---|
| OP-03 REQ-03, V-03.1: standard | `confirm`, `ApprovalPolicy.requiresApproval`, `Reservation.confirm` | `availabilityTracksOnlyConfirmedAndCancellationPreservesHistory`: 200, confirmed, seat unavailable; repeat confirm 409. |
| OP-03 BR-07/08, V-03.2: mixed | `confirm`, `deadline`, `requestApproval` | `mixedReservationHoldsAllSeatsAndApprovalPreservesHoldAndHistory`: pending with deadline and required subset, all seats unavailable; competitor 409. |
| OP-03 REQ-04, BR-02, V-03.3/4: conflict | screening lock and `countOtherAllocations` in `confirm` | `concurrentConflictingConfirmationsHaveOneWinner`: one 200, one 409, one confirmed; `mixedConflictDoesNotPartiallyAllocate`: 409 and no partial allocation. |
| OP-03 ownership, state and time errors | `lockedReservation`, `requireBeforeStart`, `confirm` | `rejectsNonOwnersAndMissingReservationsWithoutChangingState`: 403/404 and draft unchanged; `confirmAndCancelRespectStartBoundary`: 200 before start, 409 at/after; `availabilityTracksOnlyConfirmedAndCancellationPreservesHistory`: repeat 409. |
| OP-05 REQ-08/09, V-05.1/3: authority and approval | `approval`, `Reservation.decide` | `unauthorizedAndInvalidDecisionsDoNotChangePendingOrHold`: 403/400, pending hold retained; `mixedReservationHoldsAllSeatsAndApprovalPreservesHoldAndHistory`: approved, still unavailable, decision actor recorded. |
| OP-05 REQ-10, V-05.2: rejection and release | `approval`, `decide`, active-seat query | `terminalReleaseIsAtomicAndStaleDecisionsCannotAffectNewAllocation`: rejected and all seats available; stale decisions cannot affect a new hold. |
| OP-05 BR-06/08, V-05.4: deadline | `expireDueLocked`, `expireIfDueLocked`, `isDue` | `approvalDeadlineBoundaryAndAvailability`: before deadline confirmed; at/after deadline 409, expired, seats available. |
| C08/C09 legacy amendment | `expireIfDueLocked`, `Reservation.expire` | `legacyPendingWithoutDeadlineExpiresOnFirstApprovalReconciliation`: 409, expired at observation; [firstLockedReconciliationCommitsExpiryAndReleasesLegacyHold](../../backend/src/test/java/com/reservedbytes/cinema_reservation/LegacyDeadlinePersistenceIntegrationTests.java) independently reads committed state and released hold. |
| OP-05 V-05.5: approval/cancel race | screening lock in `approval` and `cancel` | `approvalCancelRaceNeverResurrects`: checks allowed race outcomes and no resurrection. |
| Expiration rollback and publication | transaction and after-commit listener | `c05RollbackRestoresPendingAndSuppressesExpirationNotification`: rollback preserves pending and suppresses notification, successful retry expires. |

OP-05 V-05.5 says exactly one of approval and cancellation succeeds. The implementation and race test permit both to succeed in sequence if approval commits first and cancellation then cancels the confirmed reservation; the final state is cancelled. This specification discrepancy remains open. The tests exercise the local application and database, not direct concurrent database writers, production authentication, durable notification delivery, an upgrade of a real old database file, or participant acceptance. C12 remains NOT RUN.
