# Specification validation and implementation readiness

> **Two phases in one file.** Everything from here to "Implementation validation (build phase)" is the **specification-phase** review and is superseded where it disagrees with the build section: Java 21, Spring Boot 4.2.0 and Spring AI 2.1.0 are what was built (ADR-010); the Ollama chat and embedding probes below were separate host checks made before the build, not runs of this application's adapter, and no Ollama was available during the build; the 64 OpenSpec tasks were not ticked in `openspec/changes/*`, so `openspec` still reports them open.

The project is ready for specification review and implementation approval. The official OpenSpec CLI validated all 25 active changes with strict mode. The application acceptance suites, full dependency build, cluster deployment and Azure rollouts remain pending.

| Check performed | Observed result |
|---|---|
| Participant archive inventory | One functional design, eight reference datasets and twelve complementary datasets. Inputs inspected from temporary copies and the original archive was preserved. |
| Source coverage | 17 mandatory tests captured with their source Given/When/Then and evidence expectations. The traceability matrix maps shared business rules to modules and cases. |
| OpenSpec | CLI 2.0.0, spec-driven schema, 25 of 25 passed `openspec validate --all --strict --no-interactive`. Accepted baseline and archive contain no changes. 64 implementation tasks are unchecked. |
| REST contract | 55 operations passed OpenAPI 3.1 validation using openapi-spec-validator 0.9.0. |
| MCP contract | 24 tool input/output schemas and example pairs passed JSON Schema draft 2020-12 validation. Authentication, real transport and scope enforcement await implementation. |
| Kubernetes | The manifest templates rendered using `kubectl kustomize infrastructure/kubernetes`. Cluster-side validation and smoke tests await a target, overlay DNS, certificates, secrets and built application images. |
| Ollama chat | Local server 0.40.16, qwen3:14b. Synthetic tool probe invoked the expected function with expected arguments. Separate structured JSON probe matched its schema and requested values. No participant records used. |
| Ollama embeddings | Local nomic-embed-text returned 768 elements for a synthetic string. The selected pgvector design uses 768 for this digest. |

The full [OpenSpec result](acceptance/openspec-validation.json) is preserved with a repository-relative root for portability. The local chat manifest digest was `bdbd181c33f2ed1b31c972991882db3cf4d192569092138a7d29e973cd9debe8`. The embedding manifest digest was `0a109f422b47e3a30ba2b10eca18548e944e8a23073ee3f3e947efcf3c45e59f`. Repeat the probes from the deployed Spring AI adapter and target VM before acceptance. A different embedding digest requires a new dimension probe and reindexing review.

## Decisions for review

- Proposed stack pins include Angular framework 22.3.3, CLI 22.3.1, Java 17, Spring Boot 3.5.16 and Spring AI 1.1.8. The compatibility matrix records which tags, version families and runtime results were verified. Full Maven/npm resolution, supported deployment images and OCI digests require bootstrap verification.
- Treat the HR Team field as the initial department targeting dimension and use a documented observed activity date as the proposed fallback for progress-only provider evidence. Review both assumptions against baseline results. Preserve missing dates and associations as diagnostics.
- The package contains no organizer golden outputs. AT01–AT17 are **NOT RUN**. The baseline and isolated probe results are different evidence and must be recorded independently.
- Existing app scaffold remains in place. Compose, Dockerfiles, Azure scripts and CI workflows are specified for implementation. Kubernetes YAML is a template for review. No cluster or VM resources were provisioned.


## Implementation validation (build phase)

Recorded by the implementation team on synthetic data in a Linux sandbox. No organizer golden outputs were available, so every result below is a self-check, not a comparison against private expected values.

| Check performed | Observed result |
|---|---|
| Backend unit tests | 12 tests, 0 failures: due-today is At Risk, due-yesterday is Non-compliant, warning window boundary (N and N+1 days), completion on the deadline day, future completion ignored, PIFOR first-match priority, date and email parsing. |
| Import of the supplied datasets | 19 adapters COMPLETED, 0 rejected rows. 2361 employees, 4730 learning activities, 385 courses, 9 movements applied. The only diagnostic code is `UNRESOLVED_IDENTITY` (33 rows). Re-running the import replayed 19 of 19 jobs and added no rows. |
| IFCAM synchronization at 2026-12-10 | 1258 rows out: 128 added, 1116 modified, 25 removed. Directory CSV has a UTF-8 BOM, `;` delimiter and 28 columns. Change Report CSV is comma-delimited. A repeat run returns the same run id. Most modifications are manager reassignment (PRM fallback I9000035 when the HR manager is absent from the directory) and job-title differences between HR and the previous directory; not compared with an organizer baseline. |
| KPI sanity | Employee compliance rate 4.18 % (52 of 1244), obligation rate 9.77 % (856 of 8760). These follow the specification formulas (PIFOR obligations for every active person against old registration deadlines) and look low because most deadlines in the data pre-date the reference date. Unverified against expected values. |
| API acceptance smoke (`scripts/smoke.py`) | See [`acceptance/evidence/smoke-report.md`](acceptance/evidence/smoke-report.md). |
| Browser check (Chromium via Playwright) | All 28 role pages render with data; the paid-request chain Employee -> Manager -> Training -> Finance completed through the UI; the assistant answered from tools. |
| Frontend build | `ng build` (production) succeeds. Initial bundle about 386 kB raw, 105 kB transferred. |

### Not verified

- Ollama-phrased answers, tool-calling quality and prompt-injection resistance of a real model (AT12, AT13 model paths).
- Expiry and warning transitions as time advances; only the boundary functions are unit-tested.
- Zero-module learning paths and duplicate completion evidence (AT17 edge cases).
- A clean-room run from a fresh VM, Docker images (`docker build` was not run: no Docker daemon), Compose, Kubernetes and Azure delivery.
- Accessibility beyond structure (labels, roles, skip link, keyboard-reachable controls): no screen-reader or automated axe run.
- Load, concurrency and penetration testing.

### Reading the smoke results

Most smoke checks assert contract and shape (status codes, fields, scope, idempotency), not computed values. "71 PASS" therefore does not mean the numbers were verified. The 4.18 % compliance rate and the IFCAM modify count (1116 of 1258 rows) were **not** diffed against expected values and deserve a field-level review before being trusted: most deadlines pre-date the reference date, and most IFCAM modifications come from manager and job-title differences between HR and the previous directory.

### Session notes

One refresh cookie exists per browser profile. Training and Finance are the same person, so use separate browser profiles to demo both at once; two tabs refreshing simultaneously can invalidate the session family (replay detection).

### IFCAM modified-field breakdown (checked after review)

Of 1116 modified rows, `ManagerExternalId#` changes in 1107 (641 of them to the PRM fallback `I9000035`, because the HR manager has no directory ExternalId) and `PositionTitle` in 1099 (the previous directory carries a generic `Consultant`; HR carries the real job title, e.g. 215 become `Developer Backend`). Both look like faithful applications of the HR-over-directory rule and the fallback, but they have not been compared with organizer expected output.
