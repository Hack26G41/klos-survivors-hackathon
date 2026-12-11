# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-11A — Register evidence references, route paid requests through approval, validate with Training and link acyclic same-employee renewals. Supply as-of applicable certification versions to compliance. Owner BACKEND. Files `backend/certifications, db/migration/V009__certifications.sql`. Requires 10-training-approval-workflow. Acceptance AT08. Tests and completion evidence. Register, validate, expire and replace while retaining old obligation history. Complexity M.
- [ ] 1.2 QA-11B — Execute the certification management checks and preserve redacted evidence in `docs/acceptance/evidence/11-certifications/`. Owner QA. Requires BACKEND-11A. Acceptance AT08. Tests. Register, validate, expire and replace while retaining old obligation history. Complexity S.
