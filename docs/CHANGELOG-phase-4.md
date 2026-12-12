# Phase 4: assistant history panel and agentic UI

Branch `feat/phase-1-bugfixes`. Migration `V4__assistant.sql`. The assistant still answers only from the deterministic, role-scoped read tools (`ToolGateway`); nothing here lets it do more than the screens allow.

## 4.1 Layout and history
- **Two-pane page** (`pages/assistant.ts`) for Employee, Manager and Training. History panel groups Pinned / Today / Yesterday / Last 7 days / Older, with auto title, time and role badge. Rename, pin, delete (45 s Undo toast), search by title and content, "New conversation", collapsible; slide-over drawer at 900 px and below (Esc closes). DOM order is composer, messages, history, placed visually with CSS.
- **Composer**: auto-growing textarea, Enter sends, Shift+Enter newline, 2000-character counter, Stop while answering, focus returns to the composer.
- **Persistence** (`AssistantService`, `AssistantController`, `/api/v1/assistant/*`): conversations belong to one person and one role; another user, or the same user in another role, gets 404 and an `ASSISTANT_ACCESS_DENIED` audit event. The URL is `/{role}/assistant/{id}`; opening restores messages, blocks, evidence and tool traces.
- **Audit**: create, rename, delete, restore, clear all, retention change and apply, feedback, action propose/confirm/dismiss/fail. Delete and clear remove content and keep the audit event. Prompts are not written to the audit log.
- **Clear all history** on the page; retention (default 90 days, 7-3650, Training edits it) applied by the daily job.

## 4.2 Agentic feel
- **Live status** driven by SSE `phase` events (understand, permissions, lookup, reading, writing); orb and shimmer. With reduced motion the label is a static "Working..." and a screen-reader status announces each phase once.
- **Step cards** from `tool_start` / `tool_end` (icon, friendly name, running/done/failed, duration, records), keyboard-expandable. **Show work**: mode, period, tools, evidence count, links.
- **Streaming** with caret and Stop (client abort or `POST /messages/{id}/cancel`; partial text saved as CANCELLED). Inline retry on failure.
- **Rich answers**: stat tiles, tables with status badges, date pills, chips; Sources row; "Answered from data as of 2026-12-10".
- **Follow-ups** (at most 3, never the same as the question), starters grouped by topic, "What I can and can't do".
- **Action proposals** (`assistant_action`): request a course (first pending mandatory training, editable justification), remind overdue people (Manager team, Training everyone), open a filtered view. Preview, Confirm, Dismiss; nothing is written until Confirm, and Confirm calls the same `WorkflowController.create` / `ReminderController.bulk` paths (same validation, permission, audit). Confirm is one-shot.
- **Feedback** (thumbs with optional reason), copy, regenerate, edit-and-resend of the last question. **Refusals** are calm, make no tool call and offer two in-scope questions.
- **Slash commands** `/deadline`, `/missing`, `/team` (by role) and **@mention** for Manager and Training (new tool `get_person_compliance`; the person must be in the caller's scope, otherwise `ASSISTANT_MENTION_DENIED`).
- **Micro-interactions**: enter animations, smooth scroll with "Jump to latest", history skeleton, Ctrl/Cmd+K focuses the composer (global search elsewhere), Ctrl/Cmd+Shift+O new chat, Up arrow edits the last question. `aria-live="polite"` messages region.

## 4.3 Backend contract
- `POST /assistant/conversations/{id}/stream` emits `meta`, `phase`, `tool_start`, `tool_end`, `token`, `done`, `error`. Schemas are in `docs/architecture/openapi.json` (`AssistantStreamEvent`); all other endpoints and the new tool are documented there and in `mcp-tools.json`.
- Messages store role, text, structured `blocks`, tool traces, evidence ids, feedback and timestamps. Caps: 100 conversations per person and role, 200 messages per conversation.

## Tests
- Backend `AssistantBlocksTest` (8): blocks mirror tool data, unavailable tools add nothing, follow-up dedupe and cap, capabilities per role, every starter and refusal suggestion classifies in scope, slash commands.
- `scripts/smoke.py` Phase 4 section (about 45 checks on a fresh DB): isolation across users and roles, stream contract and order, refusal without tools, action preview/confirm/dismiss and double confirm, mention scope, retention validation, audit kept after delete, every figure equals the matching screen. Result: 280 pass, 0 fail, 5 not run (pre-existing).
- Frontend `core/assistant.spec.ts` (10): grouping, slash and mention helpers, incremental SSE parser. i18n spec covers the new strings (EN, FR, PT-PT).
- Browser (`p4`): 63 checks across the three roles in light and dark, reduced motion, narrow drawer, keyboard flow, Stop, and axe (no serious or critical).
- Also fixed: the notification badge text colour failed contrast in dark mode (now `--on-danger`). Component style budget raised to 10 kB for the assistant page.

## Product-owner decisions and flags
- **Finance has no assistant** (no tools or permissions for that role); "all four roles" is delivered for the three roles that have one. Finance gets 403 and no nav entry.
- **Token streaming** delivers the already-composed deterministic answer in word chunks. The optional Ollama phrasing is not token-streamed.
- **Retention** default 90 days; delete has a 45 s undo window and content is purged at 60 s. Audit events stay.
- **"Remind" actions** cover only overdue people; mentions only people in scope; tables show up to 8 rows with the true total.
- Legacy `/ai/*` endpoints are kept and share the history tables. The scheduler assumes a single instance.

## Cumulative decisions for the product owner (all phases)
- How AT_RISK counts toward compliance (Phase 1), SLA escalation days (default 3), reminder channels (in-app always; email and Teams opt-in, off by default), delegation limit (90 days), assistant retention (90 days), sign-in rate limit, and session expiry are all configurable or documented in the phase changelogs.

## Advisor review: changes made
- Model phrasing is skipped when an action is proposed, and any model text that claims something was sent, submitted or created is discarded in favour of the deterministic answer.
- At most 2 live streams per person and role (429 `TOO_MANY_STREAMS`); the worker queue is bounded (503 `ASSISTANT_BUSY`); pool shut down on exit; two simultaneous sends in one conversation return 409 `BUSY`.
- Confirm re-validates just before writing: an existing non-rejected request for the same course gives 409 `REQUEST_ALREADY_EXISTS`; "remind everyone" stores the previewed count and gives 409 `AUDIENCE_CHANGED` if the audience differs. Any unexpected error marks the action FAILED.
- Retention minimum raised to 7 days. `stop` only accepts pending answers.
- Open (not changed): regenerate or edit-and-resend deletes the old answer and its action cards (audit events remain); retention is global and also removes pinned conversations; `purgeDeleted` runs on list requests as well as the 60 s tick; an @mention always adds `get_person_compliance`.
