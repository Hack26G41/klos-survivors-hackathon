# Backend implementation map

Feature ownership, endpoints, DTO types and actors are recorded together here and in the OpenAPI contract. Validation failures produce structured business problems. Mutation events go to the append-only audit and outbox after atomic persistence. Read endpoints are authorization-scoped and normally emit access/security audit where required.

| Module and application service | Data, REST surface and scope | Validation, events and dependencies | Acceptance |
|---|---|---|---|
| Auth / SessionService | Accounts, roles, sessions /auth with Login and Session | Invalid identity, role or refresh replay. SessionOpened/Revoked. HR identity depends on import. | AT15 |
| Organization / PopulationQuery | Employee, BU, department, hierarchy /employees, /organization with Employee and Organization | Validate manager graph, current population. EmployeeMoved. Depends on identity and HR adapters. | AT03, AT07, AT15 |
| Identity / IdentityResolver | Aliases, contracts, candidates via Training import diagnostics | Conflict or missing identity retained. IdentityResolved. Source package namespace. | AT02 |
| Ingestion / ImportCoordinator | ImportJob, SourceProvenance, Diagnostic /imports Training only | Header/range/FK checks and ImportCommitted, ImportFailed. | AT02, AT16 |
| Catalogue / CatalogueService | Course and Provider /courses with Course and CourseEdit | Required active fields, deactivation invariants. CourseChanged/Deactivated. | AT10 |
| Assignment / AssignmentService | Course/employee assignment /assignments with Assign and Assignment | Dated mandatory, in-scope targeting and active course. AssignmentCreated. | AT01 |
| Recommendation / RecommendationService | Employee/course recommendations /recommendations | Manager ownership, selected/all acceptance idempotency. Recommended, Accepted. | AT01 |
| Enrolment / EnrolmentService | Optional enrolment /enrolments | Free active catalogue and own user. Enrolled. | AT01, AT09 |
| Approval / ApprovalWorkflow | Request and decision /training-requests, /approvals | Fixed stage and paid predicate, explicit implementation evidence. StageOpened, Decided. | AT09 |
| Compliance / ComplianceEngine | Snapshot, obligations /compliance | As-of evidence, warning and eligibility rules, revision validation. StatusTransition. | AT04 |
| IFCAM / DirectorySyncService | Run, directory and changes /ifcam | Fixed schema/order, correct baseline and manager graph. DirectorySynchronized. | AT03 |
| Certification / CertificationService | Certification, renewal link /certifications | Dates/evidence, validation and chain integrity. Registered, Validated, Expiring. | AT08 |
| Access / PlatformAccessQuery | Entitlement plus activity association /platform-access | Preserve Unknown. EntitlementImported. | AT11 |
| Paths / PathProgressQuery | Path/module/assignment /learning-paths | Deduplicated completion, validation diagnostic on empty mandatory denominator. | AT17 |
| Notification / NotificationProjector | Notification, domain event /notifications | Dedupe and baseline suppression. ReminderSent, NotificationRead. | AT06, AT07 |
| Configuration / ConfigService | Revision, mapping /configuration | Completion window and config version, fixed schema/workflow. ConfigUpdated. | AT05 |
| Analytics / DashboardQuery | Scoped metrics /dashboards, /kpis | Shared eligibility, interval and coverage. Unknown and zero denominators distinguished. | AT07, AT13 |
| Reports / ExportService | Authorized CSV projection /reports | Scope before pagination and export. ExportCreated. Escape spreadsheet formula cells in report exports. | AT14 |
| Audit / AuditQuery | Audit events and provenance /audit | Append-only and redacted. Depends on commands and source locators. | AT14 |
| Assistant / ChatService | Conversation, messages /ai/chat, /ai/conversations | User+role isolation, rate and input size limits, ChatAccepted. | AT12 |
| Agent / AgentOrchestrator | Execution and steps /ai/executions | Bounded plans, valid checkpoint, validated answer. ExecutionFinished. | AT12, AT13 |
| RAG / KnowledgeRetriever | Approved documents/embeddings, internal use | Classification and embedding version checked. KnowledgePublished. | AT12 |
| MCP / DelegatedToolGateway | Typed registered reads, private /mcp | Transport auth, tool scope and schema. ToolInvoked. | AT12, AT15 |

Commands requiring an active catalogue entry share one check inside their transaction. Deactivation and creation take compatible locks to prevent a race. Stage decisions, request state and audit commit together. Historical provider rows retain source intervals and attempts. KPI queries use scoped read services with revision and evidence link throughout. See [business rules](../source/functional-rules.md), [security](security.md) and [REST schema](openapi.json).
