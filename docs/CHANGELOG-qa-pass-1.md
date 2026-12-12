# QA pass 1 changelog

Fixes for the 20 items from the QA prompt. Every item has a test. Backend unit tests (`./mvnw test`), frontend unit tests (`npm test`, Vitest) and the API smoke (`scripts/smoke.py`, section "QA pass 1") cover them. The UI items were also checked in a real browser with Playwright.

Items **11, 14 and 15** involve a product decision. The safest option was implemented and is flagged below.

| # | What changed | Where | Test |
|---|---|---|---|
| 1 | "Overdue mandatory training" now routes to `get_team_non_compliant_employees`, which lists each person with their number of items, the earliest obligation and its deadline. The generic team summary is only used when nothing else matches. | `ai/Intent.java`, `ai/ToolGateway.java` | `AssistantRulesTest.item1_*`, smoke QA1 |
| 2 | Summaries use sentences and UI labels ("53 non-compliant and 1 at risk") instead of map text. | `ai/Text.java`, `ai/ToolGateway.java` | `AssistantRulesTest.item2_*`, smoke QA2 |
| 3 | The assistant and the dashboard use the same active-only population (`ScopeService.activeVisible`). | `domain/ScopeService.java`, `ai/ToolGateway.java`, `api/AnalyticsController.java` | smoke QA3 (assistant headcount and non-compliant count equal the dashboard) |
| 4 | "Missing mandatory trainings" gives the true total, the first five with deadline and status, and "and N more". | `ai/ToolGateway.java` | `AssistantRulesTest.item4_*`, smoke QA4 |
| 5 | Off-topic and out-of-scope questions are refused with a clear message, audited as `AI_REFUSED`, and no tool or model is called. Scope enforcement is unchanged. | `ai/Intent.java`, `ai/ChatService.java` | `AssistantRulesTest.item5_*`, smoke QA5 |
| 6 | Enter sends, Shift+Enter inserts a newline, Ctrl/Cmd+Enter sends. Ignored during IME composition. | `core/validators.ts` (`shouldSend`), `pages/assistant.ts` | `validators.spec.ts` (item 6), browser check |
| 7 | Inline per-field errors with `aria-invalid`. Submit is blocked until the form is valid. Request: exactly one of course or certification, justification, cost and hours numbers >= 0. Certification: all fields, expiry not before obtained. | `core/validators.ts`, `shared/request-dialog.ts`, `pages/employee.ts` | `validators.spec.ts` (item 7), browser check |
| 8 | Friendly text replaces raw codes (e.g. `VALIDATION_FAILED`). Server field errors are mapped onto the fields. The toast host is a popover, so it renders above modals. | `core/act.ts`, `core/validators.ts`, `ui/overlay.ts` | `validators.spec.ts` (item 8), browser check with a forced 422 inside a modal |
| 9 | Native date inputs replace the free-text date fields (certification form and analytics filter). | `ui/form-controls.ts`, `pages/employee.ts`, `pages/lists.ts` | browser check |
| 10 | Searchable course picker over the catalogue, excluding suspended and inactive courses. The form is prefilled (course, cost, hours) when opened from a catalogue row. A certification can be requested instead. | `shared/course-picker.ts`, `shared/request-dialog.ts`, `pages/catalogue.ts` | browser check |
| 11 (flag) | Titles starting with "[Offre suspendue]" are treated as suspended. The UI shows a "Suspended" badge and disables Enrol and Request. The server rejects enrol, request, assign, recommend and accept with 422 `COURSE_SUSPENDED`. | `domain/Model.java`, `api/LearningController.java`, `api/WorkflowController.java`, `pages/catalogue.ts` | `AssistantRulesTest.item11_*`, smoke QA11 |
| 12 | The actions column is sticky on the right, with tighter cell padding below 1280px, so Cost, Active and Actions stay reachable at 1100px. | `ui/overlay.ts` | browser check at 1100px |
| 13 | My team and the Recommend picker default to active employees. My team has a "Show inactive" toggle. | `pages/people.ts`, `pages/manager.ts` | smoke QA13, browser check (56, then 78) |
| 14 (flag) | `validationState` is kept. Certifications also carry `expired` and `validity` (EXPIRED or VALID), shown as a "Validity" badge. | `api/Views.java`, `pages/employee.ts` | smoke QA14 |
| 15 (flag) | The spec rules (FD 357.10 and 371) count at risk as compliant, so the numerators are unchanged. The metrics are renamed "compliant or at risk", with the split shown ("69 compliant + 8 at risk of 405"). The API exposes `rateBasis` and the at-risk parts. | `domain/KpiService.java`, `pages/lists.ts` | smoke QA15, browser check |
| 16 | Signed-in "/" redirects to the role home. Other unknown URLs show "Page not found" with a dashboard link. Signed-out users go to /login. | `app.routes.ts`, `core/guards.ts`, `pages/not-found.ts` | browser check |
| 17 | See "Item 17 investigation" below. | `security/AuthController.java`, `V2__session_rotation_grace.sql`, `core/auth.ts` | smoke QA17, `auth.spec.ts`, browser check |
| 18 | Path assignments show course titles instead of ids. | `api/AnalyticsController.java`, `pages/employee.ts` | browser check |
| 19 | Audit "When" shows date and time in the user's timezone, with the ISO value on hover. | `shared/grid.ts`, `core/validators.ts` | `validators.spec.ts` (item 19), browser check |
| 20 | A label explains the list: "Showing N of M obligations, those not yet completed", with a link to My training. | `api/AnalyticsController.java`, `pages/employee.ts` | smoke QA20, browser check |

## Item 17 investigation

- **Cause found.** Refresh tokens rotate on every use. A reload that interrupts an in-flight refresh, or two tabs refreshing together, presents the previous token again. That was treated as replay, so the whole session family was revoked. The next refresh then returned 401.
- **Logout.** No code path calls `/auth/logout` except the Sign out button. There is no `beforeunload` or error-handler logout.
- **Fix.** The server accepts the previous token for 30 seconds after rotation (`rotated_at`, migration V2). A replay after that window still revokes the family. The client serialises refresh across tabs with the Web Locks API and retries once on network or 5xx errors. Only a 401 ends the session.
- **Cookie.** HttpOnly, SameSite=Strict, path `/api/v1/auth` (checked in the smoke).
- **Product decision.** The 30-second window slightly widens the replay tolerance. The window is the constant `REFRESH_GRACE_SECONDS` (30) in `AuthController`. A token accepted inside it gets an access token only: no new cookie, no new window. Rotation is a compare-and-swap.

## Product decisions needed

- **11:** the suspended offers are `active=true` in the source data. Do you want them imported as inactive instead?
- **14:** should an expired certification also change its validation state, or is the separate validity badge enough?
- **15:** keep "at risk counts as compliant" (current, per spec) or exclude it from the rate?
