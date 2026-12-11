# Verification strategy and evidence plan

| Layer | Scope and evidence |
|---|---|
| JUnit 5 and Mockito | Status/deadline truth tables, identity conflicts, provider parsers, integer/decimal boundaries, request transitions and certification chains. Assert pure services independent of wall clock and model text. |
| Spring Boot Test + Testcontainers | Flyway from empty DB and snapshot, pgvector migration, source idempotency, exact CSV encoding and order, atomic approvals, outbox dedupe and access filters across data paths. |
| REST and MCP | Validate schema and errors, stage conflicts, resource authorization, delegation expiry and no token/role crossing, allowed scopes and approved tools. Record sanitized request/response pairs. |
| RAG and orchestration | Fake responses exercise unsupported fact suppression, bounded waits, replay/cancel, source instructions, no role escalation, precedence and unavailable model. Real Ollama tests check actual tool calling, structured output, dimension and model outage response. |
| Angular and Playwright | Role navigation, accessible controls, errors/empty views, persistent changes after reload, authorization and match to deterministic results. Capture screenshots and traces with test-only identities. |
| Deployment | Clean startup/health, private ports, certificate, durable volumes, restore, rollback and manifest checks. Retain image digests and command status. |

Run cases in [cases.md](cases.md) from the initialized snapshot. Save provider coverage, normalized counts, IFCAM CSV and report, compliance and KPI baseline hashes, role membership, config and input manifest. Clone once per destructive suite or reset clone from snapshot between cases needing a common baseline. AT02 starts with clean import state as specified. Keep acceptance mutations and audit in the test clone. Restore baseline into the final comparison environment, rerun calculations with the same parameters and compare against saved participant baseline. Organizer comparisons are possible only when the organizer supplies access to its private expectations. Save test and baseline evidence separately.

Use the [traceability matrix](traceability.md) as the case index. The final execution record has case ID, actor and selected role, environment/revision, start/end timestamps, expected outcome, observed outcome, status PASS/FAIL/BLOCKED/NOT RUN, sanitized evidence URIs and known limitations. Include exact dates/identifiers/counts and documented precision, and compare AI factual values and scope rather than prose. Baseline initialization and AT01–AT17 all remain NOT RUN during specification review.
