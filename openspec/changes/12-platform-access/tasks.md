# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-12A — Store entitlement independently of provider activity and show both dimensions in authorized employee views. Owner BACKEND. Files `backend/platformaccess, db/migration/V011__access.sql`. Requires 03-authentication-and-rbac. Acceptance AT11. Tests and completion evidence. Compare explicit Active and Inactive with observed association and Unknown. Complexity M.
- [ ] 1.2 QA-12B — Execute the platform access checks and preserve redacted evidence in `docs/acceptance/evidence/12-platform-access/`. Owner QA. Requires BACKEND-12A. Acceptance AT11. Tests. Compare explicit Active and Inactive with observed association and Unknown. Complexity S.
