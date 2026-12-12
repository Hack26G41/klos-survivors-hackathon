# Phase 3: new features

Branch `feat/phase-1-bugfixes`. Migration `V3__phase3.sql`. Phase 4 (assistant history and agentic UI) follows in `CHANGELOG-phase-4.md`.

## 3.1 Notifications and reminders
- **Bell** works for all four roles: unread count in the accessible name, mark one / mark all read (`POST /notifications/read-all`), each item links to its screen (`core/notice-link.ts`), email/Teams opt-out switch. New types: deadline approaching, certification expiring, approval waiting, request status change, new recommendation.
- **Scheduled reminders** (`ReminderService`, `ScheduledJobs`): a daily job scans AT_RISK obligations and expiring certifications; respects the configured reminder interval (`reminderDays`). In-app is always created; email (`klx.notify.mail-enabled`) and Teams (`KLX_TEAMS_WEBHOOK`) are optional. Every attempt per channel is stored in `reminder_log` (SENT, SKIPPED, OPTED_OUT, DUPLICATE, FAILED).
- **Bulk "Remind all overdue"** for Manager (own team) and Training (everyone): `POST /notifications/reminders/bulk` with `mode=PREVIEW` (recipients, who is skipped and why) then `SEND`; log at `GET /notifications/reminders/log`. Per-person **Nudge** button.
- **Opt-out** (`GET/PUT /notifications/preferences`) applies to email/Teams for non-mandatory messages only.

## 3.2 Employee
- **Calendar** page: month grid and agenda list of deadlines and certification expiries, ICS download, private subscribe link (create, rotate, revoke). The feed URL carries a 48-hex token and is the only unauthenticated endpoint added.
- **Start this course / Continue course** on obligation rows: opens the course link and enrols in the background.
- **My plan**: assignments, accepted recommendations (via their enrolment) and requested courses with status.

## 3.3 Manager
- **Team heatmap** (people x most common obligations): colour, symbol and text carry the status; filters in the URL; saved filters; "At risk this month" panel; row selection with bulk assign / bulk recommend; per-person nudge.
- **Delegate approvals**: date range and delegate (must hold the Manager role), max 90 days, no overlap, revoke; decisions made by a delegate are marked "on behalf of" and audited (`DELEGATION_CREATED`, `DELEGATION_REVOKED`).

## 3.4 Approvals
- Rejecting requires a reason (min 3 chars; `422 REASON_REQUIRED` with `fieldErrors.comment`); the requester sees it in the request detail and the notification.
- **SLA**: "waiting X days" column, ESCALATED badge after N days (Training edits N, default 3, 1-60). Escalation notifies the next approver role.
- **Bulk approve** for zero-cost requests at the user's stage; others are skipped and listed per item.
- **Comment thread** per request (all roles that can see it), with notifications and audit. New `RequestDetail` page.

## 3.5 Finance
- Budget vs approved spend vs forecast (pending) by business unit and cost centre for the reference year; budgets entered by Training (`PUT /budgets`); CSV export (UTF-8 BOM). Page for Finance and Training.

## 3.6 Training / admin
- **Trend**: daily `compliance_snapshot` (company, BU, team, manager); history backfilled at month-ends on first start; chart (with data table) and "Take a snapshot now". **What-if reference date**: read-only (`GET /compliance/what-if`).
- **Configuration safety**: "Review changes" shows a diff and the impact (people, obligations, transitions, examples) from `POST /configuration/preview`; the revision is saved only after "Confirm and save new revision".
- **Imports**: dry run (`POST /imports/dry-run`) runs the loader in a rolled-back transaction and reports read / would-load / would-reject with diagnostics. **IFCAM schedule**: enable, time of day, next run, last attempt, history with trigger (MANUAL / SCHEDULED).
- **Catalogue**: bulk Activate / Deactivate / Suspend / Unsuspend with per-item results and audit; `suspended` is now its own flag (backfilled from the old title prefix).

## Tests
- Backend: `IcsTest`, `TrendCountTest`, updated `AssistantRulesTest`; `./mvnw test` green.
- Frontend: `phase3.spec.ts` (notice links, grid selection, impact summary), i18n completeness (PT and FR for every new string); 67 specs green.
- `scripts/smoke.py` Phase 3 section (about 90 checks) on a fresh DB: 224 PASS, 0 FAIL, 5 NOT RUN (unchanged, environmental).
- Playwright `p3.py`: one flow per role (Employee plan/calendar/ICS/Start; Manager heatmap/selection/bulk dialog/remind preview; Training config review, ifcam schedule, catalogue bulk, trends, budget; Finance budget + CSV) plus axe in light and dark on the new pages. Regression scripts p1, p2, qa and run updated for the changed labels and green.

## Product-owner decisions and flags (safest option taken)
1. **Escalation only notifies** the next role; decision rights do not move.
2. **Opt-out** affects email/Teams of non-mandatory messages only; overdue reminders ignore it; in-app is always created.
3. **Email is off by default** (logged as SKIPPED); Teams webhook optional. No secrets in the repo.
4. **Delegation** uses real calendar dates, at most 90 days, delegate must be a manager.
5. **Config confirmation is enforced in the UI**; the API still accepts a direct PUT (the preview endpoint is separate).
6. Accepted recommendations show in My plan through their enrolment.
7. **Spend = approved, forecast = pending**, within the reference year.
8. **Snapshots**: month-end backfill on first start, then daily. The scheduler assumes a single instance.
9. **Suspended** is a separate flag, backfilled from the "[Offre suspendue]" title prefix.
10. No notification polling yet; the bell reloads on open and sign-in.
11. Bulk assign from the heatmap creates MANDATORY assignments.

## Advisor review (before commit) and fixes applied
- ICS feed now returns 404 when the employee is no longer active. Open: tokens are stored in plain text (the token is the credential, as with any calendar subscribe URL); hashing and expiry are a follow-up.
- Finance no longer sees other roles' decision notes or comments (minimal view preserved).
- Fixed a missing brace in request submission (null employee could roll back a submission).
- Bulk approve: paid requests are never treated as zero-cost; unexpected errors are reported per item.
- Index on `delegation(delegate_employee_id)`. Open: the delegation lookup still runs one query per request in list views; fine at demo scale, cache per call if the list grows.
- Open: delegation overlap is checked in code, not by a database constraint.
