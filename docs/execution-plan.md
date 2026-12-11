# 24-hour implementation plan

| Time | Deliverable and checkpoint | Mandatory case focus |
|---|---|---|
| 0–2 h | Confirm approved contracts, pin dependencies, agree package/migration owners, build three images, measure local AI viability in parallel where staffing permits | AT16, AT15 |
| 2–6 h | Import full dataset into clean DB, verify manifest and diagnostics, reconcile current HR and roles, expose catalogue and auth | AT02, AT10, AT15 |
| 6–12 h | Configure rules, replay IFCAM/home organization and compare generated CSV, implement assignments, approvals, certifications, compliance and path progress | AT01, AT03–AT05, AT08–AT09, AT17 |
| 12–17 h | Complete role dashboards, deduplicated notifications and platform access, scoped audit/exports and evidence lineage | AT06, AT07, AT11, AT13, AT14 |
| 17–21 h | Integrate MCP, RAG and supervisor over stable read ports, verify single/multi-agent runs, close role UI integration | AT12, AT13, AT15 |
| 21–24 h | Freeze reproducible baseline, clone and run AT01–AT17, record honest outcomes, restore baseline, verify Compose/Azure and rehearse demo | All AT01–AT17 |

Critical path follows input → identity/scope and rules → IFCAM and training obligations → metrics → MCP and assistant → integrated verification. Reserve time for provider/parser and inference risks in the first checkpoint. Frontend can use contract mocks while backend stabilizes. DevOps can develop probes and image build independently of domain features. If only one developer is available, work in dependency order and preserve all case coverage with the simplest demonstrations. The timebox is a plan and staffing remains unknown.

## Development agent contract

Development agents build the application. Runtime agents answer authorized learning questions. Architect owns OpenSpec capability boundaries, ADRs and shared API approval. Data owns adapter schemas, provenance and source registry. Backend owns feature service ports and business migrations. Frontend owns routes and generated-client consumers. Security owns scope adapters and failure tests. AI owns MCP/RAG/orchestration and runtime evaluation. DevOps owns images and deployment. QA owns acceptance evidence and baseline isolation.

Use one branch per change or coordinated feature slice, a unique version for each Flyway migration and a single owner for shared contracts. Develop by OpenSpec task identifier. Keep package ownership by feature and cross-module calls through ports. Review scope and migration impacts before merge. Run the workstream checks plus an integrated contract smoke on the same baseline revision. After failure, record task ID and evidence, inspect the existing diff and migrations, resume the first failed checkpoint, preserve successful verified changes and rerun affected tests. Mark work complete only after implementation, authorization, validation, audit, test evidence and required UI/API integration are verified. Archive after accepted change review.
