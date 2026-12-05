# Evidence and evolution

## C08 â€” baseline and test record

**Baseline before C08:** `main` at `895acdbe05da74aa58f6f811d53433a1c004dfd5` (2026-11-16), clean. Specification: C02 v0.2, BR-06/BR-08/BR-09 and OP-05. Project target: Java 21; observed runtime: Temurin 25.0.2, Maven Wrapper 3.9.16. Test database: isolated H2 `jdbc:h2:mem:cinema-test`, schema created by Hibernate; no versioned migration is present. Default approval timeout is `PT60S` unless `demo.approval-timeout` overrides it; deadline is capped at screening start.

### TC-C08-01 â€” live approval before deadline and the inclusive deadline boundary

**Test basis:** BR-06/BR-08 and OP-05 in C02 baseline v0.2. The normal deadline is inclusive for expiry: approval is valid only while `now < approvalDeadline`.

| Step | Action | Expected before execution | Actual / evidence |
|---|---|---|---|
| 1 | Run `PendingExpirationPolicyTests` against the frozen C08 baseline. | 8 policy tests pass, including one nanosecond before, exactly at and after the deadline. | **PASS:** `.\mvnw.cmd -Dtest=PendingExpirationPolicyTests test` â€” 8 tests, 0 failures/errors/skips; Maven BUILD SUCCESS, 2026-11-30. |
| 2 | Exercise the real approval endpoint and persisted state at 59, 60 and 61 seconds using `ReservationIntegrationTests.approvalDeadlineBoundaryAndAvailability`. | 59s: `CONFIRMED`; 60s and 61s: HTTP 409 and persisted `EXPIRED`; released seats are available. | **BLOCKED in this sandbox:** Spring failed to start embedded Tomcat because its loopback pipe was denied (`SocketException: Permission denied: connect`). This is an environment limit, not a passing integration result. Run the command below on a normal developer machine or hosted CI. |

Reproduction command for the blocked integration check:

```powershell
cd backend
.\mvnw.cmd "-DargLine=-javaagent:C:\Users\radue\.m2\repository\org\mockito\mockito-core\5.23.0\mockito-core-5.23.0.jar" "-Dtest=ReservationIntegrationTests#approvalDeadlineBoundaryAndAvailability" test
```

The Mockito agent avoids dynamic self-attachment on this JDK. The remaining blocker is the embedded server's loopback socket. Do not mark the integration case PASS unless its report is produced outside this restricted environment.

### TC-C08-02 â€” legacy pending row without an approval deadline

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
- At the C08 baseline, code implementation had not occurred. C09 implementation and its actual evidence are recorded in the section below.

## C09â€“C11 live evidence slots

Complete these sections only when the corresponding exercise is reached. Store actual commands, environment, commit and results; do not backfill outcomes from old reports.

### C09 - implementation, integration, CI and release

**Decision and baseline:** Option A was selected in the project conversation on 2026-11-30. The frozen C08 source baseline used for implementation is `41762339a53eaca5e41e75814e172a4502f0cc7f`; normal deadline semantics remain inclusive. Independent peer review is still pending.

**Implementation:** see [C09 status report](06_reviews_and_status/STATUS_REPORT_C09.md) for the final implementation commit and release-candidate status. A legacy `PENDING_APPROVAL` row with a null deadline expires on its first locked reconciliation and records `expiredAt = observedAt`. `FinitePendingExpirationPolicy` remains strict for non-legacy deadlines.

**Environment:** Windows; Temurin Java 25.0.2 (project compiler target 21); Maven Wrapper. Mockito's dynamic self-attachment is blocked in this sandbox, so the passing test commands supplied the locally installed Mockito 5.23.0 agent.

