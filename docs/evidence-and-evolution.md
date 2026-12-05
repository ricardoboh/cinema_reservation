# Evidence and evolution

The placeholder `<MAVEN_REPOSITORY>` in the historical commands below replaces the original user's absolute Maven repository path. Substitute the current machine's local Maven repository path to reproduce; the recorded commands and outcomes are otherwise unchanged.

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
.\mvnw.cmd "-DargLine=-javaagent:<MAVEN_REPOSITORY>\org\mockito\mockito-core\5.23.0\mockito-core-5.23.0.jar" "-Dtest=ReservationIntegrationTests#approvalDeadlineBoundaryAndAvailability" test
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
| Service and pure-policy tests | `cd backend; .\mvnw.cmd "-DargLine=-javaagent:<MAVEN_REPOSITORY>\org\mockito\mockito-core\5.23.0\mockito-core-5.23.0.jar" "-Dtest=ExpirationServiceTests,PendingExpirationPolicyTests" test`; 13 tests pass | **PASS:** 13 tests, 0 failures/errors/skips; BUILD SUCCESS, 2026-11-30. |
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

**Trial:** 2026-12-05, branch `docs/swi-final-completion`, tested commit `87b899c86298682d44a0630c051668ec1d131209`, clean working tree at start. Windows 11, OpenJDK 23.0.1, H2 2.4.240. The existing packaged application was started with a new temporary file database, `ddl-auto=update`, port 18080, and the `dev` profile only for initial fixtures. The subsequent starts used the default profile and the same file with `IFEXISTS=TRUE`, avoiding reseeding. The default developer database was not used. Initial fixture: user 1, screening 1 on 2026-12-06, standard seats 1 and 2. Expectations were set before execution: confirmation succeeds and makes seat 1 unavailable; a competing confirmation returns 409 and remains a draft; a missing database prevents startup and a valid database allows recovery; restart preserves confirmation and permits another booking.

| Situation | Expected and actual outcome | How correctness was verified | What do logs show / is logging needed? |
|---|---|---|---|
| Successful operation | **PASS:** create returned 201 `{"id":1}`; confirmation returned 200, reservation 1 `CONFIRMED`, screening 1, seat 1. | Availability returned seat 1 `UNAVAILABLE`; offline H2 query found `(1, 1, CONFIRMED, 1)` after stopping the server. | The existing after-commit notification log records the confirmation. Routine success logging is not essential for correctness; HTTP and database state establish the outcome. |
| Conflict rejection | **PASS:** second create returned 201 `{"id":2}`; confirm returned 409 `{"detail":"A selected seat is already held or confirmed for this screening.","instance":"/reservations/2/confirm","status":409,"title":"Conflict"}`. | Offline query found reservation 1 `CONFIRMED`, reservation 2 `DRAFT`, both referencing seat 1; count of confirmed allocations for screening 1/seat 1 was 1. | This is an ordinary business rejection; the HTTP response is sufficient and an error log is unnecessary. The existing confirmation log does not establish the conflict or uniqueness. |
| Database failure and recovery | **PASS, startup-failure variant:** starting a separate instance on 18081 with a nonexistent file and `IFEXISTS=TRUE` failed; a GET availability request timed out without an HTTP response. A subsequent valid-database instance started and served requests. No write was attempted against the failed instance. | Failure logs and process termination establish startup failure, not a runtime transaction failure. Successful GET and subsequent booking against the valid database establish recovery; offline queries establish its state. | A technical failure needs diagnostics. Hibernate reported time, component, SQLState 90146 and missing database; Spring reported `Application run failed`. No additional logging event was necessary. |
| Restart and recovery | **PASS for the observed reservation:** reservation 1 was confirmed before shutdown; after starting with the same file, GET returned 200 `CONFIRMED` with seat 1, and availability remained `UNAVAILABLE`. A further create returned 201 `{"id":33}` and confirm returned 200 `CONFIRMED` for seat 2. | Offline H2 queries before and after restart independently found reservation 1 and seat 1; the final query also found reservation 33 `CONFIRMED` with seat 2. | Startup logs identify successful Tomcat/application startup; the notification log records confirmation. `Stop-Process` did not produce graceful shutdown logs, so those logs cannot prove a clean shutdown or persistence. |

