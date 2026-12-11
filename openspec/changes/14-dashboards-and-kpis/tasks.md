# Tasks

## 1. Capability

- [ ] 1.1 BACKEND-14A — Build shared scoped projections over current population, dated activity and independently linked requests. Return constituent counts, unavailable reasons and coverage with metric values. Owner BACKEND. Files `backend/analytics`. Requires 07-compliance-engine, 09-notifications, 10-training-approval-workflow, 12-platform-access, 13-learning-paths. Acceptance AT07, AT13. Tests and completion evidence. Assert scope, date inclusion, no-activity denominator and BU/component reconciliation. Complexity M.
- [ ] 1.2 BACKEND-14C — Implement SQL and domain projections for request, activity, participation and hour metrics. Owner BACKEND. Files `backend/analytics/kpis, backend/src/test/java/analytics`. Requires BACKEND-14A. Acceptance AT07, AT13. Tests. Test explicit request links, missing hours and activity date rules. Complexity M.
- [ ] 1.3 BACKEND-14D — Expose authorized KPI filters and evidence-producing dashboard query. Owner BACKEND. Files `backend/analytics/web, backend/src/test/java/analytics`. Requires BACKEND-14C. Acceptance AT07, AT13. Tests. Compare team/company/BU results and authorization. Complexity M.

## 2. Integration verification

- [ ] 2.1 QA-14B — Execute the learning analytics checks and preserve redacted evidence in `docs/acceptance/evidence/14-dashboards-and-kpis/`. Owner QA. Requires BACKEND-14C, BACKEND-14D. Acceptance AT07, AT13. Tests. Assert scope, date inclusion, no-activity denominator and BU/component reconciliation. Complexity S.
