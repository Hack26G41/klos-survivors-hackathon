# Assistant for every role (phase 1)

Migration `V6__assistant_phase1.sql` (more action kinds and statuses, `personal_reminder`). Every answer still comes from the same data and permissions as the screens, and nothing is written without Confirm.

## What changed
- **Roles.** Finance now has an assistant. Each role has its own tools, starters, capabilities and an opening "Today" briefing (`GET /assistant/briefing`).
- **Understanding.** English, French and Portuguese, typos and synonyms (`ai/Understand.java`, `ai/Lang.java`). The conversation remembers requests, courses, topic and business unit ("approve that one", "and for LCL?").
- **Scope.** Out-of-scope questions get a calm note, the caller's own view and an `AI_REFUSED` audit event. A question that belongs to another of the user's roles offers a confirmed role switch.
- **Actions** (`ai/Actions.java`): request, plan, renew and withdraw courses; personal reminders; approve, reject (reason asked) and batch-approve zero-cost requests; assign, remind, delegate; create a course; send a report. Cards are checked again at Confirm, stale ones answer 409 with a link, and settled ones show as resolved.
- **New endpoint.** `POST /training-requests/{id}/withdraw` (own pending request only, state `WITHDRAWN`, audited). Withdraw buttons on My requests and the request page.
- **Screen.** Markdown, money and hour formats, "Open course" links, `@` names with spaces, composer clears after sending, follow-up chips on answers that include data after a refusal.

## Choices made where the rules were ambiguous
- "Availability" means no mandatory deadline in the month; the data has no leave or calendar.
- "Forecast" is the yearly total of pending requests; there is no quarterly split.
- Personal reminders are dated against the reference date, like every deadline.
- Assignment through the assistant is "recommended" unless the question says mandatory and gives a date.
- A monthly compliance summary can be sent once; there is no recurring schedule.
- A person's name is recognised only when written in full (or picked with `@`).

## Partial or not done
- French and Portuguese: main sentences are translated; many secondary tool summaries are still partly English.
- "Ask Training to add a course" is not implemented; the closest matches are offered instead.
- "Request all" for a plan creates requests one by one. If one fails midway, the earlier ones stay and the card shows as failed.
- Model phrasing was not exercised (no Ollama in the build environment); only the deterministic path ran.
- Delegation could not be confirmed end to end: the demo data has one Manager per team scope.
- Delivery of a personal reminder by the scheduled job has no test.

## Noticed, not changed
- The request API takes the cost from the caller. All 386 imported courses cost 0 €, so assistant requests never reach the Finance stage, and a caller could declare any cost.
- The Portuguese text for "Enter a whole number from 7 to 3650." says 1 instead of 7.
- At 390 px the pages scroll sideways by about 140 px, apparently from the top bar (also on My requests).

## Tests
- Backend unit tests including `UnderstandTest`; frontend tests and build.
- `scripts/smoke.py` on a fresh database: 280 pass, 0 fail, 5 not run. Three expectations changed on purpose: out-of-scope answers now show the caller's own data, Finance has an assistant, and "missing" trainings means overdue or at risk (grouped). Start it at least 60 s after the server: the trend history is filled by a scheduled job.
- `scripts/assistant_suite.py` (needs a fresh database): 130 utterances, at least 30 per role, 181 checks. It checks tools and cards where stated, follow-ups and duplicate proposals on each turn, and audit events in total for the run rather than per turn.
- Browser checks: the four roles in light and dark, axe (WCAG 2.1 AA) with no violations on the screens visited.

## Follow-up: fixes, usage strip, improvements
- Fixes: tables and internal links render; compliance uses the dashboard totals; no-path, past reminder date, just-reminded, no-budget, no-sync and Finance refusal answers; FR/PT answers including tables; course comparison and course chooser.
- Usage strip under the message input. Cost needs `KLX_AI_PRICE_INPUT_PER_MTOK`, `KLX_AI_PRICE_OUTPUT_PER_MTOK` and `KLX_AI_EUR_RATE`; without them it shows "—".
- Improvements: follow-ups on the last answer, bulk approve/reject card, "My week", "Why?" on a status, only answerable suggestions, sortable result tables, collapsed long lists, clearer action cards, history closed on narrow screens.
- Migration `V8` adds two action kinds.
- End-to-end checks: `scripts/assistant_fixes.py` (fresh database, no model).
