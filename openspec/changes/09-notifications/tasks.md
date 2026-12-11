# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-09A — Consume committed domain events with stable recipient/event keys and distinguish initialization from actual transitions. Keep read state and message history. Owner BACKEND. Files `backend/notifications, db/migration/V014__notifications.sql`. Requires 05-training-assignments, 07-compliance-engine, 10-training-approval-workflow, 11-certifications, 15-reporting-and-audit. Acceptance AT06. Tests and completion evidence. Verify baseline suppression, dedupe, current approval stage and direct-report reminders. Complexity M.
- [ ] 1.2 QA-09B — Execute the in app notifications checks and preserve redacted evidence in `docs/acceptance/evidence/09-notifications/`. Owner QA. Requires BACKEND-09A. Acceptance AT06. Tests. Verify baseline suppression, dedupe, current approval stage and direct-report reminders. Complexity S.
