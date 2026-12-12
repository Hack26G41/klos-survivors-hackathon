package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

/** Paid-training request workflow: Manager -> Training -> Finance (paid only). Any rejection is terminal. */
@RestController
@RequestMapping("/api/v1")
public class WorkflowController {
    private final DataService data; private final ScopeService scope; private final JdbcTemplate jdbc; private final TransactionTemplate tx;
    private final AuditService audit; private final NotificationService notes; private final Idempotency idem;
    private final DelegationService delegations; private final SettingsService settings;

    public WorkflowController(DataService data, ScopeService scope, JdbcTemplate jdbc, TransactionTemplate tx, AuditService audit, NotificationService notes, Idempotency idem, DelegationService delegations, SettingsService settings) {
        this.data = data; this.scope = scope; this.jdbc = jdbc; this.tx = tx; this.audit = audit; this.notes = notes; this.idem = idem; this.delegations = delegations; this.settings = settings;
    }

    public static final String SLA_KEY = "approval_sla_days";
    public int slaDays() { return Math.max(1, settings.getInt(SLA_KEY, 3)); }

    /** Requests visible to the caller. Finance sees only paid requests at or past the Finance stage, in minimal form. */
    private List<Request> visibleRequests(Caller c, Snapshot s) {
        List<Request> out = new ArrayList<>();
        for (Request r : s.requests.values()) {
            boolean ok = switch (c.role()) {
                case "EMPLOYEE" -> r.employeeId().equals(c.employeeId());
                case "MANAGER" -> s.isDirectReport(c.employeeId(), r.employeeId()) || delegatedFor(c, r, s) != null;
                case "TRAINING" -> true;
                case "FINANCE" -> r.paid() && (("FINANCE".equals(r.stage())) || r.decisions().stream().anyMatch(d -> d.role().equals("FINANCE")));
                default -> false;
            };
            if (ok) out.add(r);
        }
        return out;
    }

