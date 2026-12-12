# Phase 2 changelog: improvements

Branch `feat/phase-1-bugfixes` (Phase 2 continues on the Phase 1 branch, as requested). Every item has tests.

- Backend: `./mvnw test` (adds `LoginThrottleTest` and `ClientAddressTest`).
- Frontend: `npm test` (Vitest, 60 tests; adds URL state, CSV, sort, session and Grid component tests).
- API: `scripts/smoke.py` on a fresh database (138 PASS, 0 FAIL, 5 NOT RUN, all five pre-existing).
- Browser: Playwright against the dev server, 79 checks, including axe-core (WCAG 2 A/AA, 2.1 AA, 2.2 AA tags) on 10 pages in light and dark.

## 2.1 Shareable views

Search, filters, sort, page and rows-per-page live in the URL query string on the catalogue, My team / Employees, compliance, assignments, approvals (including the tab) and audit pages. A reload, a pasted link and back/forward restore the view.

- `core/url-state.ts` (`UrlState`): each key is a signal the page binds to as before. Values equal to their default are left out, so a clean view has a clean URL. Malformed values (`page=-1`, `size=abc`) fall back to the default.
- Typing in a text filter replaces the history entry (no back-button spam). Any other change adds one.
- A filter change made by the user returns to page 0. A URL that says `page=3` is honoured.
- Global search deep links use the same keys (`/training/employees?q=Ana`, `/training/catalogue?q=Excel`).

## 2.2 Accessibility (WCAG 2.2 AA)

| Area | Change |
|---|---|
| Keyboard and focus | Dialogs use the native `<dialog>` (focus trap, Esc). Focus now returns to the element that opened it on every close path, which was not guaranteed before. Dialogs with a description link it with `aria-describedby`. |
| Contrast | An axe scan found real failures in the light theme (grey secondary text `--ink-3`, success, warning and danger badges, error text) and one in dark (white text on the danger button). Tokens were darkened (`--ink-3`, `--success`, `--warning`, `--danger`) and a new `--on-danger` was added. After the change axe reports no serious or critical violation on the 10 scanned pages in either theme. |
| Live regions | Toasts: `role=status`, and `role=alert` for errors. The assistant transcript is `role=log`. Page title changes are announced (Phase 1). The pager range is `aria-live=polite`. The search result count is announced. |
| Tables | Caption on every table, `scope=col` headers, `aria-sort` on sortable headers (`none` when unsorted), `aria-busy` while loading. |
| Motion | `prefers-reduced-motion` already collapsed animation and transitions; verified in the browser. The skeleton shimmer is covered by the same rule. |
| Shortcuts | Search button has an accessible name and `aria-keyshortcuts`. The shortcut is also reachable by button, so it is never the only way in. |

Not covered by an automated check and left for the manual script: screen reader announcement wording, and 200% zoom reflow on every page.

## 2.3 Loading, empty and error states

- First load shows a skeleton (page-level cards, and table rows inside tables). Later reloads keep the data and show the small spinner.
- A failed load shows the readable error with a "Try again" button that reruns only that query.
- Empty tables explain themselves. With active filters: "No results match your filters" and a Clear filters button. Without: a message and, where there is a sensible next step, an action ("Browse the catalogue" on My training, Requests and Recommendations; "New assignment" on Assignments).

## 2.4 Table tools (shared `app-grid`)

- **Sort** on every column (click cycles ascending, descending, off). Employees sorts on the server for the four fields the API allows, so the order covers every page; other columns are not sortable there. Other paged tables sort within the loaded page and say so ("Sorted within this page only"). Empty values sort last.
- **Show/hide columns**, remembered per table in `localStorage` (display preference only). The last visible column cannot be hidden.
- **Sticky header** inside a scrolling frame (not used at 800px and below, where rows become cards).
- **CSV export on every table.** Paged tables export every row of the current filtered view (up to 5,000), not just the page. Audit uses the server export. CSV cells are neutralised against spreadsheet formulas, same rule as the server reports.
- **Rows per page** (10, 25, 50, 100) on the paged lists, stored in the URL where the page uses URL state.

## 2.5 Global search (Ctrl/Cmd+K)

- A combobox dialog opened by Ctrl/Cmd+K or the Search button in the top bar. Arrow keys move, Enter opens, Esc closes and returns focus.
- Pages come from the role's navigation. Courses and people come from the new `GET /api/v1/search?q=` (minimum 2 characters, 6 per group).
- **Scope:** courses follow catalogue rules (only Training sees inactive ones). People are returned only to Manager and Training and only from `ScopeService.visible`, so a manager finds their own team only. Employee has no People group. Finance has no search. Verified in smoke (P2.5) and in the browser.

## 2.6 Session safety

