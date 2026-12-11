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
