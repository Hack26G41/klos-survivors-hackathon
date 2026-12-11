# Tasks

## 1. Capability

- [ ] 1.1 DEVOPS-23A — Build three pinned multi-stage runtime images and document probe contracts. Owner DEVOPS. Files `compose.yml, infrastructure/nginx, infrastructure/kubernetes, frontend/Dockerfile, backend/Dockerfile, mcp-server/Dockerfile`. Requires 01-bootstrap-platform. Acceptance AT16. Tests and completion evidence. Validate rendered manifests and Compose config, private ports and restart persistence. Complexity M.
- [ ] 1.2 DEVOPS-23C — Assemble Compose profiles and Nginx routing with health-checked private services. Owner DEVOPS. Files `compose.yml, infrastructure/nginx`. Requires DEVOPS-23A. Acceptance AT16. Tests. Inspect effective ports, readiness and volume durability. Complexity M.
- [ ] 1.3 DEVOPS-23D — Assemble Kubernetes persistent workloads, policies and Kustomize overlays. Owner DEVOPS. Files `infrastructure/kubernetes`. Requires DEVOPS-23A. Acceptance AT16. Tests. Lint and render, server dry-run where cluster available. Complexity M.

## 2. Integration verification

- [ ] 2.1 QA-23B — Execute the container deployment checks and preserve redacted evidence in `docs/acceptance/evidence/23-docker-and-kubernetes/`. Owner QA. Requires DEVOPS-23C, DEVOPS-23D. Acceptance AT16. Tests. Validate rendered manifests and Compose config, private ports and restart persistence. Complexity S.
