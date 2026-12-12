# Career paths, skills map, onboarding and course drafts

Four features built on one shared map: **job position → seniority → skills → courses** (`backend/src/main/resources/career/framework.json`).

## The skills map
- 19 positions in 6 families (Engineering, Data, Quality, Business, Operations, Leadership) cover 1,127 of the 1,246 active people through their HR job title. The 119 others (HR, finance, sourcing, no job title) are listed as not mapped.
- 24 skills. Courses are linked to a skill by title keywords, plus links Training adds and published drafts (`skill_course_link`).
- **The HR data has no skill matrix**, so a person's skills come from two sources, always shown apart: what their position and seniority imply (Senior: all of the position's skills; Experienced: the first half, listed by importance; Junior: none), and courses they completed.

## Career path (Employee)
- New **Career path** page: current position (from the HR job title, can be changed) → target position (usual next steps first). The plan shows each skill as from your role, from training or to learn, and one course for each skill still to learn; skills no course covers are flagged.
- **Start this path** saves the plan as a personal learning path (6-month target) and enrols the person in its free courses. Starting again changes nothing.
- Assistant: "I want to become a tech lead" answers with the plan and a **Start my path** card.
- A Manager or Training can read a person's plan in their scope (`GET /career/plan?employeeId=`).

## Skills and workforce (Training; Team skills for a Manager)
- Seniority mix, people **ready for a senior review** (non-seniors with at least 80% of their position's skills) and **close to ready** (at least 60%, so at least one skill backed by training), per family and position.
- A signal per group: seniors short of the target are covered first from people ready for review, then people close to ready, then hiring; a group at or above target with too few juniors is told to hire juniors. Target senior share (60%), readiness (80%) and minimum juniors (10%) can be changed on the screen.
- Skill coverage: people whose position needs each skill, how many have it, and catalogue courses for it. Skills with no course come first.
- On the fixture: 66% seniors and 5% juniors overall. Most families are senior-heavy and need juniors; Business is 25 seniors short. Mainframe (48 people) and mentoring (103 people) have no catalogue course.
- Assistant: "should we hire seniors or train people?" answers from the same numbers.

## Onboarding (Training, Manager)
- New **Onboarding** page lists people who joined in the last 90 days (186 on the fixture) and whether they have an onboarding path.
- Paths are built from the map: the same company basics for everyone (Crédit Agricole group, cybersecurity basics, GDPR, ethics, LinkedIn Learning welcome), then one starter course for each of the position's first three skills.
- **Assign** gives each newcomer their position's path with a target 60 days after their start (at least two weeks ahead) and notifies them. A Manager can assign only their own newcomers.
- Assistant: "onboard my new joiners" gives a card to assign them.

## Course drafts for uncovered skills (Training)
- **Draft a course** (Skills screen or the assistant: "draft a training for mainframe") first checks the catalogue; if courses exist it lists them instead. Otherwise it saves a draft: title, outline, duration, linked skill. Drafts are inactive, so nobody sees them.
- Training publishes or rejects (a reason is required) from the Skills screen and can edit it in the catalogue first. A published draft covers the skill.
- Drafts come from the framework's outline for the skill, or a generic outline. No language model is used, so the outline is the same every time.

## Also in this branch
- **My training** lists enrolled and assigned courses at once (also shipped on `wip/assistant-phase1-fixes`).

## Fixes after testing on Azure
- **Status colours:** 21 kinds of badge had no colour (new tables passed words instead of status codes, and some codes had no colour). All status codes now have one, including approval stages, SLA, budget, audit and the workforce signals; the calendar shows a coloured status instead of "Status: AT_RISK". Checked on every page for every role: the only grey badge left is "Unknown" platform access, which means no data.
- **Enrolling again in a completed course:** allowed, as the design keeps every legitimate attempt (FD 3.3) and counts all historical completions for compliance (FD 3.6). The catalogue says **Enrol again** with the completion date; My training lists the new attempt as not started, with the earlier completion beside it. A mandatory row and a voluntary new attempt at the same course are both listed. Compliance is unchanged.
- **Requests from someone with no active manager** (the demo manager has none in the HR data) waited at the Manager stage where nobody could decide them. They now go to Training, which is notified; this also unblocks 8 seeded requests.

## Tests
- `CareerServiceTest` (8): the framework loads, seniority implies skills, positions and skills are found in questions, the signal rule, assumptions validation, parser routing.
- `scripts/career_check.py` (55 checks, fresh database): seniority counts per family and newcomers recomputed from the raw HR file with `scripts/golden.py`; plan, start and repeat; onboarding scope, idempotency and notification; draft, publish and reject; access for every role; assistant questions in English and French; compliance and KPIs unchanged.

## Decisions for the product owner
- The skills map and the seniority rule are assumptions written in `framework.json` and shown on the screens; they are not organiser data.
- "Ready for review" prepares a conversation; nothing promotes anyone.
- Onboarding uses learning paths, so it does not change compliance. Mandatory PIFOR obligations still come from the rules.
