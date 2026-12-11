# Tasks

## 1. Capability

- [ ] 1.1 AI-17A — Curate role-labelled knowledge and filter in the vector query before retrieval. Version by model digest and document checksum and use verified vector dimension. Owner AI. Files `backend/ai/knowledge, db/migration/V017__knowledge.sql`. Requires 03-authentication-and-rbac, 04-training-catalogue, 16-ollama-integration. Acceptance AT12. Tests and completion evidence. Verify denied chunks, duplicate ingest, removal and test-set retrieval. Complexity M.
- [ ] 1.2 QA-17B — Execute the scoped knowledge checks and preserve redacted evidence in `docs/acceptance/evidence/17-rag-knowledge-system/`. Owner QA. Requires AI-17A. Acceptance AT12. Tests. Verify denied chunks, duplicate ingest, removal and test-set retrieval. Complexity S.
