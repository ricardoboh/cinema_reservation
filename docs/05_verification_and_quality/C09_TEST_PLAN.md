# C09 - test map and actual status

## Change under test

For a legacy `PENDING_APPROVAL` reservation whose deadline is null, the first locked reconciliation must commit `EXPIRED`, store the first observation time in `expiredAt`, publish one response event, and release the pending seat hold. A later approval must return `409 Conflict`. Normal deadline behavior remains unchanged: one nanosecond before the deadline is live; exactly at and after it is expired.

## Acceptance and regression mapping

| Requirement | Test | Expected evidence | Actual status |
|---|---|---|---|
| Legacy row fails closed at the service guard | `ExpirationServiceTests.legacyPendingWithoutDeadlineExpiresAtFirstObservationAndPublishesOnce` | `EXPIRED`, `expiredAt = observedAt`, one event, repeated call is a no-op | **PASS** as part of 13/13 service and policy tests. |
| Legacy row commits through the real persistence layer and releases allocation | `LegacyDeadlinePersistenceIntegrationTests.firstLockedReconciliationCommitsExpiryAndReleasesLegacyHold` | H2/JPA readback shows `EXPIRED`, observation timestamp, and no pending allocation | **PASS**, 1/1 H2/JPA integration test. |
| Late approval returns 409 and cannot resurrect a legacy row | `ReservationIntegrationTests.legacyPendingWithoutDeadlineExpiresOnFirstApprovalReconciliation` | HTTP 409, persisted `EXPIRED`, correct timestamp, freed seats, one notification | **BLOCKED** before test execution because embedded Tomcat's loopback connection is denied in this environment. |
| Normal 59/60/61 second boundary remains unchanged | `ReservationIntegrationTests.approvalDeadlineBoundaryAndAvailability`; `PendingExpirationPolicyTests.expiresExactlyAtDeadlineWithNanosecondPrecision` | 59s approval succeeds; 60s/61s expire; pure policy preserves one-nanosecond boundary | **PARTIAL:** pure policy boundary passed; HTTP/persistence test context is blocked by loopback permission. |
| Cancellation, authorization, stale decisions and allocation regressions | Existing `ReservationIntegrationTests` lifecycle cases | Existing service/API invariants remain intact | **NOT VERIFIED in this environment:** full `clean verify` attempted; HTTP contexts failed to start before their tests ran. |

## Reproduction

From `backend`, run the C09 verification script on a machine that permits loopback connections:

```powershell
.\verify-c09.ps1
```

On JDKs where Mockito self-attachment is restricted, pass the locally installed Mockito agent jar:

```powershell
.\verify-c09.ps1 -MockitoAgentJar "$env:USERPROFILE\.m2\repository\org\mockito\mockito-core\5.23.0\mockito-core-5.23.0.jar"
```

Exact execution output and the observed sandbox limitation are recorded in [the evidence log](../evidence-and-evolution.md).
