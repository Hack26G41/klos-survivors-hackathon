# REST conventions and command rules

The [OpenAPI document](openapi.json) is the source for route, operation, role and DTO shape. The [functional rules](../source/functional-rules.md) govern business semantics. All date-only input uses ISO yyyy-MM-dd. Numeric EUR and hours are decimals in persistence. Null fields mean unavailable when supplied history lacks values. Rates are returned as numeric values with availability and constituent counts. The UI applies documented display precision.

List operations default to page 0, size 25 and allow at most 100. Sort by approved DTO fields with direction `asc` or `desc` and an immutable ID tie-breaker. Each feature explicitly allowlists sortable fields. Scope precedes filters, totals, sorts and pagination. Unknown sort/query parameters return 400. Date range is inclusive where the dataset contract defines activity selection. Reports identify deterministic filters, revision and dataset coverage. Optimize report output rows through the same query service as dashboards and protect file downloads with resource checks.

Use `application/problem+json` with stable machine codes and correlation ID. Validation fails with 400 for malformed input, 422 for well-formed invalid business combinations, 409 for stale revisions and unauthorized ordering conflicts, 403 for denied actions and 404 for absent or non-visible objects. Avoid cross-scope distinctions and exception detail in errors. Use a typed audit detail when appropriate. For retrieval, expected absence is a scoped empty result or explicit unavailable state.

| Command family | Invariants and business errors |
|---|---|
| Login, refresh, logout | Validate allowed selected role, credentials, cookie rotation and revocation. Protect cookie commands with approved origin/CSRF. |
| Catalogue | Title, description, category, duration, cost, provider, URL validation per FD. Historical import may keep missing optional fields. Active entries require supplied safe URI and provider. Use `If-Match` on edits and distinguish REQUIRED_FIELDS_MISSING, INVALID_URL and STALE_VERSION. Do not fetch or fabricate external URLs. |
| Assignment and recommendations | Validate EMPLOYEE, BU, DEPARTMENT or HR ROLE targets for Training. Manager targets only explicit direct-report employees. Mandatory date required. Accept all versus explicit nonempty IDs is exclusive. No cross-scope target promotion. Active free check required on voluntary enrolment. Existing course obligations still allow evidence after course deactivation. |
| Workflow | Course or certification reference is exclusive. Nonnegative EUR cost, required duration and justification on new requests. Paid determined from validated cost. Decide only at the current stage with current actor and version. Reject terminal actions and out-of-stage decisions. Implementation is an analytics projection from explicitly linked observed activity. |
| Certifications | Evidence reference is required, dates ordered, Training validates/rejects. Renewal links to same person's qualifying parent with no cycles. Preserve historical dates and events. |
| Configuration | Versioned compare-and-set, nonnegative warning periods, valid interval, business references and mappings. Reject attempts to alter fixed IFCAM schema or stages. Metric endpoints show coherent revision while rebuilding. |
| Import and IFCAM | Validate source allowlist, parse limits and compatible revision. Return job/run ID at submission and use diagnostic/status endpoints to inspect current or final results. Reject original file modification. |
| Notifications | Read is idempotent and owner/scope restricted. Manager reminders require accessible direct report and applicable obligation. Retain the event and protect unchanged replay. |
| AI | User-selected conversation must match verified user and current role. Cancellation returns persisted state. Retry requires permitted checkpoint and still-authorized conversation. Return explicit AI_UNAVAILABLE if the model fails. |

Persist idempotency keys per actor, role and operation with request hash. A key replay with different arguments fails with 409. Imported workflow and data staging use source-key mechanisms independently. Public client generators should use stable operation IDs and keep authentication state in an interceptor. Internal MCP mappings use authenticated service-to-service requests and a separate connector.

Example request to `POST /api/v1/approvals` for the current authorized stage:

```json
{"requestId":"00000000-0000-4000-8000-000000000001","decision":"APPROVED","version":2}
```

A stage conflict returns 409 with `code=APPROVAL_STAGE_MISMATCH`; the response must remain scoped. All examples represent illustrative protocol data.