Relevant excerpts (local time, synthetic fixture IDs):

```text
2026-12-05T13:42:26.965+01:00 INFO  c.r.c.service.NotificationService : Notification: reservation 1 for user 1 is CONFIRMED
2026-12-05T13:43:18.518+01:00 WARN  org.hibernate.orm.jdbc.error : HHH000247: ErrorCode: 90146, SQLState: 90146
2026-12-05T13:43:18.579+01:00 ERROR o.s.boot.SpringApplication : Application run failed
2026-12-05T13:43:23.552+01:00 INFO  o.s.boot.tomcat.TomcatWebServer : Tomcat started on port 18080 (http) with context path '/'
```

The failure log also identified `JdbcSQLNonTransientConnectionException` and the missing temporary database with `IFEXISTS=true`. No credentials or real personal data were used. Existing notification logging includes a user ID; no new logging was added.

**Commands and evidence:** From the repository root, create a unique empty temporary directory and set `$d` to its absolute path with forward slashes; set `$jar` to the absolute `backend/target/cinema-reservation-0.0.1-SNAPSHOT.jar` and `$h2` to the local H2 2.4.240 jar. The actual run used `Start-Process java` with redirected logs and `-WindowStyle Hidden`, working directory `backend`, with these arguments:

```powershell
java -jar $jar --spring.profiles.active=dev "--spring.datasource.url=jdbc:h2:file:$d/cinema" --spring.jpa.hibernate.ddl-auto=update --server.port=18080
# Restart, after stopping the first process:
java -jar $jar "--spring.datasource.url=jdbc:h2:file:$d/cinema;IFEXISTS=TRUE" --server.port=18080
# Separate failure trial:
java -jar $jar "--spring.datasource.url=jdbc:h2:file:$d/cinema-missing;IFEXISTS=TRUE" --server.port=18081
```

After startup, the actual HTTP calls used `Invoke-WebRequest -UseBasicParsing`: POST `/reservations` with `Content-Type: application/json` and `{"userId":1,"screeningId":1,"seatIds":[1]}` twice; POST `/reservations/1/confirm` and `/reservations/2/confirm` with `X-User-Id: 1`; GET `/reservations/1` with that header and GET `/screenings/1/availability`. After restart the same create/confirm calls used seat 2 and the returned ID. The failed instance was probed with `Invoke-WebRequest -UseBasicParsing http://localhost:18081/screenings/1/availability -TimeoutSec 3` (timeout). IDs may differ on reproduction; always use the ID returned by create. Offline, after stopping the application, the independent query was:

```powershell
java -cp $h2 org.h2.tools.Shell -url "jdbc:h2:file:$d/cinema;IFEXISTS=TRUE" -user sa -sql "SELECT r.id,r.screening_id,r.status,rs.seat_id FROM reservation r JOIN reservation_seats rs ON r.id=rs.reservation_id ORDER BY r.id; SELECT COUNT(*) AS confirmed_allocations FROM reservation r JOIN reservation_seats rs ON r.id=rs.reservation_id WHERE r.screening_id=1 AND rs.seat_id=1 AND r.status='CONFIRMED'"
```

Before restart the rows were `(1,1,CONFIRMED,1)` and `(2,1,DRAFT,1)`; the count was 1. The final query also returned `(33,1,CONFIRMED,2)`.

