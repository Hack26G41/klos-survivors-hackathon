# Tasks

## 1. Capability

- [ ] 1.1 DATA-02A — Define adapter contracts, staging, provenance tables and transaction boundaries. Owner DATA. Files `backend/imports, backend/organization, db/migration/V002__imports.sql`. Requires 01-bootstrap-platform. Acceptance AT02. Tests and completion evidence. Verify initial migrations and stage provenance keys on an empty test database. Complexity M.
- [ ] 1.2 DATA-02C — Build source-specific CSV/XLSX adapters with file, staging, parsing and validation pipeline. Owner DATA. Files `backend/imports/adapters, backend/src/test/java/imports`. Requires DATA-02A. Acceptance AT02. Tests. Profile-matched counts and raw field provenance. Complexity M.
- [ ] 1.3 DATA-02D — Implement current HR, history and movement alias reconciliation with diagnostics. Owner DATA. Files `backend/organization/identity, backend/src/test/java/organization`. Requires DATA-02C. Acceptance AT02. Tests. Alias conflict, name-only and duplicate movement cases. Complexity M.
- [ ] 1.4 DATA-02E — Promote complementary fixtures in FK order and validate replay. Owner DATA. Files `backend/imports/fixtures, backend/src/test/java/imports`. Requires DATA-02D. Acceptance AT02. Tests. Import all twenty files and assert second-run and historical notification behavior. Complexity M.

## 2. Integration verification

- [ ] 2.1 QA-02B — Execute the source ingestion checks and preserve redacted evidence in `docs/acceptance/evidence/02-database-and-data-ingestion/`. Owner QA. Requires DATA-02C, DATA-02D, DATA-02E. Acceptance AT02. Tests. Import the pack twice, preserve genuine attempts, and compare totals, nulls and unresolved diagnostics. Complexity S.
