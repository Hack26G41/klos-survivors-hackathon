# Execution report (AT01-AT17)

Run on synthetic data in a Linux sandbox against a freshly imported database. Evidence: [`evidence/smoke-report.md`](evidence/smoke-report.md) (71 PASS, 0 FAIL, 5 NOT RUN), backend unit tests (12 PASS), and a manual Chromium pass over all 28 role pages plus the paid-request approval chain through the UI.

Most smoke checks assert contract and shape, not computed values; a PASS does not verify figures.

Status vocabulary: **PASS (API)** means every check the smoke script makes for that case passed, not that the full source scenario was exercised through the UI. **PARTIAL** means some of the scenario was not exercised. **NOT RUN** means nothing meaningful was run. No organizer golden outputs exist, so no case claims a match to expected figures.

| Case | Status | What was exercised | What was not |
|---|---|---|---|
| AT01 assignments, recommendations, self-enrolment | PASS (API) | Bulk mandatory assignment, no duplicate on repeat, target-date rule, manager scope, recommendation, self-enrolment | Employee *accepting* a recommendation via the API smoke (done in UI code path only); notification content per recipient |
| AT02 import idempotency | PASS (API) | 19 adapters, 0 rejected rows, second run replayed with no new rows | Per-row provenance inspection; observed-hours display per provider |
| AT03 IFCAM synchronization | PARTIAL | Counts, idempotent repeat, 28-column `;` CSV with BOM, comma Change Report | Comparison with an organizer baseline; every FD edge rule (see exceptions list in the run) |
| AT04 compliance and statuses | PARTIAL | KPI numerators and denominators, boundary unit tests | Advancing the reference date on an isolated copy |
| AT05 configuration | PASS (API) | New revision, stale-revision rejection, reload, restore, field validation | Visual reload in a fresh browser session |
| AT06 movements and events | PARTIAL | 9 baseline movements applied; replay adds nothing | New post-initialization events per role and their notifications |
| AT07 dashboards and reminders | PASS (API) | Three dashboards, manager reminder, repeat handling | Whether a repeat is suppressed vs reported: smoke accepts either |
| AT08 certifications | PARTIAL | Register, validate, permission, date validation, linked renewal | Expiry warning and expiry as time advances; paid certification request |
| AT09 approval chain | PASS (API, and UI) | Order enforcement, three approvals, free request skips Finance, rejection, terminal refusal, notifications | Rejection at each stage |
| AT10 catalogue | PASS (API) | Create, edit with If-Match, stale version, search, deactivate, permission | Pending mandatory obligation surviving deactivation |
| AT11 platform access | PASS (API) | Employee and Training views | UNKNOWN-state edge cases beyond the data |
| AT12 assistant | PARTIAL | Deterministic answers for Employee and Manager, scope, override prompt, cross-role execution 404 | **Real Ollama model**, source-row injection, Training questions, the full mandatory question list of FD 2.12 |
| AT13 analytics | PARTIAL | BU filter, manager scope, employee denied | Company, internal/external and employee filters; model-assisted analytics |
| AT14 audit and exports | PASS (API) | Audit read, denial, learning and compliance CSV, manager export smaller than Training's | Formula-injection spot check in a spreadsheet; manager audit history view |
| AT15 authorization | PASS (API) | 401/403/404 behavior, role not held, MCP tools filtered by role | Direct data access beyond API, AI exfiltration attempts with a real model |
| AT16 run instructions and demo | NOT RUN | README steps work in this sandbox | Clean machine or VM, Docker build, Compose, Azure |
| AT17 learning paths | PARTIAL | Progress from mandatory modules with evidence | Zero-module path, duplicate completion evidence |

## Known gaps worth knowing before a demo

- Compliance rates are very low (4.18 % of employees) because most PIFOR deadlines in the data are in the past. This follows the written formulas but has not been compared with an expected figure.
- Frontend screens use English strings only; the assistant is deterministic unless Ollama is reachable.
- Agent execution checkpoints, a separate MCP process with delegation tokens, pgvector retrieval and Kubernetes/Azure delivery are not built (see ADR-006 to ADR-011).
