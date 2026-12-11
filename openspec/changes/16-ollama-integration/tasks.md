# Tasks

## 1. Capability

- [ ] 1.1 AI-16A — Configure ChatClient and the local model router, digest checks and availability classification. Capture real tool and structured output behavior and measured embedding length. Owner AI. Files `backend/ai/model, infrastructure/docker`. Requires 01-bootstrap-platform. Acceptance AT12. Tests and completion evidence. Run model smoke tests and prove ordinary business endpoints survive an unavailable model. Complexity M.
- [ ] 1.2 QA-16B — Execute the local inference checks and preserve redacted evidence in `docs/acceptance/evidence/16-ollama-integration/`. Owner QA. Requires AI-16A. Acceptance AT12. Tests. Run model smoke tests and prove ordinary business endpoints survive an unavailable model. Complexity S.
