# Manual test script

Demo password: `Demo!2026`. Employee `adriana.esteves.00279@example.invalid`, Manager `adriana.ramos.01875@example.invalid`, Training and Finance `pedro.almeida.luar.00030@example.invalid`. Reference date 2026-12-10.

## Phase 1: bug fixes

1. **Course form (Training > Catalogue > New course).** Click Save with everything empty. Expected: title, category and duration are highlighted with messages; no request in the network tab. Enter `nonsense` as URL: "valid web address" error. Fill all fields correctly: it saves.
2. **New assignment (Training > Assignments).** Click Assign empty: errors for course, date and target. Pick Business unit, select one chip: "This will reach N people". Pick a past date: "today or later". As Manager: only People is offered.
3. **IFCAM and Configuration.** IFCAM has a date picker. In Configuration enter -3 in a number field and set interval end before start: inline errors, nothing saved.
4. **Employee dashboard.** The cards (Compliant, At risk, Non-compliant) equal the counts in the list (use Show all). The nearest upcoming deadline is the first row. Try Enrol, Request and View course on rows. Open the assistant and ask "Am I compliant?": same numbers.
5. **Catalogue layout.** Resize to 1100px and 800px for Employee and Training. Actions stay reachable; at 800px rows become cards.
6. **Suspended and inactive.** A course titled "[Offre suspendue]…" shows a Suspended badge with Enrol and Request disabled. Direct API calls return 422 (see `scripts/smoke.py`).
7. **Language.** Use the language selector (EN, FR, PT). Nav, page titles, table headers, buttons and toasts change. The browser tab title changes with the page and the language. Open a modal, trigger a validation error, check the toast close button label.
8. **Role switch.** As Training use the role switcher to go to Finance: the nav, the role badge and the tab title all update.

## Phase 2: improvements

1. **Shareable views.** Catalogue: search `excel`, tick Free only, go to page 2. Copy the URL into a new tab: same view. Use Back and Forward: the previous states return. Change the search while on page 2: back to page 1. Repeat on My team (Manager), Compliance, Assignments, Approvals (History tab) and Audit.
2. **Keyboard and screen reader.** Tab through the catalogue: the focus ring is always visible. Open New course with Enter: Tab never leaves the dialog. Esc closes it and focus returns to the New course button. Turn on a screen reader: toasts and assistant replies are announced; table headers and the caption are read; sorted columns say ascending or descending.
3. **Themes and motion.** Switch light and dark: text, badges and error messages stay readable. Enable "Reduce motion" in the operating system: no shimmer or slide animation.
4. **Loading and errors.** In browser dev tools throttle the network: skeleton rows then data. Block `/api/v1/courses` (or stop the backend), reload: a readable error with "Try again". Restore the backend and click it: the list loads. Search for `zzzz`: "No results match your filters" with Clear filters. As Employee open Requests with no requests: "Start from the catalogue" link.
5. **Table tools.** Click a header: ascending, again: descending, again: off. On a paged table the note says sorting is within the page. On Employees, sort by Name and go to page 2: still ordered. Columns > hide Category; reload: still hidden. Export CSV: file has every filtered row, not only the page. Change Rows per page.
6. **Global search.** Press Ctrl+K (Cmd+K on Mac) anywhere. Type `audit` (page), `excel` (course), `ana` (person). Arrow keys and Enter open a result with the search applied. As Employee there is no People group. As Manager only your team appears. As Finance there are no course or people results.
7. **Session.** Sign in, then in the database set the session to end in 100 seconds (`update user_session set expires_at = now() + interval '100 seconds' where revoked_at is null`) and reload. The warning counts down. "Stay signed in" closes it and shows a toast; the session lasts longer. Let another one run to zero: you are on the login page with "Your session expired".
8. **Rate limiting.** On the login page enter a wrong password 6 times: the sixth says too many attempts. The right password for that login is also refused for 15 minutes. Another login still works.
9. **Audit.** As Training open Audit. Outcome Denied: failed sign-ins show the login tried. Filter by role and action, set From after To (inline error). Hover a time: the tooltip shows the UTC instant and your timezone. Export CSV: only the filtered rows; the export itself appears in the audit log.

## Phase 3: new features