- **Warning:** the server now returns `sessionExpiresAt`. Two minutes before the end a dialog counts down with "Stay signed in" and "Sign out". Dismissing it with Esc brings it back after 30 seconds. At zero the app signs out and the login page says why.
- **Stay signed in** calls `POST /auth/extend`: another 12 hours, never beyond 24 hours from when the session was opened. Audited as `SESSION_EXTEND`.
- **Rate limiting:** 5 failed sign-ins per login and address within 15 minutes return 429 `TOO_MANY_ATTEMPTS` with `Retry-After`, even if the right password is then used. A wider limit of 30 failures per address slows password spraying. A success clears the login's counter. Unit tested with a fake clock.
- **Audit:** every failed sign-in is recorded with outcome `DENIED` and a reason (`INVALID_CREDENTIALS`, `ROLE_NOT_ALLOWED`, `RATE_LIMITED`). Previously only some were.

## 2.7 Audit log

- Filters: actor (name, or the login tried for failed sign-ins), role, action, outcome and date range, all in the URL, with Clear filters. Role and action lists come from `GET /audit/facets`. A reversed date range is rejected on the form and by the server (400).
- Timestamps show date and time with seconds. The tooltip gives the exact UTC instant and the viewer's timezone and offset.
- Export: `GET /audit/export` produces the CSV from the same query as the list, so a filtered view and its export agree. The export is itself audited (`EXPORT_CREATED`). Training only.
- Wildcards typed in the actor filter match literally (escaped), so `%` does not mean "everything".
- Failed sign-ins have no signed-in actor, so the Actor column shows the login that was tried.

## Product-owner decisions (safest option taken, please confirm)

1. **Session length:** extension adds 12 hours, capped at 24 hours total. Pick other numbers if policy differs (`SESSION_MAX_HOURS`, `klx.security.refresh-ttl-hours`).
2. **Warning lead time** is 2 minutes (`core/session.ts`).
3. **Rate limit** is 5 failures per login and address per 15 minutes. It is in memory: a restart clears it and multiple backend instances would not share it. The address is the connection's peer, or, when that peer is a private or loopback address (the bundled nginx), the last `X-Forwarded-For` entry, which is the one the proxy appended. Entries a client supplies are ignored and a direct caller cannot spoof its address (unit tested). If your proxy is not on a private network, this needs a deliberate configuration.
4. **Sorting** on paged tables other than Employees is within the loaded page only, and says so. Making every sort server side needs a sort whitelist per endpoint.
5. **Manager and courses:** managers have no catalogue page, so a course found in the search opens Recommend.
6. **CSV export cap** is 5,000 rows in the browser and 50,000 on the audit server export.
7. **Colour change:** the light theme's secondary grey and status colours are slightly darker. This is the minimum needed for 4.5:1 and may differ from the brand sheet.
8. **Translations:** the new strings have French and Portuguese text that needs a native review, as in Phase 1.

## Known limits

- Playwright and axe cover 10 pages. Other pages share the same components but were not scanned individually.
- The session expiry test moves the expiry in the database; it did not wait the real 12 hours.
- Ollama-dependent assistant paths remain NOT RUN in this sandbox.

## Advisor review (second opinion) and what changed because of it

The review found defects that the tests had not. All of these are fixed and tested unless noted.

| Finding | Fix |
|---|---|
| Behind nginx every user had the proxy's address, so 30 bad logins from anyone could lock out everyone | Client address resolution (`ClientAddress`), see decision 3 |
| Switching role opened a session with a fresh start time, which restarted the 24 hour cap | The start time is carried across a role switch; checked against the database (23 hour old session stays capped at 24 hours) |
| A stale tab could sign out the others (another tab had extended the session, or the clocks differed) | At zero the tab asks the server first and signs out only if the session is really over |
| "Stay signed in" looped at the cap | The dialog now says the maximum has been reached and when sign-out happens |
| Rate-limited attempts could flood the audit log; huge logins | One RATE_LIMITED row per login and address per window; login over 254 characters is rejected; idle throttle entries are pruned |
| Audit loaded up to 100,000 rows per request and only sorted the visible page | Paged in SQL with an exact count and server-side sort on an allow-list (`at`, role, action, entity, id, outcome) |
| CSV timestamps had no time zone | Audit CSV writes ISO-8601 UTC |
| Palette showed nothing for a repeated search; search order varied; `-5` exported as text; toasts had nested live regions; URL state dropped unknown parameters and could overwrite typing | All fixed |

Not done, on purpose: the Employee lists, Import jobs, IFCAM change report and the Manager and Finance lists keep plain page state rather than URL state (the spec names catalogue, My team, compliance, assignments, approvals and audit); sort on those paged tables other than Employees and Audit remains within the loaded page and says so; `page` and `size` read from a URL are not clamped to the total.
