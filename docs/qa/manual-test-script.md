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
