# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-15A — Install append-only events and provenance interfaces early. Implement scoped exports over domain read ports and link starting source rows and calculation constituents. Owner BACKEND. Files `backend/audit, backend/reports, db/migration/V013__audit.sql`. Requires 03-authentication-and-rbac. Acceptance AT14. Tests and completion evidence. Reconstruct field and KPI lineage and verify unauthorized export denial. Complexity M.
- [ ] 1.2 QA-15B — Execute the audit provenance checks and preserve redacted evidence in `docs/acceptance/evidence/15-reporting-and-audit/`. Owner QA. Requires BACKEND-15A. Acceptance AT14. Tests. Reconstruct field and KPI lineage and verify unauthorized export denial. Complexity S.
