# Evidence and evolution

## C08 — baseline and test record

**Baseline before C08:** `main` at `895acdbe05da74aa58f6f811d53433a1c004dfd5` (2026-11-16), clean. Specification: C02 v0.2, BR-06/BR-08/BR-09 and OP-05. Project target: Java 21; observed runtime: Temurin 25.0.2, Maven Wrapper 3.9.16. Test database: isolated H2 `jdbc:h2:mem:cinema-test`, schema created by Hibernate; no versioned migration is present. Default approval timeout is `PT60S` unless `demo.approval-timeout` overrides it; deadline is capped at screening start.

### TC-C08-01 — live approval before deadline and the inclusive deadline boundary

**Test basis:** BR-06/BR-08 and OP-05 in C02 baseline v0.2. The normal deadline is inclusive for expiry: approval is valid only while `now < approvalDeadline`.

| Step | Action | Expected before execution | Actual / evidence |
|---|---|---|---|
| 1 | Run `PendingExpirationPolicyTests` against the frozen C08 baseline. | 8 policy tests pass, including one nanosecond before, exactly at and after the deadline. | **PASS:** `.\mvnw.cmd -Dtest=PendingExpirationPolicyTests test` — 8 tests, 0 failures/errors/skips; Maven BUILD SUCCESS, 2026-11-30. |
| 2 | Exercise the real approval endpoint and persisted state at 59, 60 and 61 seconds using `ReservationIntegrationTests.approvalDeadlineBoundaryAndAvailability`. | 59s: `CONFIRMED`; 60s and 61s: HTTP 409 and persisted `EXPIRED`; released seats are available. | **BLOCKED in this sandbox:** Spring failed to start embedded Tomcat because its loopback pipe was denied (`SocketException: Permission denied: connect`). This is an environment limit, not a passing integration result. Run the command below on a normal developer machine or hosted CI. |

Reproduction command for the blocked integration check:

```powershell
cd backend
.\mvnw.cmd "-DargLine=-javaagent:C:\Users\radue\.m2\repository\org\mockito\mockito-core\5.23.0\mockito-core-5.23.0.jar" "-Dtest=ReservationIntegrationTests#approvalDeadlineBoundaryAndAvailability" test
```

The Mockito agent avoids dynamic self-attachment on this JDK. The remaining blocker is the embedded server's loopback socket. Do not mark the integration case PASS unless its report is produced outside this restricted environment.

### TC-C08-02 — legacy pending row without an approval deadline

**Test basis:** C08 requires the change analysis to address existing records; the schema is updated in place and `approvalDeadline` is nullable.

| Step | Action | Expected before execution | Actual / evidence |
|---|---|---|---|
| 1 | Inspect `Reservation.approvalDeadline`, `application.yaml` and the expiration call path. | Existing pending rows with a null deadline must have a defined, safe outcome. | **Baseline defect confirmed by source inspection:** the pending policy requires a non-null deadline; `ExpirationService` passes the value directly to it, so a legacy row can throw during reconciliation. No claim of a runtime reproduction. |
| 2 | After the team accepts Option A in [the C08 change card](intent-and-change.md), create a legacy pending row with no deadline and trigger locked reconciliation. | Row becomes `EXPIRED`; `expiredAt` is the first observation time; the hold is released; late approval returns 409 and cannot resurrect it. | **NOT RUN at C08:** this is the C09 implementation test basis. The C08 branch intentionally does not change application code before the decision. |

### Additional baseline evidence and limits

- `PendingExpirationPolicyTests` ran at the frozen baseline: 8/8 passed. This proves the pure time policy only; it does not prove persistence, HTTP status or seat release.
- `ReservationIntegrationTests.approvalDeadlineBoundaryAndAvailability` contains the real 59/60/61-second endpoint and repository assertions. Its execution is blocked here by sandbox loopback permissions.
- Existing `ReservationIntegrationTests` source also covers late-approval commit and released seats in `terminalReleaseIsAtomicAndStaleDecisionsCannotAffectNewAllocation("EXPIRE")`, but the test source is not a substitute for a new execution.
- Historical test totals in `TEST_SUITE_SUMMARY.md`, prior audit reports, or old C05 records are not attributed to this C08 run.
- C08 code implementation has not occurred on this branch. The exact proposed change is listed in `intent-and-change.md` for C09.

## C09–C11 live evidence slots

Complete these sections only when the corresponding exercise is reached. Store actual commands, environment, commit and results; do not backfill outcomes from old reports.

### C09 — implementation, integration, CI and release

- Accepted C08 decision/reviewer:
- Implemented commit:
- New and regression tests:
- CI workflow/result:
- Clean-checkout reproduction:
- Release/tag decision:

### C10 — operational behavior and logs

- Operational scenario and expected evidence:
- Log fields reviewed against code:
- Privacy/secrets check:
- Actual run and result:

### C11 — validation plan

- Product baseline/commit:
- A/B/C/D protocol locations:
- Actual results: `NOT RUN` until C12 is performed:
