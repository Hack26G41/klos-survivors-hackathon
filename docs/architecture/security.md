# Security and access scope

| Capability | EMPLOYEE | MANAGER | TRAINING | FINANCE |
|---|---|---|---|---|
| Population, history, platform access, paths | Own | Current direct reports as needed for learning views | Company | Deny |
| Catalogue | Active search/details and authorized history | Active search/details and team history | Manage and search | Deny |
| Assignments | Own read and free voluntary enrolment | Assign to current reports and view team assignments | Individual and bulk | Deny |
| Recommendations and reminders | Own accept one/all | Recommend and remind direct reports | Read in authorized company support views | Deny |
| Requests and approvals | Own submit/read | Own current report stage | Training stage, company request oversight and configuration | Relevant paid Finance stage/history, minimal request detail |
| Certification | Own register and renew | Read scoped learning status | Validate | Relevant paid request data only |
| Compliance, dashboards and exports | Own dashboard | Direct reports and scoped reports | Company, BU, population and employee | Deny |
| Import, IFCAM and configuration | Deny | Deny | Manage | Deny |
| Audit | Deny standalone audit | Authorized report/decision evidence | Company as required | Relevant decision history only |
| Assistant, RAG and MCP | Authorized own learning/public catalogue | Team and catalogue | Company training operations | Deny |
| Notification | Own and selected role | Own and selected role | Own and selected role | Own paid-workflow messages |

Use Spring Security JWT with expiry 10 minutes and issuer, audience, session ID and exactly one verified role. Resolve current role membership and session revocation on every protected request. Hash passwords with an adaptive encoder. Refresh uses an HttpOnly Secure SameSite cookie, opaque random rotating token hashed at rest, session family replay detection, Origin and CSRF validation on cookie endpoints. Logout revokes server session and clears cookies. Set same-origin CORS policy, security headers, CSP, HSTS and request size/rate limits. Keep bearer token in frontend memory. Explicit role switch creates a fresh session context, aborts active UI subscriptions and clears prior scoped client state. Demo mode is disabled by default, uses private injection of credentials, and binds exact identities from FD §3.9.

`AuthorizationService` resolves scope at controller, application and query boundaries. Scope policy receives verified principal plus current HR relations and uses resource predicates in SQL before filtering/pagination. IDs are resource selectors. Unauthorized foreign objects return a scope-safe 404 where enumeration is a concern. Finance views project only paid workflow fields. An IFCAM fallback never enters the manager relation. Verify self, direct report, indirect report, outsider, cross-role conversation, paid/unpaid and deactivated-session cases on every channel, including guessed valid resource IDs. Audit deny outcomes without logging secrets, raw prompts or unauthorized content.

For MCP use internal TLS with mutual service authentication and short-lived per-invocation signed delegation. Bind audience, user/session/role, tool name, request ID and expiry. The gateway issues a separate backend-audience token constrained to the same call and passes both caller service identity and delegation. Backend validates both identities and recomputes scope. Bootstrap discovery has a service-only metadata credential. Bind MCP sessions to service identity and isolate user context per HTTP invocation. Request middleware supplies delegation outside model schemas. Disable automatic publication of uncontrolled tool callbacks. Block private paths in Nginx by exact routing allowlist and restrict network connectivity. Audit tool name, actor, role, outcome, duration, call ID and evidence references with redacted input.
