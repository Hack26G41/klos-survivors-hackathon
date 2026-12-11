# KLX Learning Hub architecture

The hub consolidates three provider extracts, manages training and approval workflows, generates the IFCAM directory, and provides deterministic compliance and KPI views with evidence-backed AI. The 24-hour delivery plan covers all 17 functional areas.

```mermaid
flowchart LR
  Browser --> Edge[Nginx HTTPS]
  Edge --> UI[Angular]
  Edge --> API[Business backend]
  API --> PG[(PostgreSQL and pgvector)]
  API --> Local[Ollama]
  API -->|Delegated Streamable HTTP| MCP[Independent MCP server]
  MCP -->|Scoped internal read API| API
  Files[Private participant files] --> API
```

The backend is organized by feature under `com.klx.learninghub`. Each feature contains web DTOs/controllers, application use cases, domain policies and persistence adapters. Other features use application interfaces and committed events. Repositories apply server-derived scope and transactions belong to application commands. Wrap state changes, domain audit and the event outbox in one transaction. Workers project derived state and notification rows from durable events with stable retry keys. Read endpoints identify the configuration revision and reference date, with an explicit stale/pending marker during a rebuild.

The current workspace contains the root Maven Wrapper, POM, a Spring Initializr source tree, and IntelliJ metadata. Stage the future reactor at the root and move the scaffold after approval. Proposed directories are `frontend/`, `backend/`, `mcp-server/`, `infrastructure/{docker,kubernetes,nginx,azure,scripts}/`, `datasets/{raw,processed}/`, `docs/{source,architecture,adr,acceptance,deployment}/`, `openspec/{specs,changes}/`, `scripts/` and `.github/workflows/`. Use root `compose.yml` and `.env.example`. Block raw data, private app configs, generated exports, dumps and model weights from public Git.

## Contract index

- [Functional rules](../source/functional-rules.md) and [source profiles](../source/dataset-profiles.md)
- [Data ingestion](../source/ingestion.md) and [database](database.md)
- [REST OpenAPI](openapi.json), [API conventions](api-behavior.md), [backend modules](modules.md) and [frontend](frontend.md)
- [Security](security.md), [AI and RAG](ai.md) and [MCP tools](mcp-tools.json)
- [Deployment](../deployment/design.md), [compatibility](compatibility.md) and [acceptance](../acceptance/cases.md)

## Decisions and assumptions

The archive has all required participant files. Private organizer outputs and the separate regulation were not distributed. Team size, VM size and deployment credentials are unknown. Treat the Azure host, image digests, real model behavior and embedding dimension as deployment verification inputs. Use fixed demo identities from FD §3.9 and provision passwords only through private runtime configuration. Preserve nullable request duration and cost-centre history when the source lacks them. Runtime request validation follows §2.9. Historic fixture approver person fields stay unavailable.

The source is ambiguous on the exact business date for provider progress-only completion when its completion date is missing. Use the documented activity date as a proposed evidence-date fallback when available, retain the evidence kind, and surface undated completion as a diagnostic for as-of calculations. Report when this affects acceptance evidence. Use the earliest documented PIFOR target source and do not manufacture a date when all candidate dates are missing. Preserve unknown evidence timestamps for seeded certifications rather than creating a historical actor or time.