    @GetMapping("/training-requests")
    public Page<Map<String, Object>> list(Caller c, @RequestParam(required = false) String state, @RequestParam(required = false) String stage, @RequestParam(required = false) Boolean actionable,
                                          @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        Snapshot s = data.get();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Request r : visibleRequests(c, s)) {
            if (state != null && !state.equalsIgnoreCase(r.state())) continue;
            if (stage != null && !stage.equalsIgnoreCase(String.valueOf(r.stage()))) continue;
            if (Boolean.TRUE.equals(actionable) && !(c.role().equals(String.valueOf(r.stage())) && "PENDING".equals(r.state()))) continue;
            rows.add(decorate(Views.request(r, s, c.is("FINANCE")), r, s, c));
        }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("requestDate"))).reversed().thenComparing(m -> String.valueOf(m.get("id"))));
        return Page.of(rows, page, size);
    }

    @GetMapping("/training-requests/{id}")
    public Map<String, Object> get(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        Snapshot s = data.get();
        Request r = visibleRequests(c, s).stream().filter(x -> x.requestId().equals(id)).findFirst().orElse(null);
        if (r == null) { audit.deny(c, "READ_DENIED", "training_request", id); throw ApiException.notFound(); }
        return decorate(Views.request(r, s, c.is("FINANCE")), r, s, c);
    }

    public record TrainingRequestBody(String courseId, String certificationId, BigDecimal costEur, BigDecimal durationHours, String justification, String costCenter) {}

    @PostMapping("/training-requests")
    public Map<String, Object> create(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody TrainingRequestBody b) {
        c.require("EMPLOYEE");
        return idem.run(c, "request", key, b, () -> createRequest(c, b, null));
    }

    Map<String, Object> createRequest(Caller c, TrainingRequestBody b, String certId) {
        Map<String, String> f = new LinkedHashMap<>();
        boolean hasCourse = b.courseId() != null && !b.courseId().isBlank(), hasCert = certId != null || (b.certificationId() != null && !b.certificationId().isBlank());
        if (hasCourse == hasCert) f.put("courseId", "Provide exactly one of courseId or certificationId");
        if (b.costEur() == null) f.put("costEur", "required"); else if (b.costEur().signum() < 0) f.put("costEur", "must be >= 0");
        if (b.durationHours() == null) f.put("durationHours", "required"); else if (b.durationHours().signum() < 0) f.put("durationHours", "must be >= 0");
        if (b.justification() == null || b.justification().isBlank()) f.put("justification", "required");
        if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Request is invalid", f);
        Snapshot s = data.get();
        if (hasCourse) {
            Course course = s.courses.get(b.courseId());
            if (course != null && course.suspended()) throw ApiException.invalid("COURSE_SUSPENDED", "This offer is suspended and cannot be requested");
            if (course == null || !course.active()) throw ApiException.invalid("COURSE_INACTIVE", "Course unknown or not active");
            // Nothing to pay means nothing to approve: a free course is enrolled directly. A declared cost (an exam, an external session) still goes through approval.
            if (LearningController.isFree(course) && b.costEur().signum() == 0) throw ApiException.invalid("COURSE_IS_FREE", "Free courses need no approval: enrol directly");
        } else {
            String cid = certId != null ? certId : b.certificationId();
            boolean mine = s.certs.stream().anyMatch(x -> x.certId().equals(cid) && x.employeeId().equals(c.employeeId()));
            if (!mine) throw ApiException.notFound();
        }
        String rid = nextRequestId();
        boolean paid = b.costEur().signum() > 0;
        tx.executeWithoutResult(st -> {
            jdbc.update("insert into training_request(request_id, employee_id, course_id, certification_id, request_date, cost_eur, duration_hours, justification, cost_center, state, current_stage, paid, source) values (?,?,?,?,?,?,?,?,?, 'PENDING','MANAGER',?, 'APP')",
                    rid, c.employeeId(), hasCourse ? b.courseId() : null, hasCert ? (certId != null ? certId : b.certificationId()) : null, s.config.referenceDate(), b.costEur(), b.durationHours(), b.justification().strip(), b.costCenter(), paid);
            audit.record(c, "REQUEST_SUBMITTED", "training_request", rid, null, Map.of("paid", paid, "costEur", b.costEur()));
            Emp e = s.emp(c.employeeId());
            if (!DataService.hasActiveManager(s, c.employeeId(), s.config.referenceDate())) {
                // no manager to approve: the request waits for Training (see DataService), so Training is told
                for (UUID u : usersWithRole("TRAINING")) if (!u.equals(c.employeeId())) notes.notify(u, "TRAINING", "APPROVAL_STEP", "Approval needed (no manager on record): " + (e == null ? "" : e.name()), "Request " + rid, "training_request", rid, "STEP:" + rid + ":TRAINING");
            } else if (e != null && e.managerId() != null) {
                notes.notify(e.managerId(), "MANAGER", "APPROVAL_STEP", "Approval needed: " + e.name(), "Request " + rid, "training_request", rid, "STEP:" + rid + ":MANAGER");
                for (UUID dlg : delegations.activeDelegates(e.managerId())) notes.notify(dlg, "MANAGER", "APPROVAL_STEP", "Approval needed (delegated): " + e.name(), "Request " + rid, "training_request", rid, "STEP:" + rid + ":MANAGER:" + dlg);
            }
        });
        data.invalidate();
        return Views.request(data.get().requests.get(rid), data.get(), false);
    }

    private synchronized String nextRequestId() {
        Integer n = jdbc.queryForObject("select coalesce(max(substr(request_id,2)::int),0)+1 from training_request where request_id ~ '^R[0-9]+$'", Integer.class);
        return String.format("R%03d", n);
    }

    /** The requester may take back their own request while it is still pending. */
    @PostMapping("/training-requests/{id}/withdraw")
    public Map<String, Object> withdraw(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE");
        Snapshot s = data.get();
        Request r = s.requests.get(id);
        if (r == null || !r.employeeId().equals(c.employeeId())) { audit.deny(c, "WITHDRAW_DENIED", "training_request", id); throw ApiException.notFound(); }
        if (!"PENDING".equals(r.state())) throw ApiException.conflict("REQUEST_TERMINAL", "The request is already " + r.state());
        tx.executeWithoutResult(st -> {
            int n = jdbc.update("update training_request set state = 'WITHDRAWN', current_stage = null, version = version + 1 where request_id = ? and version = ? and state = 'PENDING'", id, r.version());
            if (n == 0) throw ApiException.conflict("STALE_VERSION", "The request changed; reload and retry");
            audit.record(c, "REQUEST_WITHDRAWN", "training_request", id, Map.of("state", r.state(), "stage", String.valueOf(r.stage())), Map.of("state", "WITHDRAWN"));
        });
        data.invalidate();
        Snapshot s2 = data.get();
        return decorate(Views.request(s2.requests.get(id), s2, false), s2.requests.get(id), s2, c);
    }

    public record DecisionBody(String requestId, String decision, Integer version, String comment) {}

    @GetMapping("/approvals")
    public Page<Map<String, Object>> decisions(Caller c, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("MANAGER", "TRAINING", "FINANCE");
        Snapshot s = data.get();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Request r : visibleRequests(c, s))
            for (Decision d : r.decisions()) {
                if (c.is("FINANCE") && !d.role().equals("FINANCE")) continue;
                if (c.is("MANAGER") && false) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("requestId", r.requestId()); m.put("sequence", d.sequence()); m.put("role", d.role()); m.put("decision", d.decision()); m.put("date", d.date());
                m.put("employeeName", s.emp(r.employeeId()) == null ? null : s.emp(r.employeeId()).name()); m.put("costEur", r.cost());
                rows.add(m);
            }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("date"))).reversed().thenComparing(m -> String.valueOf(m.get("requestId"))));
        return Page.of(rows, page, size);
    }

    @PostMapping("/approvals")
    public Map<String, Object> decide(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody DecisionBody b) {
        c.require("MANAGER", "TRAINING", "FINANCE");
        return idem.run(c, "decide", key, b, () -> doDecide(c, b));
    }

    private Map<String, Object> doDecide(Caller c, DecisionBody b) {
        if (b.requestId() == null || b.decision() == null || !(b.decision().equals("APPROVED") || b.decision().equals("REJECTED")))
            throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "requestId and decision (APPROVED|REJECTED) are required");
        String reason = b.comment() == null ? null : b.comment().strip();
        if (b.decision().equals("REJECTED") && (reason == null || reason.length() < 3))
            throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "REASON_REQUIRED", "A reason is required when rejecting a request", Map.of("comment", "required"));
        if (reason != null && reason.length() > 1000) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "The comment is limited to 1000 characters", Map.of("comment", "too_long"));
        Snapshot s = data.get();
        Request r = s.requests.get(b.requestId());
        if (r == null || !canDecideVisible(c, r, s)) { audit.deny(c, "DECISION_DENIED", "training_request", String.valueOf(b.requestId())); throw ApiException.notFound(); }
        if (!"PENDING".equals(r.state())) throw ApiException.invalid("REQUEST_TERMINAL", "The request is already " + r.state());
        if (!c.role().equals(r.stage())) { audit.deny(c, "DECISION_STAGE_MISMATCH", "training_request", r.requestId()); throw ApiException.conflict("APPROVAL_STAGE_MISMATCH", "The request is not at the " + c.role() + " stage"); }
        if (b.version() == null || b.version() != r.version()) throw ApiException.conflict("STALE_VERSION", "The request changed; reload and retry");
        if (r.employeeId().equals(c.employeeId())) throw ApiException.forbidden();
        String configured = c.is("TRAINING") ? s.config.trainingApprover() : c.is("FINANCE") ? s.config.financeApprover() : null;
        if (configured != null && !configured.isBlank()) {
            Emp me = s.emp(c.employeeId());
            if (me == null || !configured.equalsIgnoreCase(String.valueOf(me.display()))) throw ApiException.forbidden();
        }
        UUID onBehalf = delegatedFor(c, r, s);
        List<String> stages = r.paid() ? List.of("MANAGER", "TRAINING", "FINANCE") : List.of("MANAGER", "TRAINING");
        int idx = stages.indexOf(r.stage());
        String newState; String nextStage;
        if (b.decision().equals("REJECTED")) { newState = "REJECTED"; nextStage = null; }
        else if (idx == stages.size() - 1) { newState = "APPROVED"; nextStage = null; }
        else { newState = "PENDING"; nextStage = stages.get(idx + 1); }
        tx.executeWithoutResult(st -> {
            int n = jdbc.update("update training_request set state = ?, current_stage = ?, version = version + 1 where request_id = ? and version = ? and state = 'PENDING'", newState, nextStage, r.requestId(), r.version());
            if (n == 0) throw ApiException.conflict("STALE_VERSION", "The request changed; reload and retry");
            // The final approval of a course gives the approved assignment (FD 2.9). Voluntary: it never adds a compliance obligation.
            if (newState.equals("APPROVED") && r.courseId() != null) jdbc.update("""
                insert into training_assignment(id, employee_id, course_id, type, assigned_date, actor, origin)
                select ?, ?, ?, 'VOLUNTARY', ?, ?, ? where not exists
                  (select 1 from training_assignment where employee_id = ? and course_id = ? and state = 'ACTIVE' and type <> 'RECOMMENDED')""",
                    UUID.randomUUID(), r.employeeId(), r.courseId(), s.config.referenceDate(), c.id() + ":" + c.role(), "REQUEST:" + r.requestId(), r.employeeId(), r.courseId());
            jdbc.update("insert into approval_decision(request_id, sequence, role, decision, decision_date, actor_employee_id, comment, on_behalf_of) values (?,?,?,?,?,?,?,?)",
                    r.requestId(), r.decisions().size() + 1, c.role(), b.decision(), s.config.referenceDate(), c.employeeId(), reason == null || reason.isEmpty() ? null : reason, onBehalf);
            audit.record(c, "REQUEST_" + b.decision(), "training_request", r.requestId(), Map.of("state", r.state(), "stage", r.stage()), Map.of("state", newState, "stage", String.valueOf(nextStage), "comment", String.valueOf(reason), "onBehalfOf", String.valueOf(onBehalf)));
            String who = s.emp(r.employeeId()) == null ? "" : s.emp(r.employeeId()).name();
            if (nextStage != null) {
                for (UUID u : usersWithRole(nextStage)) notes.notify(u, nextStage, "APPROVAL_STEP", "Approval needed: " + who, "Request " + r.requestId(), "training_request", r.requestId(), "STEP:" + r.requestId() + ":" + nextStage);
            }
            String type = newState.equals("APPROVED") ? "REQUEST_APPROVED" : newState.equals("REJECTED") ? "REQUEST_REJECTED" : "REQUEST_PROGRESS";
            String title = newState.equals("PENDING") ? c.role() + " approved your request " + r.requestId() : "Your request " + r.requestId() + " was " + newState.toLowerCase();
            notes.notify(r.employeeId(), "EMPLOYEE", type, title, newState.equals("REJECTED") ? "Reason: " + reason : null, "training_request", r.requestId(), "DECISION:" + r.requestId() + ":" + (r.decisions().size() + 1));
        });
        data.invalidate();
        Snapshot s2 = data.get();
        return decorate(Views.request(s2.requests.get(r.requestId()), s2, c.is("FINANCE")), s2.requests.get(r.requestId()), s2, c);
    }

    // ------------------------------------------------------------------ SLA, decisions with reasons, delegation markers
    public static long waitingDays(Request r, Snapshot s) {
        if (!"PENDING".equals(r.state())) return 0;
        java.time.LocalDate since = r.decisions().isEmpty() ? r.date() : r.decisions().get(r.decisions().size() - 1).date();
        return since == null ? 0 : Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(since, s.config.referenceDate()));
    }

    private Map<String, Object> decorate(Map<String, Object> m, Request r, Snapshot s, Caller c) {
        long w = waitingDays(r, s); int sla = slaDays();
        m.put("waitingDays", w); m.put("slaDays", sla); m.put("escalated", "PENDING".equals(r.state()) && w >= sla);
        UUID dl = delegatedFor(c, r, s);
        m.put("delegated", dl != null);
        if (dl != null && s.emp(dl) != null) m.put("onBehalfOf", s.emp(dl).name());
        boolean minimal = c.is("FINANCE");
        List<Map<String, Object>> ds = new ArrayList<>();
        for (Decision d : r.decisions()) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("sequence", d.sequence()); x.put("role", d.role()); x.put("decision", d.decision()); x.put("date", String.valueOf(d.date())); if (!minimal || "FINANCE".equals(d.role())) x.put("comment", d.comment());
            if (!minimal) {
                x.put("actorName", d.actor() == null || s.emp(d.actor()) == null ? null : s.emp(d.actor()).name());
                x.put("onBehalfOf", d.onBehalfOf() == null || s.emp(d.onBehalfOf()) == null ? null : s.emp(d.onBehalfOf()).name());
            }
            ds.add(x);
        }
        m.put("decisions", ds);
        return m;
    }

    /** Scheduled/explicit escalation: notifies the next approver role about requests waiting longer than the SLA. Decision rights do not change. */
    public int escalate() {
        Snapshot s = data.get(); int sla = slaDays(), n = 0;
        for (Request r : s.requests.values()) {
            if (!"PENDING".equals(r.state()) || r.stage() == null || waitingDays(r, s) < sla) continue;
            String next = switch (r.stage()) { case "MANAGER" -> "TRAINING"; case "TRAINING" -> r.paid() ? "FINANCE" : "TRAINING"; default -> "TRAINING"; };
            String who = s.emp(r.employeeId()) == null ? "" : s.emp(r.employeeId()).name();
            for (UUID u : usersWithRole(next))
                n += notes.notify(u, next, "APPROVAL_ESCALATED", "Escalated: " + r.requestId() + " waiting " + waitingDays(r, s) + " days at " + r.stage(), who, "training_request", r.requestId(), "ESCALATE:" + r.requestId() + ":" + r.stage());
        }
        return n;
    }

    public record SlaBody(Integer days) {}

    @GetMapping("/approvals/sla")
    public Map<String, Object> sla(Caller c) { c.require("MANAGER", "TRAINING", "FINANCE"); return Map.of("days", slaDays()); }

    @PutMapping("/approvals/sla")
    public Map<String, Object> setSla(Caller c, @RequestBody SlaBody b) {
        c.require("TRAINING");
        if (b == null || b.days() == null || b.days() < 1 || b.days() > 60) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "days must be between 1 and 60", Map.of("days", "range"));
        int before = slaDays(); settings.put(SLA_KEY, String.valueOf(b.days()), c.id());
        audit.record(c, "SLA_CHANGED", "approval_sla", "days", Map.of("days", before), Map.of("days", b.days()));
        return Map.of("days", b.days());
    }

    // ------------------------------------------------------------------ bulk approve (zero cost)
    public record BulkDecision(List<String> requestIds) {}

    @PostMapping("/approvals/bulk")
    public Map<String, Object> bulkApprove(Caller c, @RequestBody BulkDecision b) {
        c.require("MANAGER", "TRAINING", "FINANCE");
        if (b == null || b.requestIds() == null || b.requestIds().isEmpty() || b.requestIds().size() > 100) throw ApiException.invalid("VALIDATION_FAILED", "Between 1 and 100 request ids are required");
        List<Map<String, Object>> results = new ArrayList<>(); int ok = 0;
        for (String id : new LinkedHashSet<>(b.requestIds())) {
            Map<String, Object> r = new LinkedHashMap<>(); r.put("requestId", id);
            try {
                Request q = data.get().requests.get(id);
                if (q == null || !canDecideVisible(c, q, data.get())) throw ApiException.notFound();
                if (q.paid() || (q.cost() != null && q.cost().signum() != 0)) throw ApiException.invalid("NOT_ZERO_COST", "Only zero-cost requests can be approved in bulk");
                doDecide(c, new DecisionBody(id, "APPROVED", q.version(), null));
                r.put("ok", true); ok++;
            } catch (ApiException e) { r.put("ok", false); r.put("code", e.code); r.put("message", e.getMessage()); }
            catch (RuntimeException e) { r.put("ok", false); r.put("code", "INTERNAL"); r.put("message", "Could not process this request"); }
            results.add(r);
        }
        audit.record(c, "REQUEST_BULK_APPROVED", "training_request", "bulk", null, Map.of("requested", b.requestIds().size(), "approved", ok));
        return Map.of("approved", ok, "failed", results.size() - ok, "results", results);
    }

    // ------------------------------------------------------------------ comment thread
    public record CommentBody(String body) {}

    private Request visibleRequest(Caller c, String id) {
        Snapshot s = data.get();
        Request r = visibleRequests(c, s).stream().filter(x -> x.requestId().equals(id)).findFirst().orElse(null);
        if (r == null) { audit.deny(c, "READ_DENIED", "training_request", id); throw ApiException.notFound(); }
        return r;
    }

    @GetMapping("/training-requests/{id}/comments")
    public List<Map<String, Object>> comments(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        visibleRequest(c, id);
        Snapshot s = data.get();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var row : jdbc.queryForList("select id, author_employee_id, author_role, body, created_at from request_comment where request_id = ? order by created_at, id", id)) {
            if (c.is("FINANCE") && !"FINANCE".equals(row.get("author_role"))) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.get("id")); m.put("role", row.get("author_role")); m.put("body", row.get("body")); m.put("createdAt", row.get("created_at").toString());
            Emp a = s.emp((UUID) row.get("author_employee_id"));
            m.put("author", c.is("FINANCE") && !"FINANCE".equals(row.get("author_role")) ? row.get("author_role") : (a == null ? null : a.name()));
            m.put("mine", c.employeeId().equals(row.get("author_employee_id")));
            out.add(m);
        }
        return out;
    }

    @PostMapping("/training-requests/{id}/comments")
    public Map<String, Object> addComment(Caller c, @PathVariable String id, @RequestBody CommentBody b) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        Request r = visibleRequest(c, id);
        String body = b == null || b.body() == null ? "" : b.body().strip();
        if (body.isEmpty() || body.length() > 1000) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "A comment of 1 to 1000 characters is required", Map.of("body", body.isEmpty() ? "required" : "too_long"));
        UUID cid = UUID.randomUUID();
        Snapshot s = data.get(); Emp author = s.emp(c.employeeId());
        tx.executeWithoutResult(st -> {
            jdbc.update("insert into request_comment(id, request_id, author_employee_id, author_role, body) values (?,?,?,?,?)", cid, id, c.employeeId(), c.role(), body);
            String title = "New comment on " + id + (author == null ? "" : " from " + author.name());
            Set<UUID> to = new LinkedHashSet<>();
            if (!c.employeeId().equals(r.employeeId())) notes.notify(r.employeeId(), "EMPLOYEE", "REQUEST_COMMENT", title, body.length() > 120 ? body.substring(0, 120) + "…" : body, "training_request", id, "COMMENT:" + cid);
            Emp req = s.emp(r.employeeId());
            if (r.stage() != null && "PENDING".equals(r.state())) {
                if ("MANAGER".equals(r.stage()) && req != null && req.managerId() != null) { if (!req.managerId().equals(c.employeeId())) notes.notify(req.managerId(), "MANAGER", "REQUEST_COMMENT", title, null, "training_request", id, "COMMENT:" + cid); }
                else if (!"MANAGER".equals(r.stage())) for (UUID u : usersWithRole(r.stage())) if (!u.equals(c.employeeId())) notes.notify(u, r.stage(), "REQUEST_COMMENT", title, null, "training_request", id, "COMMENT:" + cid);
            }
        });
        audit.record(c, "REQUEST_COMMENTED", "training_request", id, null, Map.of("commentId", cid.toString(), "length", body.length()));
        return Map.of("id", cid, "requestId", id);
    }

    /** Manager on whose behalf the caller may currently decide this request (null when none). */
    private UUID delegatedFor(Caller c, Request r, Snapshot s) {
        if (!c.is("MANAGER")) return null;
        Emp e = s.emp(r.employeeId());
        if (e == null || e.managerId() == null || e.managerId().equals(c.employeeId())) return null;
        return delegations.delegatedManagers(c.employeeId()).contains(e.managerId()) ? e.managerId() : null;
    }

    private boolean canDecideVisible(Caller c, Request r, Snapshot s) {
        return switch (c.role()) {
            case "MANAGER" -> s.isDirectReport(c.employeeId(), r.employeeId()) || delegatedFor(c, r, s) != null;
            case "TRAINING" -> true;
            case "FINANCE" -> r.paid();
            default -> false;
        };
    }

    private List<UUID> usersWithRole(String role) {
        return jdbc.queryForList("select distinct ua.employee_id from user_account ua join user_role ur on ur.user_id = ua.id where ur.role = ?", UUID.class, role);
    }
}
