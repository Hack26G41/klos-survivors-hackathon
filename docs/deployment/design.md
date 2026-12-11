# Docker, Kubernetes and Azure deployment design

This specification assigns implementation to OpenSpec changes 23 and 24. Compose is the primary target. Cluster configuration is a secondary target. The workspace includes reviewable manifest templates with explicit placeholder application image tags and DNS.

## Docker Compose

| Service | Image/build | Network and readiness | Persistence |
|---|---|---|---|
| frontend | Node build stage, non-root static runtime | Private edge network, HTTP readiness | Stateless |
| backend | Java 17 Maven build stage and non-root Java 17 runtime | Edge, data, AI and MCP networks. Actuator readiness checks migrations/DB. Model status separately reported | Imports/private artifact store |
| mcp-server | Java 17 independent image | Private MCP network, readiness checks service config and transport | Tool audit via backend or safe logs |
| postgres | PostgreSQL 17 image with pgvector 0.8.2, digest pinned after registry verification | Private data network. pg_isready plus Flyway verification in backend | Named PostgreSQL volume |
| ollama | Pinned Ollama image | Private AI network. API readiness, model availability tracked independently | Named model volume |
| ollama-init | Same Ollama image with initialization entrypoint | Optional profile, waits for API and pulls missing pinned models | Model volume managed by Ollama service |
| nginx | Pinned Nginx stable image | Only HTTPS port 443, optionally 80 for redirect or ACME | Read-only cert mounts |

Use separate network attachments and a deployment manifest of image digests. Serve SPA routes with fallback. Forward only public API paths, never the private MCP/backend route nor Actuator/Swagger on the public edge. Limit payload sizes and egress, apply safe TLS/security headers and a certificate reload path. Non-root runtime, read-only filesystems where possible, temporary mounts, health checks, bounded resource limits and restart unless stopped for long-lived services. Delay dependent startup until ready. Mount database, model and input storage with restricted permissions. Provide DB name/user/password, JWT signing secrets, delegation keys and mTLS assets via mounted secrets or protected config. Use profile `container-model` for Docker Ollama. External host mode binds host Ollama to a private reachable interface and restricts access to the Docker subnet.

Operator commands after implementation:

```sh
docker compose --profile container-model config
docker compose --profile container-model up -d --wait
docker compose logs -f --tail=100 backend mcp-server nginx
docker compose down
infrastructure/azure/backup.sh
infrastructure/azure/restore.sh /secure/path/backup.dump
```

Backup uses `pg_dump -Fc`, metadata manifest and encrypted storage. Restore to a new database with `pg_restore --exit-on-error`, verify schema/vector extension, counts and artifact checksums, then switch the backend database target. Preserve named volumes on ordinary stop/update. Verify hashes of deployed images and model manifests.

## Kubernetes

The [Kustomize base](../../infrastructure/kubernetes/kustomization.yml) contains namespace, ConfigMap, frontend/backend/MCP Deployments and Services, Postgres StatefulSet/Service/PVC, Ollama Deployment/Service/PVC, ingress and network policy. Replace example registry image tags, DNS and TLS material in a private environment overlay before applying. Keep Secret template outside automatic apply until filled by an approved secret manager. ClusterIP only for dependencies. Use frontend and backend ingress routes with TLS and the same public path allowlist. Deny ingress/egress by default, selectively permit DNS, ingress-to-app, backend-to-DB/model/MCP, MCP-to-internal-backend and approved init model egress. Require an enforcing CNI.

Single backend instance initially. Use one Postgres replica with SSD RWO 20 GiB minimum estimate and 1 CPU/2 GiB request. Frontend and MCP baseline requests are 100m/128 MiB and 250m/512 MiB. Backend starts at 1 CPU/1 GiB request, 2 CPU/2 GiB limit and tunes from load. Ollama starts at 4 CPU/16 GiB request, 8 CPU/24 GiB limit with 30 GiB model PVC. These are engineering estimates. Separate slow model startup (e.g. 10 minutes) from HTTP liveness. Use native startup/readiness/liveness for all long-lived processes, `pg_isready` for database and protected Actuator for Java services. ConfigMap supplies hostnames, feature flags and model tag; secret references supply passwords, TLS and service credentials. Use internal DNS service discovery. Render with `kubectl kustomize infrastructure/kubernetes`. On the approved cluster, validate with `kubectl apply -k infrastructure/kubernetes --dry-run=server` after supplying the private overlay values. Apply the approved overlay, inspect workload rollouts and run the health checks. Provision model weights using an operator-approved temporary model initialization path, and restore the default egress policy after pulling. Record the observed model digests against the specification before enabling AI.

