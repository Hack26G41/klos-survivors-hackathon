# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-07A — Resolve as-of evidence separately from report intervals, merge training obligations at person/course grain, and materialize revisioned snapshots with eligibility diagnostics and distinct rates. Owner BACKEND. Files `backend/compliance, db/migration/V010__compliance.sql`. Requires 05-training-assignments, 06-ifcam-directory-automation, 08-business-configuration, 11-certifications. Acceptance AT04. Tests and completion evidence. Boundary, earliest deadline, unknown BU, certification and weighted aggregation tests. Complexity M.
- [ ] 1.2 QA-07B — Execute the compliance calculation checks and preserve redacted evidence in `docs/acceptance/evidence/07-compliance-engine/`. Owner QA. Requires BACKEND-07A. Acceptance AT04. Tests. Boundary, earliest deadline, unknown BU, certification and weighted aggregation tests. Complexity S.