1. **Bell.** As Employee open the bell: unread count, items link to the right screen, "Mark all as read" clears the count, the email/Teams switch persists after reload.
2. **Calendar and plan.** Employee > Calendar: deadlines in the month and agenda; Download .ics opens in a calendar app; create the subscription link, rotate it (old URL returns 404), revoke it. Employee > My plan shows assignments, enrolments and requests with status. On the dashboard click "Start this course" on an obligation: the course opens and the row becomes "Continue course".
3. **Heatmap.** Manager > Team heatmap: each cell has colour, symbol and text. Filter by status, save the filter, reload and reapply it. Select two people > Assign course... > confirm; check their assignments. Nudge one person.
4. **Remind all overdue.** Manager (or Training) > Remind all overdue...: preview lists recipients and "will be skipped"; Send; open the reminder log. Run it again: everyone is skipped as already reminded.
5. **Delegation.** Manager > Delegate approvals: choose another manager and dates (past start and >90 days are refused). As the delegate, open the first manager's request: it says "on behalf of"; approve it; check Audit.
6. **Approvals.** Reject without a reason: inline error. Reject with a reason: the requester sees it in Requests > Details. Post a comment on a request. Training > Approvals > SLA: set 1 day; old requests show ESCALATED. Select zero-cost requests > Approve selected.
7. **Budget.** Training > Budget > Edit budgets; Finance > Budget shows budget, spent, forecast and used %. Export CSV opens in Excel with accents intact.
8. **Trend and what-if.** Training > Trend: chart and table; Take a snapshot now adds a point. Configuration > "What if the reference date were..." shows counts without saving.
9. **Configuration safety.** Change a threshold, Review changes: diff and impact appear, nothing saved; Cancel leaves the revision unchanged; Confirm and save creates a new revision.
10. **Import dry run.** Imports > Preview (dry run) with a file: loaded/rejected counts and diagnostics; the database is unchanged (re-run and compare).
11. **IFCAM schedule.** Enable, set a time two minutes ahead, wait: a SCHEDULED run appears in history and Next run moves to tomorrow.
12. **Catalogue bulk.** Training > Catalogue: select courses > Suspend: Enrol/Request are disabled for them; Unsuspend; Deactivate / Activate. Suspended and Active are separate columns.

## Phase 4: assistant

1. **Layout.** Open Assistant as Employee, Manager and Training: empty state with starters grouped by topic and "What I can and can't do". Finance has its own Assistant (see the Phase 1 assistant section below).
2. **Ask and watch.** Click a starter. A status line with honest phase labels, tool step cards (name, duration, records), streamed text with a caret, then a table or tiles, Sources, "Answered from data as of 2026-12-10". Expand "Show work". The URL becomes `/employee/assistant/{id}`; reload restores the conversation.
3. **Stop and retry.** Ask something and press Stop: the partial answer is kept as stopped. Regenerate, then edit-and-resend (or press Up in the empty composer).
4. **History.** Rename, pin, search by a word from an answer, delete and click Undo within 45 s. Clear all history (confirm): panel empties; Audit still shows the events.
5. **Isolation.** Copy a conversation URL and open it as a different user or in another role: not found.
6. **Actions.** Ask "Which mandatory trainings am I missing?" as Employee: Preview then Confirm on the proposed request creates a normal request (visible in Requests). As Manager, Preview "Remind people" lists recipients; Dismiss changes nothing.
7. **Refusal.** Ask "What is the weather today?": calm refusal and two in-scope suggestions, no tool steps.
8. **Shortcuts.** `/` shows commands, `@` picks a person (Manager, Training); Ctrl/Cmd+K focuses the composer, Ctrl/Cmd+Shift+O starts a new chat, Shift+Enter adds a line.
9. **Accessibility.** With "reduce motion" on, the status reads "Working...". Tab order: composer, messages, history. At 420 px History opens as a drawer; Esc closes it.
10. **Retention.** As Training set retention to 3: inline error (minimum 7); set 30: saved and audited.

## Assistant for every role

Start on a fresh database. Password `Demo!2026`, reference date 2026-12-10.

1. **Opening briefing.** Open Assistant as each of the four roles: a "Today" section lists what needs attention, and clicking an item asks the matching question.
2. **Employee requests.** "Can I enrol in Python?" offers a course picker. Confirm one with a justification: the answer gives the request number, a link and the next approver. Ask again: no second card appears. "cancel R101" (your number) offers a withdrawal; confirm it, then check My requests.
3. **Withdraw on screen.** Employee > Requests: a pending request has Withdraw, which asks for confirmation.
4. **Stale card.** Get a withdraw card, withdraw the request from Requests, then press Confirm on the card: it says the request changed and links to it.
5. **Employee extras.** "remind me 10 days before my next deadline", "my certifications" (renewal offer), "I want to move into project management" (plan with Request all), "compare Python and Java".
6. **Scope.** As Employee ask "show Adriana Ramos' training": it says it can only show your own data, then shows it. Audit, outcome Denied, has the refusal.
7. **Role switch.** As a manager ask "show my training": a Switch card appears; confirm it and a new conversation starts in the other role.
8. **Manager.** "what's waiting for my approval?", then "approve that one" (it asks which), "approve R102", "reject R103" (it asks for a reason; type it). "approve all free requests", "assign Python to my team", "remind my team", "who is available in January?". Nothing changes before Confirm.
9. **Training.** "Which business units have the lowest compliance?", "compliance by course" then "and for LCL?", "what changes if the reference date moves to 2027-01-15?", "remind everyone in LCL who is overdue", "add course" with all fields, "who approved R055?".
10. **Finance.** "what's the budget status?" says no budget is defined for 2026 until one is entered. "spend by provider", "spend by business unit", "any cost anomalies?", "approve the first".
11. **Languages.** Ask in French and Portuguese, and with typos ("shwo my requets").
12. **Mentions.** As Manager type "show @Adriana Est" and press Enter: the person is picked, nothing is sent. Press Enter again to send. The box is empty afterwards.