| Check | Command / expected | Actual result |
|---|---|---|
| Service and pure-policy tests | `cd backend; .\mvnw.cmd "-DargLine=-javaagent:C:\Users\radue\.m2\repository\org\mockito\mockito-core\5.23.0\mockito-core-5.23.0.jar" "-Dtest=ExpirationServiceTests,PendingExpirationPolicyTests" test`; 13 tests pass | **PASS:** 13 tests, 0 failures/errors/skips; BUILD SUCCESS, 2026-11-30. |
| H2/JPA persistence integration | Same agent argument, `-Dtest=LegacyDeadlinePersistenceIntegrationTests test`; persisted status/timestamp and seat allocation verified after service commit | **PASS:** 1 test, 0 failures/errors/skips; BUILD SUCCESS, 2026-11-30. |
| HTTP/API integration | Same agent argument, `-Dtest=ReservationIntegrationTests#legacyPendingWithoutDeadlineExpiresOnFirstApprovalReconciliation test`; expected 409, committed EXPIRED state, timestamp and released seats | **BLOCKED:** Tomcat could not establish its loopback connection (`SocketException: Permission denied: connect`) before the test method ran. This is an environment failure, not a product assertion result. Re-run with `backend/verify-c09.ps1` on a normal developer machine. |
| Full automated backend check | `cd backend; .\verify-c09.ps1 -MockitoAgentJar <installed-mockito-core-jar>`; clean compile and all unit/integration tests | **BLOCKED:** `clean verify` compiled 33 main and 7 test source files; 87 test cases were discovered, with 0 assertion failures and 67 errors caused by HTTP test contexts failing to start Tomcat due the same loopback permission. The database-only integration test and pure/service tests passed in this run. |
| CI | Look for a workflow triggered on push/PR | **NOT AVAILABLE:** this repository has no `.github/workflows` CI workflow. `backend/verify-c09.ps1` supplies a repeatable local `clean verify` command. |
| Independent clean checkout and review | A second team member follows the README and reviews the diff | **NOT RUN:** no independent reviewer/second member is available in this execution. Do not claim review or clean-checkout reproduction. |

The full release-candidate decision is **HOLD** until the blocked HTTP integration check, independent review and clean-checkout reproduction are recorded. A successful unit or database-backed check is not a substitute for those open items.

#### Follow-up verification — 2026-12-05

Executed locally on Windows 11 amd64, Oracle OpenJDK 23.0.1 (compiler target 21), Maven Wrapper 3.9.16, Node 22.13.1 and npm 10.9.2, at HEAD `0ae7a691e93f7c31d362c648745a95d59e770cb0` on `docs/swi-final-completion`. This is the existing working checkout, not an independent clean checkout.

| Working directory and exact command | Actual result |
|---|---|
| `backend`: `.\verify-c09.ps1` | Failed before execution: PowerShell execution policy disabled scripts. |
| `backend`: `.\mvnw.cmd clean verify` in sandbox | Failed before build: Maven could not create `C:\.m2\repository`. |
| `backend`: `.\mvnw.cmd clean verify` with permitted access to the existing Maven repository and loopback | **BUILD SUCCESS**, 87 tests, 0 failures, errors or skips. The 66 `ReservationIntegrationTests` include the legacy HTTP case and 59/60/61-second boundaries; `LegacyDeadlinePersistenceIntegrationTests` also passed. Mockito dynamic attachment generated a future-JDK warning. |
| `frontend`: `npm run build; npm run lint` | Both blocked by PowerShell execution policy on `npm.ps1`. |
| `frontend`: `npm.cmd run build` | **PASS**, TypeScript and Vite production build. |
| `frontend`: `npm.cmd run lint` | **PASS**, oxlint. |

The HTTP case sends an actual HTTP request to embedded Tomcat, injects a null deadline with SQL, and verifies 409, persisted expiry and observation time, released availability, repeat 409 and one notification. H2 is in-memory and created from the current schema; this is not an old file-backed database upgrade or restart test. Source inspection indicates the nullable mapping and Hibernate update support the compatibility path, but does not establish an actual upgrade result. Normal nanosecond policy boundaries are tested in memory; database precision at that boundary is not established. CI remains unavailable: no repository workflow or actual CI run was found. Independent review and clean-checkout reproduction remain outstanding. The original C09 assignment was not located, so the repository C08 handoff is the available test basis rather than proof of full assignment compliance.

The earlier blocked results above remain historical; the later local HTTP run supersedes their current verification status. Release remains on hold for outstanding human and assignment evidence.
#### C09 script execution and assignment clarification

On 2026-12-05, in `backend`, ran `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\verify-c09.ps1` with access to the existing Maven repository and loopback. On the Windows 11 / Java 23.0.1 / Maven 3.9.16 environment and revision recorded above, the script exited 0 with **BUILD SUCCESS: 87 tests, 0 failures, 0 errors, 0 skipped**; 66 were reservation integration cases. The script runs Maven `clean verify` and propagates its exit code. This is executed local automation, not a CI run. The bypass applies to the child PowerShell process only. The previous direct script invocation was blocked by the machine execution policy. The script rebuild replaced the earlier local JAR; the current artifact hash is in the manifest.

The user subsequently supplied the C09 assignment requirements in conversation. The original assignment document itself was unavailable; the current [status mapping](06_reviews_and_status/STATUS_REPORT_C09.md) compares the supplied requirements with evidence and open participation.
### C10 â€” operational behavior and logs

- Operational scenario and expected evidence:
- Log fields reviewed against code:
- Privacy/secrets check:
- Actual run and result:

### C11 â€” validation plan

- Product baseline/commit:
- A/B/C/D protocol locations:
- Actual results: `NOT RUN` until C12 is performed:
