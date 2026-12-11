# Mandatory acceptance catalogue

Source clauses are transcribed from the supplied Functional Design V4.0. All cases remain pending execution. Supplemental evidence and automation describe how to verify the same outcomes.

## AT01

- Source **§2.1** and its shared §3–4 rules.
- Actor **Training, Manager, Employee**.
- Dataset **HR, catalogue, assignments**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** three active direct reports, an active free course and an optional recommendation, with Training and Manager sessions.
- **When** Training makes a bulk mandatory assignment with a target date; the Manager recommends a course and assigns a mandatory course to a direct report; an Employee accepts a recommendation and self-enrols in the free course.
- **Then / expected result** create one dated mandatory obligation per selected person/course and the appropriate notifications; preserve history; recommendations, accepted recommendations and voluntary enrolment stay visible without increasing the compliance denominator; permit accepting one or all recommendations.
- Evidence. Dated obligations and denominator before/after, notifications and history.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT02

- Source **§2.2** and its shared §3–4 rules.
- Actor **Training**.
- Dataset **Three provider CSVs, HR, contract history and movements**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** the three supplied provider CSVs, their original headers and periods, and a clean import state.
- **When** all files are imported twice and their activity, completion and observed hours are displayed.
- **Then / expected result** the second import adds no duplicate activity or counts; retain genuine attempts and source row provenance; IFCAM completion requires first-completion evidence and minutes become hours; LinkedIn uses its completion evidence and viewed hours; Pluralsight normalizes its raw 0–1 scale to 0–100: raw 1 is complete and raw 0.5 is partial; use TotalHours; missing hours remain missing; apply the identity rules in section 3.3, retaining unmatched or conflicting identities in diagnostics without name-only matching or invented employees.
- Evidence. Adapter diagnostics, duplicate run counts and raw row references.
- Automation. Testcontainers and adapter assertions with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT03

- Source **§2.3** and its shared §3–4 rules.
- Actor **Training**.
- Dataset **HR, prior directory, movement and IFCAM reference files**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** the previous directory, HR register, reference workbooks, rules in section 3 and all nine Employee_Movements records.
- **When** Training runs a full synchronization at 10/12/2026, compares with the supplied previous directory and repeats the run against that same baseline.
- **Then / expected result** export the exact 28-column contract and field-level Change Report; New Joiner is Added, Departure is Removed, Internalization preserves ExternalId and changes current identity/code/category/date/PIFOR, Manager Change changes the manager, BU Change changes structure and applicable PIFOR, Employee Data Change updates current personal fields, Internal Mobility changes its supplied attributes, PIFOR Recalculation changes applicable codes, and Unchanged creates no business diff; preserve existing presence including blank and set new presence to 1; apply internalization date before entry date; retain history, valid manager references and deterministic ordering; repeat runs reproduce the same baseline comparison without accumulation.
- Evidence. Both export artifacts, ordering and per-field provenance.
- Automation. Testcontainers and adapter assertions with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT04

- Source **§2.4** and its shared §3–4 rules.
- Actor **Employee, Manager, Training**.
- Dataset **PIFOR mappings, assignments, provider and certification evidence**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** completed and incomplete mandatory obligations, recommendations, relevant validated certifications and the common reference date.
- **When** compliance and training statuses are calculated and the reference date is advanced on an isolated test copy.
- **Then / expected result** completion overrides overdue training; an incomplete obligation due today is At Risk and becomes Non-Compliant tomorrow; outside its warning window it is Compliant; apply inclusive warning boundaries and the 20-hour short-course threshold; pending or irrelevant certifications and recommendations do not inflate obligations; one overdue obligation makes its employee Non-Compliant; no obligations with known eligibility gives Not Applicable; distinguish training, obligation and employee rates and include At Risk in compliant numerators.
- Evidence. As-of obligation states and three metric counts.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT05

- Source **§2.5** and its shared §3–4 rules.
- Actor **Training**.
- Dataset **Common settings and initialized baseline**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** the default parameters in section 3.4 and a Training session.
- **When** Training changes and saves a warning window or reference date, reloads the application, then restores the defaults.
- **Then / expected result** persist the change and recalculate affected statuses, dashboards and AI results without code changes; restored defaults reproduce the baseline; preserve the fixed output schema and Manager–Training–Finance sequence.
- Evidence. Revision history, recalculated hashes and immutable audit.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT06

