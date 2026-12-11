# Tasks

## 1. Capability

- [ ] 1.1 AI-20A — Expose role-isolated conversations, evidence-backed answers and cancellable execution. Validate final answer before publishing content. Owner AI. Files `backend/ai/chat, db/migration/V020__chat.sql`. Requires 19-agent-orchestration. Acceptance AT12. Tests and completion evidence. Run the mandatory prompt matrix, missing data and authorization cases. Complexity M.
- [ ] 1.2 QA-20B — Execute the learning assistant checks and preserve redacted evidence in `docs/acceptance/evidence/20-ai-learning-assistant/`. Owner QA. Requires AI-20A. Acceptance AT12. Tests. Run the mandatory prompt matrix, missing data and authorization cases. Complexity S.
