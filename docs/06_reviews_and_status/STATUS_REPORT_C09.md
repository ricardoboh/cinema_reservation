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

The 2026-12-05 local verification at merge commit `0ae7a691e93f7c31d362c648745a95d59e770cb0` passed: backend `clean verify` ran 87 tests with no failures, errors or skips, including 66 reservation HTTP integration cases and the H2 persistence test. Frontend build and lint passed. See [the evidence log](../evidence-and-evolution.md) for commands, environment and limits.

The HTTP test uses embedded Tomcat and H2/JPA, with a synthetic null-deadline row and fixed clock. An actual old file-backed schema upgrade and restart were not tested. No CI workflow or CI run was found. Independent review and reproduction by a second member remain open. The user supplied the C09 assignment requirements on 2026-12-05; the original assignment document itself was not available. The mapping below uses those supplied requirements.

## Release-candidate decision

**HOLD for submission/release:** local checks pass, because independent review and a named release owner remain outstanding; independent clean-checkout reproduction is blocked as documented below. No release tag or published artifact is claimed. See the [candidate manifest](C09_RELEASE_MANIFEST.md).

## Assignment traceability and outstanding participation

| Supplied requirement | Evidence / status |
|---|---|
| Reviewed C08 decision | [CR-08 decision](../intent-and-change.md) records Option A and its authority; **independent review pending**, so reviewed-decision traceability is incomplete. |
| Before / after identity and bounded scope | Identities and scope above; [manifest](C09_RELEASE_MANIFEST.md). |
| Regression mapping and expected / actual tests | [C09 test plan](../05_verification_and_quality/C09_TEST_PLAN.md), acceptance mapping below and [execution log](../evidence-and-evolution.md). |
| Real integration and independent committed-state verification | Embedded HTTP and H2, followed by repository readback after the request; database-only test reads after `expireScreening` returns. This is transaction-independent readback, not a second-person execution. |
| Dependency, database, build, run and smoke instructions | [README clean-checkout procedure](../../README.md#c09-independent-clean-checkout-procedure-windows-powershell). |
| CI or executed local automation | No `.github/workflows` exists; local script execution is recorded in the evidence log. This is local evidence, not CI. |
| Independent clean checkout | **BLOCKED:** no second team member participated in this session. Next action: a different team member follows README, records their name, date, exact SHA, environment, commands, results and any failure, and supplies the record for inclusion. The uncommitted documentation must be shared or committed later before it can be checked out. |
| Manifest and release decision | [Manifest](C09_RELEASE_MANIFEST.md); HOLD is a current technical recommendation, **release owner not yet designated**. No owner approval is claimed. |

### C08 acceptance mapping

| Condition | Executed evidence / limit |
|---|---|
| AC-01: valid approval immediately before deadline | Pure policy checks deadline minus 1 ns; HTTP integration approves at 59 seconds for a 60-second timeout. Approval at exactly minus 1 ns through HTTP/database is not demonstrated. |
| AC-02 / AC-03: expiry at and after deadline, no resurrection | `approvalDeadlineBoundaryAndAvailability` checks 60/61 seconds and HTTP 409; terminal stale-decision regression checks later decisions. |
| AC-04: null deadline expires at observed time | Legacy service, H2 persistence and HTTP tests assert expiry, timestamp and repeated handling. |
| AC-05: release and exclusivity | H2 readback and HTTP availability assert release; existing terminal-release and conflict/race tests provide regression coverage. |
| AC-06: draft, cancellation, authority and valid approval | Existing `ReservationIntegrationTests` passed in the full suite. |

### Review and decision record to complete

- **Reviewer:** pending; a team member other than the implementer must inspect the C08 decision and C09 diff.
- **Challenge for review:** Is immediate expiry acceptable when a legacy row may be recent but its deadline is unknown? Review the alternative backfill and any trustworthy timestamp evidence.
- **Reviewer disposition, date and supporting comments:** pending. The challenge is a proposed review prompt, not evidence that a review occurred.
- **Release decision owner and dated disposition:** pending designation and human decision. Current **HOLD** is the technical status recorded here, not an attributed approval.