**Limitations and remaining action:** Windows `Stop-Process` abruptly terminated the JVM; no graceful shutdown was observed. In an intermediate attempt, create returned 201 for draft 33, a mistakenly hard-coded confirmation of ID 3 returned 404, and immediate termination was followed by an offline query in which draft 33 was absent. Its cause was not established; this is a durability risk under abrupt termination, not evidence of graceful shutdown. The later create of seat 2 returned ID 33 and was successfully confirmed and independently observed. Do not retry an uncertain write without checking authoritative state. Repeat with a graceful shutdown and investigate the immediate-termination durability observation before relying on crash durability. The startup-failure variant does not demonstrate a database outage during a live transaction. C09 human-dependent actions remain outstanding.

Technical failures and lifecycle diagnostics are worth logging; routine business rejections need no error log. The observed logs establish startup, failure diagnosis and an after-commit notification, not database contents or seat exclusivity. HTTP responses and independent database queries were required for those claims.

#### C10 follow-up: graceful restart and missing draft

**2026-12-05 — PASS for graceful restart; missing draft not reproduced.** Tested branch `docs/swi-final-completion` at `87b899c86298682d44a0630c051668ec1d131209`, with the existing uncommitted C10 documentation; Windows, OpenJDK 23.0.1 and H2 2.4.240. The previously built application JAR had SHA-256 `a2269e278af413ca68d5709b8dfdfdc9828ff3e5ee185ae6201b1d5bfe337014`. A new temporary H2 file was seeded once using the dev profile as in the earlier trial, then that bootstrap process was gracefully stopped. Both measured starts used exactly the same default-profile configuration: `jdbc:h2:file:<temporary-directory>/cinema;IFEXISTS=TRUE;AUTO_SERVER=TRUE`, `--spring.application.admin.enabled=true`, and `--server.port=18080`. `AUTO_SERVER` enabled an independent H2 Shell connection while the application held the file; it was not a durability setting. The default `ddl-auto=update` and default H2 durability settings were retained. No developer database was used.

Before shutdown, create returned HTTP 201 `{"id":1}` and confirmation returned HTTP 200 with `id:1`, `screeningId:1`, `seatIds:[1]`, `status:"CONFIRMED"`, and `createdAt:"2026-12-05T12:48:11.258209Z"`. Availability reported seat 1 `UNAVAILABLE`. An independent H2 Shell connection while the application was running returned `(id=1, screening_id=1, status=CONFIRMED, seat_id=1)`, establishing a committed row visible to a separate connection.

The application's Spring Boot admin MBean requested shutdown. The application log showed `Application shutdown requested`, `Graceful shutdown complete`, `Closing JPA EntityManagerFactory`, and `HikariPool-1 - Shutdown completed` at 13:48:33 +01:00. The JVM was no longer present; a separate offline H2 Shell opened the file and returned the same row. The requesting JMX client exited 1 with `java.rmi.UnmarshalException` / `Connection reset` as the target terminated; the application logs and process check, rather than the client exit code, establish the observed shutdown. This shows the pool closed and the file could be reopened; it is not a physical-storage flush measurement.

After restart using the identical measured configuration, GET `/reservations/1` returned HTTP 200 with the same ID, `CONFIRMED` state and seat 1; availability again reported `UNAVAILABLE`. A further create returned HTTP 201 `{"id":2}` and confirmation returned HTTP 200 with `id:2`, `screeningId:1`, `seatIds:[2]`, `status:"CONFIRMED"`. An independent online query returned `(1,1,CONFIRMED,1)` and `(2,1,CONFIRMED,2)`.

To investigate abrupt termination separately, a create for seat 3 returned HTTP 201 `{"id":3}`; the process was immediately terminated with `Stop-Process` and an offline query using the actual returned ID found `(3,1,DRAFT,3)`. Thus this one attempt **did not reproduce** the earlier missing draft. Unlike the graceful run, it did not independently query ID 3 before termination, and it cannot establish a crash-durability guarantee or the cause of the earlier result. The earlier hard-coded confirmation of ID 3 instead of returned ID 33 was a procedure error, but does not explain the missing row. H2 write buffering or timing is a hypothesis, not an established cause. A successful response and the service's `@Transactional` boundary indicate a completed application transaction; independent visibility establishes committed state, while physical persistence through power loss or hardware failure requires a different experiment. No changes to application transactions or database durability settings were made.

