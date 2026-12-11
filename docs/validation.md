# Specification validation and implementation readiness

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
