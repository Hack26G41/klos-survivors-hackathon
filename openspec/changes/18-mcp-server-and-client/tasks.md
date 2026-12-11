# Tasks

## 1. Capability

- [ ] 1.1 AI-18A — Register only catalogue tools from the JSON contract and bind each call to a short-lived delegated service credential. Recheck user scopes in the backing services. Owner AI. Files `mcp-server/src, backend/ai/mcp`. Requires 06-ifcam-directory-automation, 14-dashboards-and-kpis, 15-reporting-and-audit, 16-ollama-integration. Acceptance AT12, AT15. Tests and completion evidence. Verify Streamable HTTP schema, cross-role denial and expired delegation. Complexity M.
- [ ] 1.2 AI-18C — Implement delegated transport and backend read gateway with signed audience and call binding. Owner AI. Files `mcp-server/src/main, backend/ai/mcp`. Requires AI-18A. Acceptance AT12, AT15. Tests. Exercise expiry, tamper rejection and role isolation in concurrent calls. Complexity M.
- [ ] 1.3 AI-18D — Implement tool schemas and contract fixtures from the signed scope mapping. Owner AI. Files `mcp-server/src/test, docs/architecture/mcp-tools.json`. Requires AI-18C. Acceptance AT12, AT15. Tests. Verify discovery allowlist and 24 input/output contracts. Complexity M.

## 2. Integration verification

- [ ] 2.1 QA-18B — Execute the delegated learning tools checks and preserve redacted evidence in `docs/acceptance/evidence/18-mcp-server-and-client/`. Owner QA. Requires AI-18C, AI-18D. Acceptance AT12, AT15. Tests. Verify Streamable HTTP schema, cross-role denial and expired delegation. Complexity S.
