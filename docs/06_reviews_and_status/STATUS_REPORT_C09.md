# C09 - implementation and release-candidate status

## Change and identity

- **Selected change:** C08 / CR-08, Option A. The project decision maker selected the fail-closed rule on 2026-11-30; the decision record and outstanding independent review are in [the change card](../intent-and-change.md).
- **Before:** `41762339a53eaca5e41e75814e172a4502f0cc7f` (merged C08 `main`).
- **After:** C09 implementation commit `281529e` on `exercise/c09-legacy-pending-deadline`.
- **Schema/configuration:** no schema migration or new configuration. The change uses the existing nullable `approvalDeadline`, H2/JPA mapping and locked expiration service.
- **Artifact:** no release tag or distributable release candidate is declared while required evidence remains open.

## Implemented scope

- A legacy `PENDING_APPROVAL` row with a null deadline expires at its first locked reconciliation. The observation time is stored in `expiredAt`; one response event is published in the transaction.
- Rows with a deadline still use the strict pure expiration policy. Normal expiry remains inclusive (`now >= approvalDeadline`) and stores the contractual deadline in `expiredAt`.
- The change is covered by service-level unit tests, an H2/JPA persistence integration test and an HTTP integration test for 409, committed state and seat release.
- Earlier invariants and the OP-05 requirement, state-ownership diagram, C05 expiration-policy/sequence/contracts, C09 test map, repository README and evidence index have been checked and updated to reflect the implemented behavior. No API endpoint, schema or configuration changed.

## Verification and review

| Evidence | Status | Result |
|---|---|---|
| `ExpirationServiceTests` + `PendingExpirationPolicyTests` | PASS | 13 tests; 0 failures/errors/skips. |
| `LegacyDeadlinePersistenceIntegrationTests` | PASS | 1 test; real H2/JPA commit, status, timestamp and seat-allocation readback. |
| `ReservationIntegrationTests.legacyPendingWithoutDeadlineExpiresOnFirstApprovalReconciliation` | BLOCKED | Embedded Tomcat could not establish its loopback connection in this restricted environment (`SocketException: Permission denied: connect`); test method did not run. |
| Full `clean verify` via `backend/verify-c09.ps1` | BLOCKED | Compilation succeeded; 87 tests were discovered, 0 assertion failures and 67 errors. HTTP test contexts failed to start because loopback connections are denied in this environment; targeted unit and H2/JPA checks passed separately. |
| CI | NOT AVAILABLE | The repository has no workflow under `.github/workflows`; `backend/verify-c09.ps1` provides the repeatable local command. |
| Independent code review | NOT RUN | Reviewer identity and review disposition are still pending. |
| Clean-checkout reproduction by a second member | NOT RUN | Must be performed and recorded by another team member. |

Commands, environment details and exact output interpretation are recorded in [the evidence log](../evidence-and-evolution.md). To run the repeatable backend verification on Windows, use `cd backend` followed by `./verify-c09.ps1`. If Mockito self-attachment is denied, pass the installed Mockito agent jar with `-MockitoAgentJar`.

## Release-candidate decision

**HOLD.** The implementation and H2 persistence path passed their recorded tests, but the required HTTP integration run is blocked here, independent review is outstanding, and another member has not reproduced the build from a clean checkout. Do not create a release tag or describe the change as release-ready until those checks are completed and recorded.
