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

    public WorkflowController(DataService data, ScopeService scope, JdbcTemplate jdbc, TransactionTemplate tx, AuditService audit, NotificationService notes, Idempotency idem) {
        this.data = data; this.scope = scope; this.jdbc = jdbc; this.tx = tx; this.audit = audit; this.notes = notes; this.idem = idem;
    }

    /** Requests visible to the caller. Finance sees only paid requests at or past the Finance stage, in minimal form. */
    private List<Request> visibleRequests(Caller c, Snapshot s) {
        List<Request> out = new ArrayList<>();
        for (Request r : s.requests.values()) {
            boolean ok = switch (c.role()) {
                case "EMPLOYEE" -> r.employeeId().equals(c.employeeId());
                case "MANAGER" -> s.isDirectReport(c.employeeId(), r.employeeId());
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
            rows.add(Views.request(r, s, c.is("FINANCE")));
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
        return Views.request(r, s, c.is("FINANCE"));
    }

    public record TrainingRequestBody(String courseId, String certificationId, BigDecimal costEur, BigDecimal durationHours, String justification, String costCenter) {}
    public record CatalogueRequestBody(String courseId) {}

    @PostMapping("/training-requests")
    public Map<String, Object> create(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody TrainingRequestBody b) {
        c.require("EMPLOYEE");
        return idem.run(c, "request", key, b, () -> createRequest(c, b, null));
    }

    @PostMapping("/training-requests/catalogue")
    public synchronized Map<String, Object> createCatalogueRequest(Caller c, @RequestHeader("Idempotency-Key") String key,
                                                                   @RequestBody CatalogueRequestBody body) {
        c.require("EMPLOYEE");
        return idem.run(c, "catalogue-request", key, body, () -> {
            Course course = requireActiveCourse(data.get(), body.courseId());
            return createRequest(c, new TrainingRequestBody(course.courseId(), null,
                    Objects.requireNonNullElse(course.cost(), BigDecimal.ZERO),
                    Objects.requireNonNullElse(course.hours(), BigDecimal.ZERO),
                    "Submitted from a course card in the Learning Hub Assistant.", null), null);
        });
    }

    synchronized Map<String, Object> createRequest(Caller c, TrainingRequestBody b, String certId) {
        Map<String, String> f = new LinkedHashMap<>();
        boolean hasCourse = b.courseId() != null && !b.courseId().isBlank(), hasCert = certId != null || (b.certificationId() != null && !b.certificationId().isBlank());
        if (hasCourse == hasCert) f.put("courseId", "Provide exactly one of courseId or certificationId");
        if (b.costEur() == null) f.put("costEur", "required"); else if (b.costEur().signum() < 0) f.put("costEur", "must be >= 0");
        if (b.durationHours() == null) f.put("durationHours", "required"); else if (b.durationHours().signum() < 0) f.put("durationHours", "must be >= 0");
        if (b.justification() == null || b.justification().isBlank()) f.put("justification", "required");
        if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Request is invalid", f);
        Snapshot s = data.get();
        if (hasCourse) {
            requireActiveCourse(s, b.courseId());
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
            if (e != null && e.managerId() != null)
                notes.notify(e.managerId(), "MANAGER", "APPROVAL_STEP", "Approval needed: " + e.name(), "Request " + rid, "training_request", rid, "STEP:" + rid + ":MANAGER");
        });
        data.invalidate();
        return Views.request(data.get().requests.get(rid), data.get(), false);
    }

    private static Course requireActiveCourse(Snapshot snapshot, String courseId) {
        Course course = courseId == null ? null : snapshot.courses.get(courseId);
        if (course == null || !course.active()) throw ApiException.invalid("COURSE_INACTIVE", "Course unknown or not active");
        return course;
    }

    private String nextRequestId() {
        Integer n = jdbc.queryForObject("select coalesce(max(substr(request_id,2)::int),0)+1 from training_request where request_id ~ '^R[0-9]+$'", Integer.class);
        return String.format("R%03d", n);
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
        List<String> stages = r.paid() ? List.of("MANAGER", "TRAINING", "FINANCE") : List.of("MANAGER", "TRAINING");
        int idx = stages.indexOf(r.stage());
        String newState; String nextStage;
        if (b.decision().equals("REJECTED")) { newState = "REJECTED"; nextStage = null; }
        else if (idx == stages.size() - 1) { newState = "APPROVED"; nextStage = null; }
        else { newState = "PENDING"; nextStage = stages.get(idx + 1); }
        tx.executeWithoutResult(st -> {
            int n = jdbc.update("update training_request set state = ?, current_stage = ?, version = version + 1 where request_id = ? and version = ? and state = 'PENDING'", newState, nextStage, r.requestId(), r.version());
            if (n == 0) throw ApiException.conflict("STALE_VERSION", "The request changed; reload and retry");
            jdbc.update("insert into approval_decision(request_id, sequence, role, decision, decision_date, actor_employee_id, comment) values (?,?,?,?,?,?,?)",
                    r.requestId(), r.decisions().size() + 1, c.role(), b.decision(), s.config.referenceDate(), c.employeeId(), b.comment());
            audit.record(c, "REQUEST_" + b.decision(), "training_request", r.requestId(), Map.of("state", r.state(), "stage", r.stage()), Map.of("state", newState, "stage", String.valueOf(nextStage), "comment", String.valueOf(b.comment())));
            String who = s.emp(r.employeeId()) == null ? "" : s.emp(r.employeeId()).name();
            if (nextStage != null) {
                for (UUID u : usersWithRole(nextStage)) notes.notify(u, nextStage, "APPROVAL_STEP", "Approval needed: " + who, "Request " + r.requestId(), "training_request", r.requestId(), "STEP:" + r.requestId() + ":" + nextStage);
            }
            String type = newState.equals("APPROVED") ? "REQUEST_APPROVED" : newState.equals("REJECTED") ? "REQUEST_REJECTED" : "REQUEST_PROGRESS";
            String title = newState.equals("PENDING") ? c.role() + " approved your request " + r.requestId() : "Your request " + r.requestId() + " was " + newState.toLowerCase();
            notes.notify(r.employeeId(), "EMPLOYEE", type, title, null, "training_request", r.requestId(), "DECISION:" + r.requestId() + ":" + (r.decisions().size() + 1));
        });
        data.invalidate();
        return Views.request(data.get().requests.get(r.requestId()), data.get(), c.is("FINANCE"));
    }

    private boolean canDecideVisible(Caller c, Request r, Snapshot s) {
        return switch (c.role()) {
            case "MANAGER" -> s.isDirectReport(c.employeeId(), r.employeeId());
            case "TRAINING" -> true;
            case "FINANCE" -> r.paid();
            default -> false;
        };
    }

    private List<UUID> usersWithRole(String role) {
        return jdbc.queryForList("select distinct ua.employee_id from user_account ua join user_role ur on ur.user_id = ua.id where ur.role = ?", UUID.class, role);
    }
}