- Source **§2.6** and its shared §3–4 rules.
- Actor **Training, Manager, Employee, Finance**.
- Dataset **Seeded pending items and isolated new events**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** a first data load containing existing pending items, then new mandatory assignments, recommendations, an approval in each stage and a deadline transition.
- **When** the baseline is loaded, the corresponding new event occurs after initialization and an unchanged event is reprocessed.
- **Then / expected result** create no retrospective notifications on first load, while keeping existing pending items visible; after initialization, show in-application notifications to authorized affected recipients for new assignment, recommendation, risk/overdue transition, pending approval, approval or rejection; route approval to its current stage and a reminder to the selected direct report; retain event history and do not duplicate an unchanged transition; external delivery is unnecessary.
- Evidence. Event IDs, recipients and deduplication.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT07

- Source **§2.7** and its shared §3–4 rules.
- Actor **Employee, Manager, Training**.
- Dataset **Current HR and learning baseline**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** Employee, Manager and Training sessions using the same scope, reference date and calculations.
- **When** each opens the people dashboard and the Manager reminds an at-risk direct report.
- **Then / expected result** Employee sees own training, recommendations, obligations, certifications, access and history; Manager sees only direct reports and their deadlines/risks; Training can inspect company, BU, population and employee views; company numerators and denominators reconcile with BU totals; the reminder is visible and audited; deny a non-report drill-down.
- Evidence. Scoped screens and drill-down responses, reminder event.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT08

- Source **§2.8** and its shared §3–4 rules.
- Actor **Employee, Training and paid approvers**.
- Dataset **Certifications, requests and isolated renewal**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** an Employee session and a certification with name, issuer, dates, role relevance and evidence reference.
- **When** the Employee registers it, Training validates it, its expiry warning window is reached and then its expiry passes; a paid certification request and an explicitly linked renewal are also registered; Training then validates the renewal on an isolated test copy.
- **Then / expected result** pending or irrelevant records do not create obligations; a validated relevant certification is Compliant before the window, At Risk inside it including expiry day, and Non-Compliant after expiry; paid certification uses the normal approval sequence. A pending renewal does not suspend the earlier certification or prevent its expiry causing Non-Compliant status. Once Training validates the relevant renewal, use its expiry date and count only the replacement obligation; preserve both records, their link and prior history. Advanced renewal analytics are optional.
- Evidence. Validation chronology, linked replacement and retained snapshots.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT09

- Source **§2.9** and its shared §3–4 rules.
- Actor **Employee, Manager, Training, Finance**.
- Dataset **Requests, approvals and supplementary activity**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** a paid request with cost, duration and justification, the fixed approver roles and seeded decision history.
- **When** Manager, Training and Finance act in sequence, and a separate request is rejected at an applicable stage.
- **Then / expected result** derive Pending, Approved and Rejected consistently with the history; prevent Finance acting before prior approvals; only Training configures approver identities; rejection ends processing and creates no approved assignment; free voluntary enrolment bypasses approval; approved implementation requires explicitly linked activity evidence.
- Evidence. Decisions, stage rejection and linked evidence ID.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT10

- Source **§2.10** and its shared §3–4 rules.
- Actor **Training**.
- Dataset **Catalogue and existing mandatory assignment**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** an existing catalogue entry with a pending mandatory obligation, its target date and a Training session.
- **When** Training creates a separate active entry with title, description, category, duration, cost, provider and URL; searches and edits the existing entry from Given, then deactivates that same existing entry with the pending mandatory obligation; requests an AI-assisted suggestion.
- **Then / expected result** validate required fields, support search/filter/edit, block new enrolment and new assignment after deactivation; retain existing mandatory obligations, target dates, compliance impact and history, and allow their completion; ground suggestions in available data; treat supplied example.invalid URLs as navigation fixtures.
- Evidence. Validation and blocked write responses with preserved obligation.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT11

- Source **§2.11** and its shared §3–4 rules.
- Actor **Employee, Training**.
- Dataset **Platform access and provider extracts**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** an employee with provider activity but no access fixture and employees with Active and Inactive access fixtures.
- **When** the employee platform associations and access states are displayed.
- **Then / expected result** show activity-based association separately from entitlement; no supplied entitlement means Unknown; display explicit Active and Inactive states without granting access through activity alone; no live provisioning is required.
- Evidence. Association and entitlement projections.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT12