Reproduction of this follow-up: use a new temporary directory `$d`, the existing `$jar` and `$h2` variables from the preceding commands, and seed the file with the preceding dev-profile command plus `--spring.application.admin.enabled=true`. Gracefully stop that bootstrap instance, then start the measured instance and its restart with the same arguments:

```powershell
java -jar $jar "--spring.datasource.url=jdbc:h2:file:$d/cinema;IFEXISTS=TRUE;AUTO_SERVER=TRUE" --spring.application.admin.enabled=true --server.port=18080
# Independent H2 query, both online and offline (omit AUTO_SERVER for the offline query):
java -cp $h2 org.h2.tools.Shell -url "jdbc:h2:file:$d/cinema;IFEXISTS=TRUE;AUTO_SERVER=TRUE" -user sa -sql "SELECT r.id,r.screening_id,r.status,rs.seat_id FROM reservation r JOIN reservation_seats rs ON r.id=rs.reservation_id ORDER BY r.id"
```

The HTTP commands were the preceding C10 `Invoke-WebRequest` calls, taking each confirm path from the returned create ID. For graceful shutdown a temporary Java helper used JDK `VirtualMachine.attach(pid)`, `startLocalManagementAgent()`, then a local JMX connection to invoke `shutdown` on `org.springframework.boot:type=Admin,name=SpringApplication`; it was compiled with `javac --add-modules jdk.attach GracefulStop.java` and run with `java --add-modules jdk.attach -cp <temporary-directory> GracefulStop <pid>`. Check the process and shutdown log before reopening the file. The abrupt test used create for seat 3 followed immediately by `Stop-Process -Id <pid>` and the same H2 query filtered by the returned ID. The temporary helper, logs and database were removed after the trial.

**Remaining limitation:** the original missing draft remains unexplained and crash/power-loss durability was not established. The graceful restart requirement is now verified; the separate startup-failure limitation and C09 human-dependent actions remain as recorded above.

### C11 — validation plan

Product baseline: `bd97bdf559528fe6da0b3d0d3fed23caf74ff2cf` on `docs/swi-final-completion`. The [C11 validation plan](05_verification_and_quality/C11_VALIDATION_PLAN.md) prepares methods A–D and a C12 session. All participant methods and results: **NOT RUN**; observations, findings and verdicts are reserved for C12.

**Technical preparation, 2026-12-05:** On Windows, the existing packaged backend was started at this baseline with the dev profile, a new temporary file-H2 database and `AUTO_SERVER=TRUE` on port 18080; the frontend Vite server returned HTTP 200 on port 5173. A separate H2 Shell connection read 3 users, 3 movies, 6 screenings, 120 standard and 40 VIP seats, and zero initial reservations. Screening 1 availability showed 60 standard and 20 VIP seats; after a technical standard booking one standard seat was unavailable. API create/confirm and cancel returned `CONFIRMED` and `CANCELLED`; independent SQL read both statuses and the cancellation timestamp. A VIP technical request reached `PENDING_APPROVAL` and fixture approver 3 approved it to `CONFIRMED`. These are setup checks, not participant validation. The separate file database and trial processes were removed. The frontend HTTP check did not establish an end-to-end browser session: the trial backend used port 18080 while the normal Vite proxy targets 8080. The C12 plan uses port 8080 for both services.

### C12 — Method D preparation; participant validation NOT RUN

Method D is proposed because a continuous two-person booking, change and solo rebooking exercises selection, confirmation, cancellation, released seats and a new booking while eliciting the customer's understanding. The [C11 protocol](05_verification_and_quality/C11_VALIDATION_PLAN.md) retains all four methods, the shared consent, assistance, reset and readback rules, Method D criteria and the private session form. Source review of the frontend and backend found the four methods consistent with the implemented standard booking, lookup, cancellation and VIP approval flows. The [participant card](05_verification_and_quality/C12_PARTICIPANT_SCENARIO.md) is separate from evaluator instructions.

