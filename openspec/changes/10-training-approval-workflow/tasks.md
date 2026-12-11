# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-10A — Replay role-only seed decisions in sequence. Lock the request record during decisions and enforce stage, latest delegated approver and paid condition. Link implementation evidence explicitly. Owner BACKEND. Files `backend/approvals, db/migration/V008__approvals.sql`. Requires 04-training-catalogue, 08-business-configuration. Acceptance AT09. Tests and completion evidence. Run paid and rejected workflows, wrong stage denial and unrelated evidence exclusion. Complexity M.
- [ ] 1.2 QA-10B — Execute the training approvals checks and preserve redacted evidence in `docs/acceptance/evidence/10-training-approval-workflow/`. Owner QA. Requires BACKEND-10A. Acceptance AT09. Tests. Run paid and rejected workflows, wrong stage denial and unrelated evidence exclusion. Complexity S.
