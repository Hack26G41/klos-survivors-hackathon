# PostgreSQL data design

Use UUID surrogate primary keys unless stated. Store source identifiers as text and enforce source namespace uniqueness. Use date for civil dates, timestamptz for logged events and numeric for EUR/observed decimal hours. Optional source values remain nullable. Each business table has an indexed foreign key to its parent, with RESTRICT on historical data and optimistic version columns on mutable command aggregates.

```mermaid
erDiagram
  EMPLOYEE ||--o{ EMPLOYEE_IDENTITY : recognized_by
  EMPLOYEE ||--o{ EMPLOYEE_CONTRACT : contracts
  EMPLOYEE ||--o{ EMPLOYEE_MOVEMENT : changes
  EMPLOYEE ||--o{ EMPLOYEE_BU : belongs
  BUSINESS_UNIT ||--o{ EMPLOYEE_BU : includes
  BUSINESS_UNIT ||--o{ DEPARTMENT : includes
  EMPLOYEE ||--o{ MANAGER_RELATIONSHIP : managed_by
  EMPLOYEE ||--o{ USER_ACCOUNT : represents
  USER_ACCOUNT ||--o{ USER_ROLE : grants
  USER_ACCOUNT ||--o{ USER_SESSION : opens
  PROVIDER ||--o{ COURSE : offers
  EMPLOYEE o|--o{ LEARNING_ACTIVITY : performs
  COURSE o|--o{ LEARNING_ACTIVITY : describes
  TRAINING_REQUEST o|--o{ LEARNING_ACTIVITY : evidenced_by
  LEARNING_ACTIVITY ||--o{ LEARNING_EVIDENCE : yields
  EMPLOYEE ||--o{ TRAINING_ASSIGNMENT : receives
  COURSE ||--o{ TRAINING_ASSIGNMENT : assigned
  EMPLOYEE ||--o{ TRAINING_RECOMMENDATION : receives
  COURSE ||--o{ TRAINING_RECOMMENDATION : suggested
  EMPLOYEE ||--o{ TRAINING_REQUEST : submits
  TRAINING_REQUEST ||--o{ APPROVAL_DECISION : receives
  EMPLOYEE ||--o{ CERTIFICATION : holds
  CERTIFICATION ||--o| CERTIFICATION_RENEWAL : replaced_by
  EMPLOYEE ||--o{ COMPLIANCE_OBLIGATION : evaluated
  COMPLIANCE_SNAPSHOT ||--o{ COMPLIANCE_OBLIGATION : freezes
  BUSINESS_CONFIGURATION ||--o{ COMPLIANCE_SNAPSHOT : evaluates
  BUSINESS_CONFIGURATION ||--o{ PIFOR_MAPPING : versions
  LEARNING_PATH ||--o{ LEARNING_PATH_MODULE : defines
  COURSE ||--o{ LEARNING_PATH_MODULE : fills
  LEARNING_PATH ||--o{ LEARNING_PATH_ASSIGNMENT : assigned
  EMPLOYEE ||--o{ LEARNING_PATH_ASSIGNMENT : receives
  EMPLOYEE ||--o{ PLATFORM_ACCESS : entitlement
  EMPLOYEE ||--o{ NOTIFICATION : receives
  DOMAIN_EVENT ||--o{ NOTIFICATION : triggers
  IFCAM_RUN ||--o{ IFCAM_DIRECTORY_RECORD : exports
  IFCAM_RUN ||--o{ IFCAM_CHANGE_RECORD : compares
  IMPORT_JOB ||--o{ SOURCE_PROVENANCE : contains
  SOURCE_PROVENANCE o|--o{ IMPORT_DIAGNOSTIC : locates
  SOURCE_PROVENANCE o|--o{ AUDIT_EVENT : explains
  USER_SESSION ||--o{ CHAT_CONVERSATION : initiated
  CHAT_CONVERSATION ||--o{ CHAT_MESSAGE : contains
  CHAT_CONVERSATION ||--o{ AGENT_EXECUTION : requests
  AGENT_EXECUTION ||--o{ AGENT_STEP : checkpoints
  KNOWLEDGE_DOCUMENT ||--o{ VECTOR_EMBEDDING : chunks
```