## Azure Ubuntu primary deployment

Choose Ubuntu 24.04 LTS. Start capacity planning at 8 vCPU, 32 GiB RAM and 100 GiB persistent disk for CPU-only inference and the rest of the stack. Benchmark real Qwen3 inference under one request at a time. GPU VM is optional and requires verifying driver/runtime compatibility, compatible capacity and allocated budget. Qwen3 14B quantized artifacts alone are about 9.3 GB. Current costs depend on region, SKU, disks, registry and traffic. No provisioning or price estimate is implied here. [Qwen3 model artifact](https://ollama.com/library/qwen3:14b).

1. Obtain approved VM/DNS and admin SSH key. NSG permits 443, 80 only when needed, and SSH from administrator addresses. Disable password authentication and restrict sudo. Use managed persistent disks and an approved registry identity.
2. Install Git, Docker Engine and Compose v2 plugin from the Ubuntu Docker instructions. Verify CLI versions. Clone at an approved commit, review `.env.example` and supply protected configuration, certificates and private participant files on the VM. [Docker on Ubuntu](https://docs.docker.com/engine/install/ubuntu/).
3. Build or pull immutable images to the private registry. Use Nginx TLS certificates and renewal automation. Initialize Ollama idempotently and capture model checks, start Compose, validate health endpoints privately and run smoke tests over HTTPS.
4. Rotate logs and encrypt off-VM backup snapshots with retention approved by the owner. Capture release, config, schema, model and dataset hashes. On failed rollout, return to the last compatible image set. When schema compatibility is lost, restore the aligned dump into a fresh database and preserve failed-state evidence.
5. Optional single-node Kubernetes uses a supported Ubuntu release of k3s with network enforcement and local storage. It shares the VM failure domain and operator-managed upgrades/disk backup. AKS has a managed control plane and separate Azure integration. No AKS dependency is required.

| Script | Contract |
|---|---|
| setup-ubuntu.sh | Validate distro and disk, install fixed prerequisites idempotently, no Azure provisioning |
| deploy.sh | Verify release and secret mounts, pull digests, lock deployment, verify migrations and health |
| update.sh | Backup, deploy approved release, smoke and roll back on failure |
| backup.sh | Dump to secure temp path, encrypt and publish with checksums |
| restore.sh | Verify user-selected artifact and restore into a fresh target before switching |
| health-check.sh | Check HTTPS, app readiness and smoke result, report model availability separately |

## GitHub Actions

Separate backend, frontend and MCP workflows produce immutable images only after tests. Backend runs wrapper compile, static checks, unit tests, Testcontainers migration/API tests and Maven package. MCP adds transport, schema and delegated auth tests. Frontend runs npm ci, lint, unit, production build and Playwright journeys. Scan dependencies/images and upload sanitized test evidence. PR jobs use least privilege and no deployment secrets. Release builds publish digest records after branch protection checks. Protected Azure deployment environment requires approval, retrieves secrets from approved manager, verifies SSH host key, deploys pinned digests, runs health/smoke checks and uses supported rollback. Pin actions to reviewed immutable SHAs when implementing workflows.

The Kubernetes overlay provisions distinct `backend-delegation` and `mcp-server-delegation` secrets containing each service's signing private key and the peer verification key. Mount service-specific client/server certificates, private keys and trust roots through `backend-internal-tls` and `mcp-server-internal-tls`. The app implementation binds these to an internal TLS listener separate from the public REST connector. The approved ingress controller terminates public TLS. Adapt the ingress class and selector to that controller and verify denial before publishing DNS.
