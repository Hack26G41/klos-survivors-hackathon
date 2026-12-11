# Tasks

## 1. Capability

- [ ] 1.1 FRONTEND-22A — Implement shell, lazy route boundaries, role guards and generated OpenAPI clients. Owner FRONTEND. Files `frontend/src/app`. Requires 09-notifications, 12-platform-access, 13-learning-paths, 14-dashboards-and-kpis, 20-ai-learning-assistant, 21-ai-executive-insights. Acceptance AT01, AT07, AT10, AT11, AT12, AT13, AT15, AT17. Tests and completion evidence. Run Angular unit tests and Playwright role journeys against the baseline clone. Complexity M.
- [ ] 1.2 FRONTEND-22C — Implement Employee workspace with catalogue, enrolment and certifications. Owner FRONTEND. Files `frontend/src/app/employee`. Requires FRONTEND-22A. Acceptance AT01, AT07, AT10, AT11, AT12, AT13, AT15, AT17. Tests. Run Employee journey and denied company drill-down. Complexity M.
- [ ] 1.3 FRONTEND-22D — Implement Manager and Finance queues and applicable workflow views. Owner FRONTEND. Files `frontend/src/app/manager, frontend/src/app/finance`. Requires FRONTEND-22A. Acceptance AT01, AT07, AT10, AT11, AT12, AT13, AT15, AT17. Tests. Verify direct-report and paid-only access journey. Complexity M.
- [ ] 1.4 FRONTEND-22E — Implement Training operations and role-aware AI assistant. Owner FRONTEND. Files `frontend/src/app/training, frontend/src/app/assistant`. Requires FRONTEND-22A. Acceptance AT01, AT07, AT10, AT11, AT12, AT13, AT15, AT17. Tests. Exercise imports, IFCAM, KPIs and evidence-backed assistant. Complexity M.

## 2. Integration verification

- [ ] 2.1 QA-22B — Execute the role aware workspace checks and preserve redacted evidence in `docs/acceptance/evidence/22-frontend-integration/`. Owner QA. Requires FRONTEND-22C, FRONTEND-22D, FRONTEND-22E. Acceptance AT01, AT07, AT10, AT11, AT12, AT13, AT15, AT17. Tests. Run Angular unit tests and Playwright role journeys against the baseline clone. Complexity S.