| Relation | Fields, keys and constraints |
|---|---|
| Employee, employee_identity, employee_contract | Employee has current profile and department, entry/leave/active attributes. Identity has nullable current employee for unresolved source record, type, namespace, normalized value and validity. Unambiguous verified links unique by namespace/type/value over active validity. Retain competing candidates in diagnostics. Contract has employee, source PersonReference and version, dates/category, and unique provenance. |
| Business_unit, employee_bu, department, manager_relationship | BU unique canonical name and optional structure code. Employee BU unique employee+BU+valid start and at most one current primary. Department unique BU+name. Manager relation has employee and manager FKs, distinct persons, start/end; at most one current manager. Report index on manager+effective period. |
| Employee_movement | MovementID unique, nullable target employee while staged, effective date, before/after JSON, provenance. Use immutable processed-event key scoped by baseline and MovementID. |
| User_account, user_role, user_session | Unique normalized login, password hash and employee FK. Separate allowed roles, selected role FK, token family hash, expiry and revoked timestamp. Refresh replay and logout invalidate family. |
| Provider, course | Provider unique code. Course unique catalogue ID and unique provider+content ID when known. Active flag, title, description, category, duration, cost, URL. Nonnegative amounts. |
| Learning_activity, learning_evidence | Source provenance unique per source row and preserved attempts. Nullable resolved employee/course, provider-content identity, original IDs, scope dates, raw progress, normalized progress [0,100], nullable observed hours, optional RequestID. Evidence references activity and evidence kind/date. Index employee/course/evidence date and provider/activity date. |
| Training_assignment, training_recommendation | Employee/course, source assignment ID when imported, type, target date, state and actor. Mandatory target required. Accepted recommendation retains lineage to optional enrolment. Idempotency at command and source-key level. |
| Training_request, approval_decision | RequestID unique, employee, optional course/certification, requested date, EUR, duration, justification, nullable cost centre, state and version. Decisions unique request+sequence and actor role, nullable individual actor on historical fixtures. Check Pending/Approved/Rejected and terminal transition in locked service. |
| Certification, certification_renewal | Employee, issuer, obtained/expiry, evidence, relevance, validation state/date and provenance. Renewal joins same-employee previous and replacement IDs, unique outgoing and incoming links, acyclic, historical event retained. |
| Compliance_snapshot, compliance_obligation | Snapshot unique input/config revision and date. Obligation holds employee, course or certification XOR, deadline, reason, status, evidence pointers. Unique snapshot+employee+course or snapshot+certification as applicable. Store roll-up constituent counts and eligibility separately. |
| Learning_path, learning_path_module, learning_path_assignment | Unique path source ID; module unique path+source ID and path+sequence; mandatory boolean and course FK. Assignment source ID unique, employee/path FKs and assignment/target dates. |
| Platform_access | Unique source AccessID, employee and provider FK, state and observation/renewal date. Activity association is a read projection. |
| Notification, domain_event | Event type, resource, correlation and idempotency key. Notification unique event+recipient+role, read timestamp. Publish business event inside originating transaction. |
| Business_configuration, pifor_mapping | Immutable integer config revision, active pointer, reference date, intervals/windows, approver IDs, notification timing and rules. PIFOR mappings unique within revision and code. |
| Ifcam_run, ifcam_directory_record, ifcam_change_record | Run identity from frozen input/config/previous hashes. Record key run+ExternalId with unique output ordinal, canonical fields and linked provenance. Change unique run+ExternalId+field, action enum and before/after. |
| Import_job, import_diagnostic, source_provenance, audit_event | Import unique adapter+hash, coverage and status. Provenance unique source hash+location and raw pointer, with linked domain rows. Diagnostic typed code+field and severity. Audit append-only, actor/session role, time, event, correlation, before/after or restricted pointer. Index entity+time and correlation. |
| Chat_conversation, chat_message, agent_execution, agent_step | Conversation owner user+role, independent of subsequent login session. Message order unique per conversation. Execution unique conversation+client request ID, parent snapshot and deadline. Steps unique execution+step index with attempts and evidence handles. |
| Knowledge_document, vector_embedding | Separate schema and DB grants. Document checksum+knowledge version unique, classification and role metadata. Chunks unique document/version/model digest+chunk index. Use vector(768) for the locally measured nomic-embed-text digest. Other digests require a new dimension probe and separate migration. |

Use Flyway exclusively and Hibernate schema validation. Create vector extension via a migration role, apply the vector-table migration after confirming the deployed digest matches the measured embedding. Keep vectors separate by model digest and dimension. Runtime role has no DDL and no audit UPDATE/DELETE. Review retention with data owner before shared deployment. For the hackathon keep audit and historical records through acceptance and baseline comparison, and remove disposable clones after evidence capture under controlled access. Delete user-visible chats by scoped soft-delete and apply authorized retention cleanup to their linked execution records. Use restricted encrypted backup storage and restore into a fresh database before promoting.

Migrations planned in change artifacts use dependency order. A workstream landing a later migration early verifies against a clean ephemeral database until predecessors are integrated. The shared baseline only runs after all required migration files exist. Reserve numbers centrally, prohibit out-of-order migrations for released databases and add future amendments at the next free version. Adapter staging and provenance can be built before catalogue, requests and certification tables. Publication of every complementary fixture to its business tables is an integration step after the owning migrations and domain behavior are available.
