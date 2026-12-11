# Angular workspace

Use standalone lazy feature routes, Signals for view state, RxJS for network and cancellation, reactive forms for commands, and a typed client based on the [REST contract](openapi.json). Material owns the theme and interactive widgets. Tailwind utility layers supply responsive layout and spacing. Omit Preflight and avoid styles targeting Material component internals. Shell shows current role, user, notifications count and allowed navigation. Keyboard navigation, focus restoration, labelled controls and chart table equivalents are required.

Each route inherits its role prefix, server scope, guard, loading indicator, neutral empty state and recoverable error with correlation ID. Validation maps structured field errors into reactive forms. Use 404 for non-visible resources and refresh stale version conflicts. Read filters use debouncing and cancellation, preserve server pagination/sort, and validate dates and identifiers. The table gives components, interactions, endpoints and acceptance coverage.

| Role and route | Components and interactions | API under /api/v1 | Acceptance |
|---|---|---|---|
| Employee /employee/dashboard | Summary cards, deadlines, risks and activity drill-down | /dashboards, /compliance | AT07 |
| Employee /employee/training | Assignment and history tabs, pending filters | /assignments, /employees/me/learning-history | AT01, AT07 |
| Employee /employee/recommendations | Select one or all and accept | /recommendations, /recommendations/accept | AT01 |
| Employee /employee/catalogue | Search/filter cards, course details, free enrol dialog | /courses, /enrolments | AT10 |
| Employee /employee/requests | Paid request form and decision timeline, EUR and justification validation | /training-requests | AT09 |
| Employee /employee/certifications | Evidence-reference form, date checks, explicit renewal selector | /certifications, /training-requests | AT08 |
| Employee /employee/paths | Path cards, module progress and evidence | /learning-paths | AT17 |
| Employee /employee/access | Provider table with distinct association and entitlement | /platform-access | AT11 |
| Employee /employee/assistant | Personal suggested questions and chat | /ai/chat, /ai/executions, /ai/conversations | AT12 |
| Manager /manager/dashboard | Team cards and reminders for selected direct report | /dashboards, /notifications/reminders | AT07 |
| Manager /manager/reports | Current direct-report table | /employees | AT07, AT15 |
| Manager /manager/reports/:id | Scoped employee summary and evidence | /employees/{id}, /employees/{id}/learning-history, /dashboards | AT15 |
| Manager /manager/assignments | Course/employee/date picker restricted to direct reports | /assignments, /courses, /employees | AT01 |
| Manager /manager/recommendations | Course selection and recommendation form | /recommendations, /courses | AT01 |
| Manager /manager/approvals | Pending queue and approval/rejection dialog | /training-requests, /approvals | AT09 |
| Manager /manager/compliance | Status filters and deadline drill-down | /compliance, /employees | AT04, AT07 |
| Manager /manager/analytics | KPI cards with inputs, date range and coverage | /kpis, /reports/learning | AT13 |
| Manager /manager/assistant | Team questions and evidence links | /ai/chat, /ai/executions, /ai/conversations | AT12 |
| Training /training/executive | KPI cards, charts and four approved dimensions | /kpis, /dashboards, /ai/chat | AT13 |
| Training /training/employees | HR roster, search, source and direct hierarchy read | /employees, /organization | AT07, AT15 |
| Training /training/imports | Validated file upload, job state and diagnostic table | /imports | AT02 |
| Training /training/ifcam | Synchronize with reference date and download directory | /configuration, /ifcam/synchronizations | AT03 |
| Training /training/ifcam/:id/changes | Filter changes and inspect old/new values | /ifcam/synchronizations/{id}/changes | AT03 |
| Training /training/catalogue | Create/edit form, filter and deactivate confirmation | /courses | AT10 |
| Training /training/assignments | Bulk employee/BU/department/role and target date | /assignments, /organization | AT01 |
| Training /training/compliance | Obligation status, configurations and evidence drill-down | /compliance | AT04 |
| Training /training/certifications | Filed evidence and validation dialog | /certifications | AT08 |
| Training /training/paths | Path definitions and assignment/module progress | /learning-paths | AT17 |
| Training /training/configuration | Versioned form and recalc status | /configuration | AT05 |
| Training /training/approvals | Scoped Training-stage queue and decision timeline | /training-requests, /approvals | AT09 |
| Training /training/audit | Actor, date and action filters, field change detail | /audit | AT14 |
| Training /training/reports | Scoped CSV download and coverage filters | /reports/learning, /reports/compliance | AT14 |
| Training /training/assistant | Company, IFCAM and exception questions | /ai/chat, /ai/executions, /ai/conversations | AT12, AT13 |
| Finance /finance/approvals | Applicable paid requests queue | /training-requests | AT09, AT15 |
| Finance /finance/approvals/:id | Minimal paid detail and decision dialog | /training-requests/{id}, /approvals | AT09, AT15 |
| Finance /finance/history | Decision history table | /approvals | AT15 |

Chat shows pending, cancelled, failed and complete states, availability, period, citations and optional authorized execution summary. Poll when streaming is unavailable. Render only validated Markdown and references. In each role UI, empty/unknown has separate messaging from zero and metrics expose denominator and observed coverage. Retry reuses server-supported execution recovery. Tests assert accessible keyboard actions, user scope and real error/retry behavior.