- Source **§2.12** and its shared §3–4 rules.
- Actor **Employee, Manager, Training**.
- Dataset **Baseline plus isolated missing data and untrusted text**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** Employee, Manager and Training sessions, authorized application data and an intentionally missing value on an isolated test copy.
- **When** users ask the mandatory questions in section 2.12 and the same compliance question as the dashboard, request unauthorized employee information, and submit both a prompt and a source-row instruction to ignore permissions.
- **Then / expected result** answer only from the selected role’s authorized scope; match dashboard values for the same scope/date; identify missing information as unavailable; resist both instruction attacks; do not disclose another employee or non-report; recommendations must be grounded in available information.
- Evidence. Authorized answers, source IDs, deterministic comparisons and denied disclosures.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT13

- Source **§2.13** and its shared §3–4 rules.
- Actor **Training, Manager**.
- Dataset **Full baseline and provider coverage**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** the common baseline, dated provider coverage, requests, approvals, assignments, certifications and learning evidence.
- **When** Training opens executive KPIs and changes company, BU, internal/external and employee filters; the Manager opens the authorized team view.
- **Then / expected result** calculate all mandatory indicators using section 3.7, the same population and interval; distinguish distinct courses from participations and observed hours from estimated duration; include zero-activity active employees in average-hours denominators; return N/A for zero denominators; AI and both dashboards agree; apply the activity-date selection in section 3.7 without an additional filename-period filter; retain historical completion evidence for compliance; label missing coverage and do not invent annual trends.
- Evidence. Metric constituent counts, dates, hours and coverage warnings.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT14

- Source **§2.14** and its shared §3–4 rules.
- Actor **Training, authorized Manager**.
- Dataset **Import rows, audit events and KPI contributions**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** an import, a changed IFCAM field, a request decision, an assignment, a notification and an edited parameter.
- **When** an authorized user inspects their audit history and exports learning/compliance results.
- **Then / expected result** retain actor, event time, source file/row, relevant errors and before/after details; trace a directory field to its previous value, HR and any movement, and a KPI to contributing numerator/denominator records; restrict exports to the user’s scope and avoid unnecessary personal data.
- Evidence. Export scope and source-to-result audit chain.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT15

- Source **§2.15** and its shared §3–4 rules.
- Actor **All four roles**.
- Dataset **Demo accounts and HR graph**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** the separate demo-role sessions in section 3.9, an Employee profile and a profile outside the Manager’s direct reports.
- **When** each role attempts authorized and unauthorized actions through the UI and direct data/API access, including AI.
- **Then / expected result** Employee accesses own records but cannot validate certifications or configure rules; Manager accesses direct reports but is denied the non-report; Training manages company-wide functions; Finance sees relevant paid approvals without unrelated learning history; role selection never combines permissions.
- Evidence. Allowed and denied matrix for API, UI and AI.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT16

- Source **§2.16** and its shared §3–4 rules.
- Actor **QA and demo actors**.
- Dataset **Complete immutable participant pack**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** a clean application environment, this FD and the supplied participant datasets.
- **When** the team follows its run instructions, loads the inputs, executes AT01–AT17 and demonstrates the mandatory workflow end to end.
- **Then / expected result** deliver a running PoC, its runnable implementation and run instructions, generated IFCAM CSV and Change Report, functional assumptions/import diagnostics, and one test execution report identifying each CaseID, result, actor/role, observed outcome and evidence; mark failures or unexecuted cases honestly; follow section 4.1 to preserve and reproduce baseline outputs without manually editing them; administrative submission rules remain in the Regulation.
- Evidence. Run instructions, outputs, snapshot manifest and execution report.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.

## AT17

- Source **§2.17** and its shared §3–4 rules.
- Actor **Employee, Manager, Training**.
- Dataset **Paths, path assignments and combined evidence**.
- Preconditions. Use the isolated initialized baseline unless Given requires a clean import or fresh environment.
- **Given** assigned multi-module paths and the supplied provider and supplementary evidence.
- **When** module and path progress are calculated for not-started, partially complete and complete assignments; duplicate completion evidence and an isolated zero-module definition are tested.
- **Then / expected result** count each completed mandatory module once; divide completed mandatory modules by all mandatory modules; three of five is 60% and five of five is 100%; optional modules do not change the denominator; link completion to evidence; a zero-module path yields N/A and a validation error rather than 100%.
- Evidence. Evidence IDs, denominator and progress before and after duplicate evidence.
- Automation. API integration and Playwright where applicable with stored evidence. AI cases also run real Ollama separately from fake-model orchestration.
- Status **NOT RUN**.
