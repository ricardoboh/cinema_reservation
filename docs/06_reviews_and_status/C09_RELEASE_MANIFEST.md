# C09 candidate manifest

- Status: **HOLD**, technical recommendation; release decision owner **not yet designated**, so no owner approval is claimed. No release or tag created.
- Tested revision: `0ae7a691e93f7c31d362c648745a95d59e770cb0`; working branch `docs/swi-final-completion`.
- C09 implementation: `281529ecca0e6b2570cbc85c17857722b06e1fb4`; C08 merged baseline: `41762339a53eaca5e41e75814e172a4502f0cc7f`.
- Local generated artifact: `backend/target/cinema-reservation-0.0.1-SNAPSHOT.jar`, SHA-256 `a2269e278af413ca68d5709b8dfdfdc9828ff3e5ee185ae6201b1d5bfe337014`. Ignored build output, not a published release.
- Scope: fail closed on legacy pending rows with missing deadlines; no schema, API or configuration change.
- Verification: local backend 87/87 and frontend build and lint passed; details in [evidence](../evidence-and-evolution.md). Results apply to code at the tested revision before documentation-only working changes.
- Outstanding: independent review, independent clean-checkout reproduction and any required CI evidence. No CI workflow/run was found. Actual upgrade of an old file-backed database is unverified.
- Rollback: reverting the implementation restores the prior null-deadline reconciliation failure; already expired data is not automatically restored.

## Runtime, dependencies and schema

- Backend: JDK 21+ (build targets 21); Spring Boot 4.1.1, Spring Data JPA/JDBC, H2 runtime and springdoc 3.1.0; exact dependency declarations and managed versions are in `backend/pom.xml`. Maven Wrapper 3.9.16 resolves the build.
- Frontend: Node 22.12+ and npm; React, Vite, TypeScript and oxlint versions resolved by `frontend/package-lock.json`. The frontend build is a separate generated `frontend/dist` artifact, not identified here as a published release.
- Database: H2; default `jdbc:h2:file:./data/cinema-reservation` relative to the backend working directory, Hibernate `ddl-auto: update`, no numbered migration or schema version. `reservation.approval_deadline` is nullable; C09 adds no schema change. Tests use `jdbc:h2:mem:cinema-test` with `create-drop`; dev uses disposable `jdbc:h2:mem:cinema-dev` with `create-drop` and fixtures. An actual old database upgrade was not executed.
- Nonsecret defaults: default H2 username `sa`, empty password; `demo.approval-timeout=PT60S`; default profile sweep `demo.expiration-sweep-ms=3600000`, dev sweep `1000`. The demo API uses `X-User-Id` and is not production authentication.
- Rollback does not restore expired reservations or their former holds. Preserve a database backup before any real upgrade or rollback and assess intervening allocations; a code revert alone is not data recovery.
