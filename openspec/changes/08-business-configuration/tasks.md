# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-08A — Persist typed immutable config revisions and a compare-and-swap active pointer. Trigger dependent recalculation and expose the last coherent result revision while rebuilding. Owner BACKEND. Files `backend/configuration, db/migration/V006__configuration.sql`. Requires 03-authentication-and-rbac. Acceptance AT05. Tests and completion evidence. Round-trip changed and restored settings and compare reproducible snapshots and unchanged history. Complexity M.
- [ ] 1.2 QA-08B — Execute the business configuration checks and preserve redacted evidence in `docs/acceptance/evidence/08-business-configuration/`. Owner QA. Requires BACKEND-08A. Acceptance AT05. Tests. Round-trip changed and restored settings and compare reproducible snapshots and unchanged history. Complexity S.