**Technical preflight, 2026-12-05:** Windows; branch `docs/swi-final-completion`, commit `786c22f5dde838be3f76c5a18d28918c6d8f6054`, clean working tree at start. Application version `0.0.1-SNAPSHOT`; OpenJDK 23.0.1, Node 22.13.1, npm 10.9.2, H2 2.4.240. `backend/.\mvnw.cmd package` succeeded with 87 tests, zero failures, errors or skips. The packaged backend ran on 8080 with `--spring.profiles.active=dev` and `--spring.datasource.url=jdbc:h2:file:<new-temp-directory>/cinema;AUTO_SERVER=TRUE`; frontend ran from `frontend` with `npm.cmd run dev -- --host 127.0.0.1` on 5173 using the existing installed dependencies. The C11 setup documents `npm.cmd ci` for a fresh installation; it was not rerun here.

The frontend root returned HTTP 200 and JSON requests through its Vite proxy returned three movies and six screenings after fixtures finished. Independent H2 Shell seed queries returned three users, three movies, six screenings, 120 standard and 40 VIP seats, and zero reservations. Screening 1 initially returned 60 available standard and 20 available VIP seats. Through port 5173, creating and confirming customer 1's screening 1 seats 1 and 2 returned reservation 1 `CONFIRMED`; cancelling it returned `CANCELLED` with a timestamp; creating and confirming a new reservation for seat 1 returned reservation 2 `CONFIRMED`. A separate online H2 Shell query returned reservation 1 cancelled with historical seat links 1 and 2, and reservation 2 confirmed with seat 1. The initial attempt to filter availability produced no rows; a repeat lifecycle on the freshly reset database checked the returned seat entries directly: seats 1 and 2 were both UNAVAILABLE after confirmation, both AVAILABLE after cancellation, and respectively UNAVAILABLE and AVAILABLE after solo rebooking.

For reproduction use C11's setup and H2 Shell commands. The technical calls used `Invoke-RestMethod` through `http://127.0.0.1:5173`: GET `/movies`, `/screenings` and `/screenings/1/availability`; POST `/reservations` with JSON `{"userId":1,"screeningId":1,"seatIds":[1,2]}`, POST `/reservations/<returned-id>/confirm` and `/cancel` with `X-User-Id: 1`; repeat creation with `seatIds:[1]` and confirm its returned ID. The independent SQL was C11's reservation/seat query. IDs must be discovered on each run. After stopping the first backend, a second backend with a new temporary directory returned zero reservations, three movies and six screenings after fixture completion, and screening 1 again showed 60 standard and 20 VIP available. An earlier query during startup saw zero movies and screenings, demonstrating why startup alone is not sufficient: wait for fixtures before checking or beginning. This reset check retained the frontend process; C11 additionally requires closing the private browser and restarting both servers.

No browser automation was available for an interactive session. HTTP proxy and SQL checks do not establish browser rendering, navigation or end-to-end use. A browser-level technical walkthrough remains to be performed before a participant session. The technical checks are preparation, not participant validation.

**Execution:** Follow the private C11 setup and C12 checklist, verify a fresh seed and browser, obtain voluntary agreement and assign an anonymous ID, then give only the first part of the participant card. Record timing, actions, assistance and belief, independently read SQL and availability, deliver the change without resetting, and repeat before debriefing. Compare the observed outcomes and beliefs with C11's predeclared criteria and document limitations. Keep consent separately from anonymous notes.

**Remaining participant-dependent work:** recruit an eligible unfamiliar external adult, obtain agreement, conduct and observe the two stages and debrief, record independent state and assistance, analyze evidence and make a supported decision. Participant observations, findings and validation conclusions remain empty. C12 is **NOT RUN and not complete**; passing preparation does not establish participant validation.
