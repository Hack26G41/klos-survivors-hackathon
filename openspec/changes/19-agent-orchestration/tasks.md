# Tasks

## 1. Capability

- [ ] 1.1 AI-19A — Implement immutable context, bounded supervisor planning, execution persistence and permission-aware checkpoint recovery. Owner AI. Files `backend/ai/orchestration, db/migration/V019__execution.sql`. Requires 17-rag-knowledge-system, 18-mcp-server-and-client. Acceptance AT12. Tests and completion evidence. Exercise fake model plans, denied tools, timeout, cancellation and permission changes on resume. Complexity M.
- [ ] 1.2 QA-19B — Execute the bounded agent execution checks and preserve redacted evidence in `docs/acceptance/evidence/19-agent-orchestration/`. Owner QA. Requires AI-19A. Acceptance AT12. Tests. Exercise fake model plans, denied tools, timeout, cancellation and permission changes on resume. Complexity S.
