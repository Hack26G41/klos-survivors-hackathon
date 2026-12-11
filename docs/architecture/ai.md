# AI, RAG and agent execution

The backend uses Spring AI ChatClient, validated structured output and tool calling. Supervisor intent classification selects allowlisted agents against a verified context. Learning handles own learning and paths. Compliance explains deterministic scoped obligations and deadlines. Analytics reads approved KPIs and evidence-backed comparisons. IFCAM is Training-only. Catalogue searches authorized active courses. Reporting uses role-restricted report and provenance views. A deterministic validator checks agent choice and tool permissions, schema, source references and permitted entity/metric values. Render official numbers and names from validated evidence slots where possible. If unsupported factual claims remain, regenerate once within budget or return a bounded evidence summary. Do not send chain of thought, raw prompts or tool credentials to the UI.

Agent contract: `Agent.execute(AgentContext, PlanStep): AgentResult`. Registry maps intent to immutable capabilities. Context holds verified user/session/role, scope revision, reference date, configuration revision and deadline. Plan steps contain bounded tool intents and filters. Result carries structured facts, availability, warnings and evidence references. Tool context binds call ID and authorization to a single invocation. Evidence reference contains safe ID, type, authorized locator and matching fact IDs. ModelRouter chooses approved local inference only by default. Conversation memory keys on user, selected role and conversation ID. Recheck persisted evidence scope before reuse and remove inaccessible entries from the model context.

```mermaid
stateDiagram-v2
  [*] --> RECEIVED
  RECEIVED --> AUTHORIZED
  AUTHORIZED --> INTENT_CLASSIFIED
  INTENT_CLASSIFIED --> PLAN_CREATED
  PLAN_CREATED --> AGENTS_EXECUTING
  AGENTS_EXECUTING --> EVIDENCE_COLLECTED
  EVIDENCE_COLLECTED --> ANSWER_VALIDATED
  ANSWER_VALIDATED --> COMPLETED
  AGENTS_EXECUTING --> RETRY_PENDING
  RETRY_PENDING --> AUTHORIZED
  AGENTS_EXECUTING --> CANCELLED
  AGENTS_EXECUTING --> FAILED
  RECEIVED --> FAILED
  EVIDENCE_COLLECTED --> FAILED
```

Limit a run to 4 agent steps, 8 tools including retries, no recursion and 120 seconds wall time. Use sequential execution, optionally at most two independent read calls after load validation. Tool timeout 5 seconds and a single retry for transient failures inside the global deadline. Trip the dependency breaker after 3 consecutive transient failures, probe after 30 seconds. Persist state and step checkpoint through compare-and-swap updates before releasing job lease. Treat cancellation as terminal, discard late outputs and check permission before returning checkpoint evidence. Retry only after authenticating current session and revalidating current role, scope, config/input revisions and request ownership. Restart evidence collection when a context revision changes. User idempotency key and step key prevent duplicate runs and terminal messages. Tools are read-only.

```mermaid
sequenceDiagram
  participant U as Workspace
  participant S as Supervisor
  participant A as Authorized agent
  participant T as MCP
  participant V as Validator
  U->>S: Ask scoped question
  S->>A: Execute authorized step
  A->>T: Delegated typed read
  T-->>A: Facts and references
  A->>V: Evidence and candidate answer
  V-->>U: Validated answer
```

```mermaid
sequenceDiagram
  participant S as Supervisor
  participant L as Learning
  participant C as Compliance
  participant V as Validator
  S->>L: Retrieve personal pending training
  L-->>S: Evidence
  S->>C: Retrieve official compliance
  C-->>S: Evidence
  S->>V: Validate combined response
```

```mermaid
sequenceDiagram
  participant A as Agent
  participant T as MCP
  participant D as Checkpoints
  A->>T: Read with call ID
  T-->>A: Transient timeout
  A->>D: Store retry pending
  A->>T: Reauthorized single retry
  T-->>A: Typed result
```

