# Architecture decision records

## ADR-001 Modular monolith and independent MCP gateway

Status **Proposed**. Keep business behavior in one deployable application and expose narrowly scoped tools through a separate MCP process. Shared service ports prevent drift between dashboards, exports and chat, while protecting a private model-facing surface. Additional business services would introduce more deployment and consistency work during the hackathon. The trade-off is that module boundaries need explicit dependency tests and the MCP hop must accommodate backend thread-pool capacity.

## ADR-002 Immutable inputs and revisioned derived state

Status **Proposed**. Keep historical inputs and events, append revisioned snapshots, and publish a coherent calculated view atomically. Rebuilding projections supports repeatable isolation and restore. In-place updates would erase the evidence needed for AT03, AT05 and AT14. The trade-off is maintaining provenance and revisions even for small fixtures.

## ADR-003 Local inference with typed read tools

Status **Proposed**. Use local Ollama, role-filtered RAG and deterministic backend tools. Only approved knowledge enters pgvector. Cloud defaults or raw dataset embedding would increase disclosure risk and make authorization difficult to demonstrate. Limited throughput is managed by bounded concurrency and explicit unavailable states.

## ADR-004 Authorization based on current HR and selected role

Status **Proposed**. Keep exactly one selected role per session and validate current scope at use time. Reuse scoped policy in REST, repositories and MCP. The cost of querying live scope is warranted by the difference between HR managers and IFCAM fallback references. Persisted role context cannot confer new or stale access.

## ADR-005 Compose first and Kubernetes portability

Status **Proposed**. Use Compose for the live Azure VM delivery and Kubernetes as a secondary prepared option. Use persistent storage and private dependency endpoints on both. This reduces primary operational work while retaining image portability. A single VM remains a single failure domain.

## Implementation deviations (recorded at build time)

These record where the first implementation departs from the proposed ADRs above. Each is a deliberate scope or time decision, not a discovered defect.

### ADR-006 Spring JDBC instead of JPA
Status **Accepted for the hackathon build**. Persistence uses `JdbcTemplate` with Flyway migrations. Compliance, KPIs and scope are computed in Java from an in-memory snapshot of the imported data (`DataService`), invalidated on every write. This keeps the import idempotent and the rules testable without an ORM, at the cost of recomputing on cache miss (about a second for the supplied dataset). Revisit with materialized projections (ADR-002) if the data grows by orders of magnitude.

### ADR-007 MCP tools in the application process
Status **Accepted for the hackathon build**. The 24 tools of `docs/architecture/mcp-tools.json` are implemented in `ToolGateway` and exposed at `POST /api/v1/mcp` (JSON-RPC `initialize`, `tools/list`, `tools/call`). Scope comes from the verified caller, exactly as in REST, and `tools/list` is filtered by role. ADR-001 asked for a separate gateway process with its own credentials and delegation tokens; that isolation is **not built**. The chat service calls the same `ToolGateway` directly.

### ADR-008 Keyword knowledge search instead of pgvector
Status **Accepted for the hackathon build**. The sandbox PostgreSQL has no pgvector. Approved knowledge documents are stored with a `tsvector` column and searched by keyword. No embeddings are produced. ADR-003's embedding path (`nomic-embed-text`, 768 dimensions) is **not implemented**.

### ADR-009 Assistant is deterministic first, model second
Status **Accepted**. A rule-based planner picks at most four read tools per question; the answer text is built from tool results and every number is validated against them. If an OpenAI API key is configured (circuit breaker after repeated failures) the model may rephrase the answer; the phrased text is rejected if it introduces a number not in the tool output. Without a key the deterministic text is returned and flagged `mode: DETERMINISTIC`.

### ADR-010 Versions
Status **Accepted**. The existing scaffold pins Spring Boot 4.2.0 and Spring AI 2.1.0 on Java 21 and the supplied kit pins Angular 22.3. These replace the "proposed" Java 17 / Spring Boot 3.5 / Spring AI 1.1 pins from the compatibility matrix.

### ADR-011 Frontend text is English only
Status **Accepted**. The kit ships an i18n service with `en` and `pt-PT` dictionaries; its own components use it, but the screens written for this application use plain English strings. Adding translations means moving those strings into `src/i18n/*.json`.

### ADR-012 OpenAI instead of local Ollama
Status **Accepted**. The assistant phrases answers with an OpenAI model (`OPENAI_MODEL`, default `gpt-6-sol`) through `spring-ai-starter-model-openai` instead of a local Ollama model. This reverses ADR-003's local-inference default: the question and the caller-scoped tool results it is grounded on are sent to OpenAI. Scope filtering and the number validator from ADR-009 are unchanged, and without `OPENAI_API_KEY` the assistant stays deterministic. The Kubernetes manifests in `infrastructure/kubernetes/` still describe an Ollama deployment and are not updated.
