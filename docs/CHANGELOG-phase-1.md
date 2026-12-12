# Phase 1 changelog: bug fixes

Branch `feat/phase-1-bugfixes` (from `fix/qa-pass-1`). Every item has tests. Backend: `./mvnw test`. Frontend: `npm test` (Vitest, 42 tests). API: `scripts/smoke.py` (105 PASS, 0 FAIL, 5 NOT RUN, all five pre-existing). Browser: Playwright runs against the dev server, covering every UI item below.

## 1.1 Form validation

All forms use the same pattern as "Request training": inline error per field, `aria-invalid`, no request sent while invalid, a readable toast on server errors, and server field errors mapped back onto the fields.

| Item | What changed | Where |
|---|---|---|
| 1.1a | Catalogue "New course" and "Edit" validate title, provider, category, duration >= 0, cost >= 0 and URL format. The fields are highlighted. The URL stays optional. | `core/validators.ts` (`validateCourse`), `pages/catalogue.ts` |
| 1.1b | "New assignment" (Manager and Training) has a searchable course picker (active courses only) and a date input (required for Mandatory, today or later). A typed target picker replaces the free-text box: Training chooses People, Business unit, Team or Role, then searches and selects chips; Managers see People only. A live count shows how many people are reached and how many will be skipped as duplicates. Field errors appear inline instead of only "Course not found". | `shared/target-picker.ts`, `pages/people.ts`, `validateAssignment`; backend `POST /assignments/preview`, `GET /assignments/target-values` |
| 1.1c | IFCAM sync uses a date input and validates it inline. An invalid date no longer reaches the server. | `pages/training.ts`, `validateIfcamDate` |
| 1.1d | Configuration: date inputs, numbers >= 0 (short-course threshold > 0), interval end not before start, valid optional emails, inline errors, server errors mapped to fields. | `pages/training.ts`, `validateConfig` |
| 1.1e | Other forms checked: Login (required fields), Reports and Analytics date ranges (From not after To), Recommend (course picker instead of comma-separated ids, at least one person and one course), Imports (hint explains why Upload is disabled). The approval comment is optional by design; a required reason on reject is item 3.4. | `pages/login.ts`, `pages/training.ts`, `pages/lists.ts`, `pages/manager.ts` |

The `ui-select` kit control now puts `aria-label` on the inner `<select>`, so a select with no visible label (role switcher, language) has an accessible name.

## 1.2 Employee dashboard list

- **Cause:** the list only showed unfinished obligations that had a deadline, capped at 8. The note then wrongly said the rest were "completed or have no open deadline".
- **Now:** the list contains every non-compliant and at-risk obligation, plus any other unfinished one with a deadline. Order: the nearest upcoming deadline is pinned first, then non-compliant (oldest deadline first), then at risk, then the rest. It is paged (10 per page) with a "Show all N" toggle.
- **Actions per row:** Enrol (free, orderable), Request (paid, orderable), View course (suspended or inactive, links to the catalogue), or View (certifications).
- **Copy:** states the rule and how many are completed. It no longer claims things the data does not show.
- **Where:** `AnalyticsController.dashboard`, `pages/employee.ts`.
- **Test:** smoke P1.2 asserts the list holds exactly the non-compliant and at-risk counts of the cards, the totals are consistent, paging works, the nearest deadline is pinned, the order is by urgency, and the assistant's number agrees with the card.

## 1.3 Catalogue layout

- The sticky Actions column is kept, with tighter padding between 801 and 1280px.
- At 800px and below every table becomes a card list with labelled values, so no column is hidden. This applies to all tables.
- Verified at 1100px and 800px for Employee and Training: Actions are reachable and the page has no horizontal overflow.
- **Where:** `ui/overlay.ts` (`ui-table`).

## 1.4 Server enforcement

Enrolment, requests, assignments, recommendations and recommendation acceptance reject suspended courses (`COURSE_SUSPENDED`) and inactive courses (`COURSE_INACTIVE`) with HTTP 422 and a readable `detail`. This was already in place from QA pass 1 and is now covered for inactive courses too.
- **Tests:** smoke P1.4.

## 1.5 i18n and polish

- **One i18n layer, three languages (EN, FR, PT), with a language selector in the top bar.** The default is the browser language (`fr*` gives FR, `pt*` gives PT, anything else gives EN). The choice is remembered. `<html lang>` follows it.
- **Cause of the Portuguese aria-label:** the kit translated its own components but the app text was hard-coded English, so a Portuguese browser got a mixed UI. App text now goes through the same layer.
- **How:** gettext-style catalogues (`i18n/msg.pt-PT.json`, `i18n/msg.fr.json`) keyed by the English source text, with English fallback. Use `tx('...')` or `{{ '...' | tx }}`, and `{placeholders}` for values. Shared components (page header, table, fields, modals, toasts, KPIs, badges) translate automatically. The kit dictionary has a French file and falls back to English key by key.
- **Per-page document title** ("Catalogue - KLX Learning Hub"): updated on every route change and in the active language, and announced through a polite live region. The kit's theme service used to overwrite the title, so that line was removed.
- **Role switcher:** the title, nav and role badge update on switch (checked Training to Finance).
- **Tests:** `i18n.spec.ts` fails the build if any marked string lacks a PT or FR translation or loses a placeholder. `i18n-service.spec.ts` covers fallback and language detection.

## Decisions and open points for the product owner

1. **Target date "today or later"** uses the user's real calendar date, not the business reference date (2026-12-10 in the demo data). Should it use the reference date? The server does not enforce this either way.
2. **Assignment targets:** the "Team" group maps to the department field (`DEPARTMENT`), as the server already did. Group targets reach active employees only.
3. **Dashboard list:** unfinished obligations with a deadline but not yet at risk are also listed, after at-risk ones. "At risk counts as compliant" in rates is unchanged (see the QA pass 1 flags).
4. **Translations:** PT and FR were written by the implementation team and should be reviewed by native speakers. Server messages and the assistant's answers are still English; they come from the API and are not part of this layer yet. Some long help texts and a few dynamic strings are not translated (they fall back to English); the spec only blocks a missing translation for strings marked with `tx`.
5. **Course picker** searches the first 15 matches; very broad terms need a longer search.