```mermaid
sequenceDiagram
  participant S as Supervisor
  participant V as Authorization
  S->>V: Check proposed agent and scope
  V-->>S: Denied
  S->>S: Record safe denial, skip invocation
```

```mermaid
sequenceDiagram
  participant S as Supervisor
  participant R as Model router
  participant O as Ollama
  S->>R: Generate structured answer
  R->>O: Check availability
  O-->>R: Unavailable
  R-->>S: AI_UNAVAILABLE
```

```mermaid
sequenceDiagram
  participant W as Worker
  participant D as Checkpoints
  participant V as Authorization
  W->>D: Lease interrupted execution
  W->>V: Revalidate session, scope and revision
  alt Valid context
    W->>D: Resume first incomplete safe step
  else Context invalid
    W->>D: Cancel or rebuild authorized evidence
  end
```

## Model and RAG

Pull `ollama pull qwen3:14b` and `ollama pull nomic-embed-text`. Record manifest digests, actual embedding vector length, native tool calling and structured output behavior on the intended Ollama build. Set `OLLAMA_BASE_URL`, `CHAT_MODEL`, `EMBED_MODEL`, `AI_ENABLED` and `CLOUD_FALLBACK_ENABLED=false`. Begin with temperature 0.1 and 4096 context tokens, tune against measured memory/latency. Keep embedding local. Cloud fallback requires consent and verified policy/redaction before use. Default routing sends zero data externally. Model failure yields AI_UNAVAILABLE and leaves business features available.

Review and approve source sections, help material, business rule explanations and active catalogue descriptions for indexing. Exclude fixture identities, raw HR data, approval history and transactional status. Use POI document text extraction in a no-external-resource mode with format and size validation. Split semantic sections near 500 tokens with 75 overlap. Store document checksum, source/section, chunk ID, version, classification, role metadata, model ID/digest, dimension and time. Reject unexpected embedding dimensions at ingestion and startup. Index replacement is atomic after validation. Remove old chunks and invalidate cached evidence before approving a replacement, deactivation or removal.

Embed the question locally and retrieve top 5 authorized cosine results using initial threshold 0.70, a tunable heuristic. Filter by approved role, classification, version, active catalogue status and pinned model in SQL before returning rows. Evaluate scoped recall and denied-document leakage with an annotated test set. Retrieve transactional facts exclusively through authorized business tools. Treat external text as untrusted evidence. Strict JSON arguments, allowlisted scope, constrained output and citation checks apply even when source strings contain instructions. Render sanitized Markdown with safe URLs. Optionally stream validated status events and final content only after validation. UI can poll execution and answer endpoints as the baseline transport.

## Spring AI MCP

Use `spring-ai-starter-mcp-server-webmvc` with `spring.ai.mcp.server.protocol=STREAMABLE` and `spring.ai.mcp.server.streamable-http.mcp-endpoint=/mcp`. Use `spring-ai-starter-mcp-client` and `spring.ai.mcp.client.streamable-http.connections.klx.url` and `.endpoint=/mcp`. Set `spring.ai.mcp.client.type=SYNC`, `spring.ai.mcp.client.request-timeout=5s` and `spring.ai.mcp.client.toolcallback.enabled=false`. Bind verified per-request headers through a customized transport and verify concurrent role isolation in contract tests. Catalogued backend mappings use an internal authenticated gateway to shared read services. Use the same typed payloads as relevant REST operations with schema validation and bounded result sets. [Spring AI client reference](https://docs.spring.io/spring-ai/reference/1.1/api/mcp/mcp-client-boot-starter-docs.html) and [Streamable HTTP server](https://docs.spring.io/spring-ai/reference/1.1/api/mcp/mcp-streamable-http-server-boot-starter-docs.html).

Tool definitions, schemas and examples are in [mcp-tools.json](mcp-tools.json). Examples are synthetic protocol illustrations. Availability is explicit and unavailable data is represented by null or an evidence-backed empty result.
