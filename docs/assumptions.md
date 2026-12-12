# Functional assumptions and import diagnostics

Required by FD 2.16 / AT16. Figures are from a clean load of the common participant fixture at reference date 2026-12-10.

## Import diagnostics

| Item | Result |
|---|---|
| Import jobs | 19 completed, 9,756 rows read and loaded, 0 rejected |
| `UNRESOLVED_IDENTITY` | 33 rows of the IFCAM activity extract match no HR identity. They are kept, with file and row, and excluded from personal figures |
| Re-running the import | adds no activity, hours or completions |

The live list, with source file and row, is on the Imports screen (Training role).

IFCAM synchronisation exceptions at the same date: 13 rows absent from HR (kept unchanged), 1 existing row with an unsupported business unit (structure and training codes kept), 1 new joiner with an unknown business unit (quarantined), 1 person without an available manager.

## Assumptions

- **Team targeting:** the HR `Team` field is the department dimension.
- **Undated progress:** provider records with progress but no completion date use the observed activity date as evidence date, and are reported as such.
- **Free courses:** enrolling in a free course assigns it straight away, with no approval, from the catalogue, the request form and the assistant. A course request with no cost is refused with "enrol directly". The imported catalogue is all 0 €, so a request becomes paid through the cost the employee declares (an exam, an external session), and only then goes through Manager, Training and Finance. Zero-cost requests already in the imported history keep their recorded decisions.
- **Approved requests:** the final approval of a course request creates a voluntary assignment. It never adds a compliance obligation. Certification requests create no course assignment.
- **Unknown business unit:** PIFOR eligibility cannot be established, so the person is Unresolved unless something else makes them Non-Compliant.
- **Hours:** only observed hours are summed. Missing hours stay missing, and estimates are never added.
- **Organiser outputs:** none were available. Figures are checked against `scripts/golden.py`, an independent recalculation, which proves consistency with our reading of the design, not agreement with the private expected outputs.
- **AI:** without a configured model the assistant answers deterministically from the same services as the screens.
- **Credentials:** demo passwords come from runtime configuration only.
- **Skills:** the HR data has no skill matrix. Skills come from the position and seniority (Senior: all of the position's skills, Experienced: the first half, Junior: none) and from completed courses, shown separately. The map is in `career/framework.json`; 119 active people have a job title outside it.
- **Train or hire:** defaults of 60% seniors, 80% of a position's skills to be ready for review and 10% juniors minimum; all three can be changed on the screen.
- **Repeating a training:** enrolling again in a completed course starts a new attempt; the earlier completion still counts for compliance. Re-enrolment cycles that make a completion expire are optional in the design and not implemented.
- **No manager on record:** a request from someone without an active manager skips the Manager stage and waits for Training.
