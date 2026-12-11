# Tasks

## 1. Capability

- [ ] 1.1 DATA-06A — Build a two-pass full projection from frozen baseline: identities and eligibility first, manager resolution and graph repair second. Normalize old schema then produce canonical field diffs. Owner DATA. Files `backend/ifcam, db/migration/V007__ifcam.sql`. Requires 02-database-and-data-ingestion, 08-business-configuration. Acceptance AT03. Tests and completion evidence. Golden byte contract, nine movements, original-row ordering and repeat synchronization. Complexity M.
- [ ] 1.2 DATA-06C — Normalize the previous schema and build 28-column CSV writer and field diff. Owner DATA. Files `backend/ifcam/export, backend/src/test/java/ifcam`. Requires DATA-06A. Acceptance AT03. Tests. Compare BOM, CRLF, quoting and normalized business values. Complexity M.
- [ ] 1.3 DATA-06D — Persist immutable projection and field provenance per stable run key. Owner DATA. Files `backend/ifcam/persistence, backend/src/test/java/ifcam`. Requires DATA-06C. Acceptance AT03. Tests. Repeat same baseline including all nine fixtures and compare export hashes. Complexity M.

## 2. Integration verification

- [ ] 2.1 QA-06B — Execute the ifcam directory checks and preserve redacted evidence in `docs/acceptance/evidence/06-ifcam-directory-automation/`. Owner QA. Requires DATA-06C, DATA-06D. Acceptance AT03. Tests. Golden byte contract, nine movements, original-row ordering and repeat synchronization. Complexity S.
