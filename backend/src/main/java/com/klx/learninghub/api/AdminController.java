package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

/** Notifications, business configuration revisions and the audit trail. */
@RestController
@RequestMapping("/api/v1")
public class AdminController {
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final DataService data; private final ScopeService scope;
    private final ComplianceEngine engine; private final NotificationService notes; private final AuditService audit; private final TrendService trends;

    public AdminController(JdbcTemplate jdbc, TransactionTemplate tx, DataService data, ScopeService scope, ComplianceEngine engine, NotificationService notes, AuditService audit, TrendService trends) {
        this.jdbc = jdbc; this.tx = tx; this.data = data; this.scope = scope; this.engine = engine; this.notes = notes; this.audit = audit; this.trends = trends;
    }

    // ------------------------------------------------------------------ notifications
    @GetMapping("/notifications")
    public Map<String, Object> notifications(Caller c, @RequestParam(required = false) Boolean unread, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        var rows = jdbc.queryForList("""
            select id, type, title, body, resource_type as "resourceType", resource_id as "resourceId", created_at as "createdAt", read_at as "readAt"
            from notification where recipient_employee_id = ? and recipient_role = ? and (?::boolean is null or (read_at is null) = ?::boolean) order by created_at desc, id""",
            c.employeeId(), c.role(), unread, unread);
        Page<Map<String, Object>> p = Page.of(new ArrayList<>(rows.stream().map(r -> (Map<String, Object>) r).toList()), page, size);
        Integer unreadCount = jdbc.queryForObject("select count(*) from notification where recipient_employee_id = ? and recipient_role = ? and read_at is null", Integer.class, c.employeeId(), c.role());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", p.items()); out.put("page", p.page()); out.put("size", p.size()); out.put("total", p.total()); out.put("unread", unreadCount);
        return out;
    }

    @PostMapping("/notifications/{id}/read")
    public Map<String, Object> read(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        UUID n = scope.parse(id);
        int owned = jdbc.queryForObject("select count(*) from notification where id = ? and recipient_employee_id = ? and recipient_role = ?", Integer.class, n, c.employeeId(), c.role());
        if (owned == 0) throw ApiException.notFound();
        jdbc.update("update notification set read_at = coalesce(read_at, now()) where id = ?", n);   // idempotent
        return Map.of("id", n, "read", true);
    }

    public record ReminderBody(String employeeId, String obligationKey) {}

    /** Manager reminder: only for an accessible direct report with an applicable, open obligation. One notification per manager/report/obligation/day. */
    @PostMapping("/notifications/reminders")
    public Map<String, Object> reminder(Caller c, @RequestBody ReminderBody b) {
        c.require("MANAGER");
        if (b.employeeId() == null || b.obligationKey() == null) throw ApiException.invalid("VALIDATION_FAILED", "employeeId and obligationKey are required");
        UUID emp = scope.parse(b.employeeId());
        if (!scope.canSee(c, emp)) { audit.deny(c, "REMINDER_DENIED", "employee", b.employeeId()); throw ApiException.notFound(); }
        Snapshot s = data.get();
        Obligation o = engine.compute(s).byEmployeeObl().getOrDefault(emp, List.of()).stream().filter(x -> x.key().equals(b.obligationKey())).findFirst()
                .orElseThrow(() -> ApiException.invalid("NO_APPLICABLE_OBLIGATION", "No applicable obligation for this employee"));
        if (o.compliance().equals(ComplianceEngine.COMPLIANT) && "COMPLETED".equals(o.trainingStatus())) throw ApiException.invalid("NOTHING_TO_REMIND", "The obligation is already completed");
        String key = "REMINDER:" + c.employeeId() + ":" + emp + ":" + o.key() + ":" + s.config.referenceDate();
        int created = notes.notify(emp, "EMPLOYEE", "MANAGER_REMINDER", "Reminder from your manager: " + o.title(), "Deadline " + o.deadline(), "obligation", o.key(), key);
        if (created > 0) audit.record(c, "REMINDER_SENT", "employee", emp.toString(), null, Map.of("obligation", o.key()));
        return Map.of("created", created > 0, "duplicate", created == 0);
    }

    // ------------------------------------------------------------------ configuration
    @GetMapping("/configuration")
    public Map<String, Object> config(Caller c) {
        c.require("TRAINING");
        var rows = jdbc.queryForList("select * from business_configuration order by revision desc");
        List<Map<String, Object>> revisions = rows.stream().map(AdminController::cfgView).toList();
        Snapshot s = data.get();
        return Map.of("active", revisions.stream().filter(r -> Boolean.TRUE.equals(r.get("active"))).findFirst().orElse(null), "revisions", revisions,
                "fixed", Map.of("approvalStages", List.of("MANAGER", "TRAINING", "FINANCE (paid only)"), "ifcamColumns", com.klx.learninghub.importer.ImportService.directoryColumns()),
                "recalculation", Map.of("status", "CURRENT", "revision", s.config.revision()));
    }

    private static Map<String, Object> cfgView(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("revision", r.get("revision")); m.put("active", r.get("active")); m.put("referenceDate", String.valueOf(r.get("reference_date"))); m.put("intervalStart", String.valueOf(r.get("interval_start")));
        m.put("intervalEnd", String.valueOf(r.get("interval_end"))); m.put("shortHours", r.get("short_hours")); m.put("warningShortDays", r.get("warning_short_days")); m.put("warningLongDays", r.get("warning_long_days"));
        m.put("warningCertDays", r.get("warning_cert_days")); m.put("initialDeadlineDays", r.get("initial_deadline_days")); m.put("reminderDays", r.get("reminder_days"));
        m.put("trainingApproverEmail", r.get("training_approver_email")); m.put("financeApproverEmail", r.get("finance_approver_email")); m.put("changedBy", r.get("changed_by")); m.put("changedAt", String.valueOf(r.get("changed_at")));
        return m;
    }

    // ------------------------------------------------------------------ configuration preview (diff + impact, nothing is saved)
    private static final String[][] CFG_FIELDS = {{"referenceDate", "Reference date"}, {"intervalStart", "Interval start"}, {"intervalEnd", "Interval end"}, {"shortHours", "Short-training hours"},
            {"warningShortDays", "Warning window, short (days)"}, {"warningLongDays", "Warning window, long (days)"}, {"warningCertDays", "Warning window, certifications (days)"},
            {"initialDeadlineDays", "Initial deadline (days)"}, {"reminderDays", "Reminder interval (days)"}, {"trainingApproverEmail", "Training approver"}, {"financeApproverEmail", "Finance approver"}};

    private static Map<String, Object> cfgMap(Config x) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("referenceDate", x.referenceDate().toString()); m.put("intervalStart", x.intervalStart().toString()); m.put("intervalEnd", x.intervalEnd().toString());
        m.put("shortHours", x.shortHours().stripTrailingZeros().toPlainString()); m.put("warningShortDays", x.warnShort()); m.put("warningLongDays", x.warnLong()); m.put("warningCertDays", x.warnCert());
        m.put("initialDeadlineDays", x.initialDeadlineDays()); m.put("reminderDays", x.reminderDays());
        m.put("trainingApproverEmail", x.trainingApprover() == null ? "" : x.trainingApprover()); m.put("financeApproverEmail", x.financeApprover() == null ? "" : x.financeApprover());
        return m;
    }

    @PostMapping("/configuration/preview")
    public Map<String, Object> previewConfig(Caller c, @RequestBody Map<String, Object> b) {
        c.require("TRAINING");
        Snapshot s = data.get(); Config cur = s.config;
        try {
            Config n = new Config(cur.revision() + 1,
                    b.containsKey("referenceDate") ? LocalDate.parse((String) b.get("referenceDate")) : cur.referenceDate(),
                    b.containsKey("intervalStart") ? LocalDate.parse((String) b.get("intervalStart")) : cur.intervalStart(),
                    b.containsKey("intervalEnd") ? LocalDate.parse((String) b.get("intervalEnd")) : cur.intervalEnd(),
                    b.containsKey("shortHours") ? new java.math.BigDecimal(b.get("shortHours").toString()) : cur.shortHours(),
                    b.containsKey("warningShortDays") ? ((Number) b.get("warningShortDays")).intValue() : cur.warnShort(),
                    b.containsKey("warningLongDays") ? ((Number) b.get("warningLongDays")).intValue() : cur.warnLong(),
                    b.containsKey("warningCertDays") ? ((Number) b.get("warningCertDays")).intValue() : cur.warnCert(),
                    b.containsKey("initialDeadlineDays") ? ((Number) b.get("initialDeadlineDays")).intValue() : cur.initialDeadlineDays(), cur.atRiskCompliant(),
                    b.containsKey("reminderDays") ? ((Number) b.get("reminderDays")).intValue() : cur.reminderDays(),
                    b.containsKey("trainingApproverEmail") ? (String) b.get("trainingApproverEmail") : cur.trainingApprover(),
                    b.containsKey("financeApproverEmail") ? (String) b.get("financeApproverEmail") : cur.financeApprover());
            Map<String, String> f = new LinkedHashMap<>();
            if (n.warnShort() < 0) f.put("warningShortDays", "must be >= 0"); if (n.warnLong() < 0) f.put("warningLongDays", "must be >= 0"); if (n.warnCert() < 0) f.put("warningCertDays", "must be >= 0");
            if (n.initialDeadlineDays() < 0) f.put("initialDeadlineDays", "must be >= 0"); if (n.shortHours().signum() <= 0) f.put("shortHours", "must be > 0"); if (n.intervalStart().isAfter(n.intervalEnd())) f.put("intervalStart", "must not be after intervalEnd");
            if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Configuration is invalid", f);
            Map<String, Object> curV = cfgMap(cur), newV = cfgMap(n);
            List<Map<String, Object>> diff = new ArrayList<>();
            for (String[] fl : CFG_FIELDS) if (!String.valueOf(curV.get(fl[0])).equals(String.valueOf(newV.get(fl[0])))) diff.add(Map.of("field", fl[0], "label", fl[1], "from", curV.get(fl[0]), "to", newV.get(fl[0])));
            Map<String, Object> out = new LinkedHashMap<>(trends.compare(s, s.withConfig(n), cur.referenceDate(), n.referenceDate()));
            out.put("diff", diff); out.put("changed", !diff.isEmpty());
            return out;
        } catch (ApiException e) { throw e; } catch (ClassCastException | java.time.format.DateTimeParseException | NumberFormatException e) {
            throw ApiException.bad("MALFORMED_REQUEST", "Invalid configuration value");
        }
    }

    @PutMapping("/configuration")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateConfig(Caller c, @RequestBody Map<String, Object> b) {
        c.require("TRAINING");
        if (b.containsKey("ifcamColumns") || b.containsKey("approvalStages")) throw ApiException.invalid("FIXED_CONTRACT", "The IFCAM output schema and approval stages are fixed");
        Snapshot s = data.get(); Config cur = s.config;
        Object exp = b.get("expectedRevision");
        if (exp == null || ((Number) exp).intValue() != cur.revision()) throw ApiException.conflict("STALE_REVISION", "Configuration changed; reload revision " + cur.revision());
        try {
            LocalDate ref = b.containsKey("referenceDate") ? LocalDate.parse((String) b.get("referenceDate")) : cur.referenceDate();
            LocalDate is = b.containsKey("intervalStart") ? LocalDate.parse((String) b.get("intervalStart")) : cur.intervalStart();
            LocalDate ie = b.containsKey("intervalEnd") ? LocalDate.parse((String) b.get("intervalEnd")) : cur.intervalEnd();
            java.math.BigDecimal sh = b.containsKey("shortHours") ? new java.math.BigDecimal(b.get("shortHours").toString()) : cur.shortHours();
            int ws = b.containsKey("warningShortDays") ? ((Number) b.get("warningShortDays")).intValue() : cur.warnShort();
            int wl = b.containsKey("warningLongDays") ? ((Number) b.get("warningLongDays")).intValue() : cur.warnLong();
            int wc = b.containsKey("warningCertDays") ? ((Number) b.get("warningCertDays")).intValue() : cur.warnCert();
            int id = b.containsKey("initialDeadlineDays") ? ((Number) b.get("initialDeadlineDays")).intValue() : cur.initialDeadlineDays();
            int rd = b.containsKey("reminderDays") ? ((Number) b.get("reminderDays")).intValue() : cur.reminderDays();
            String ta = b.containsKey("trainingApproverEmail") ? (String) b.get("trainingApproverEmail") : cur.trainingApprover();
            String fa = b.containsKey("financeApproverEmail") ? (String) b.get("financeApproverEmail") : cur.financeApprover();
            Map<String, String> f = new LinkedHashMap<>();
            if (ws < 0) f.put("warningShortDays", "must be >= 0"); if (wl < 0) f.put("warningLongDays", "must be >= 0"); if (wc < 0) f.put("warningCertDays", "must be >= 0");
            if (id < 0) f.put("initialDeadlineDays", "must be >= 0"); if (sh.signum() <= 0) f.put("shortHours", "must be > 0"); if (is.isAfter(ie)) f.put("intervalStart", "must not be after intervalEnd");
            for (String em : new String[]{ta, fa}) if (em != null && !em.isBlank() && s.resolveEmail(em).isEmpty()) f.put("approverEmail", "unknown employee " + em);
            if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Configuration is invalid", f);
            int next = cur.revision() + 1;
            Map<String, Object> before = Map.of("revision", cur.revision(), "referenceDate", cur.referenceDate().toString(), "warningShortDays", cur.warnShort(), "warningLongDays", cur.warnLong(), "warningCertDays", cur.warnCert());
            tx.executeWithoutResult(st -> {
                int n = jdbc.update("update business_configuration set active = false where revision = ? and active = true", cur.revision());
                if (n != 1) throw ApiException.conflict("STALE_REVISION", "Configuration changed");
                jdbc.update("insert into business_configuration(revision, active, reference_date, interval_start, interval_end, short_hours, warning_short_days, warning_long_days, warning_cert_days, initial_deadline_days, reminder_days, training_approver_email, financeApproverPlaceholder, changed_by) values (?,true,?,?,?,?,?,?,?,?,?,?,?,?)"
                        .replace("financeApproverPlaceholder", "finance_approver_email"), next, ref, is, ie, sh, ws, wl, wc, id, rd, ta, fa, c.id());
                audit.record(c, "CONFIGURATION_CHANGED", "configuration", String.valueOf(next), before, Map.of("revision", next, "referenceDate", ref.toString(), "warningShortDays", ws, "warningLongDays", wl, "warningCertDays", wc));
            });
        } catch (ApiException e) { throw e; } catch (ClassCastException | java.time.format.DateTimeParseException | NumberFormatException e) {
            throw ApiException.bad("MALFORMED_REQUEST", "Invalid configuration value");
        }
        data.invalidate();
        int created = notes.projectTransitions();      // recalculation emits only genuine new transitions
        Map<String, Object> out = new LinkedHashMap<>(config(c));
        out.put("notificationsCreated", created);
        return out;
    }

    // ------------------------------------------------------------------ audit
    private static final Map<String, String> AUDIT_SORTS = Map.of("at", "a.at", "actorRole", "a.actor_role", "action", "a.action", "entityType", "a.entity_type", "entityId", "a.entity_id", "outcome", "a.outcome");

    private record AuditQuery(String where, List<Object> args) {}

    /** Filters shared by the list, the count and the export, so a filtered view and its export always agree. All values are bound parameters. */
    private AuditQuery auditFilter(String action, String actor, String role, String outcome, String entityType, String entityId, LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) throw ApiException.bad("BAD_DATE_RANGE", "to must not be before from");
        if (outcome != null && !List.of("OK", "DENIED", "FAILED").contains(outcome)) throw ApiException.bad("BAD_OUTCOME", "outcome must be OK, DENIED or FAILED");
        String like = actor == null || actor.isBlank() ? null : "%" + actor.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";   // typed wildcards match literally
        String where = """
            (?::text is null or a.action = ?) and (?::text is null or a.actor_role = ?) and (?::text is null or a.outcome = ?)
              and (?::text is null or a.entity_type = ?) and (?::text is null or a.entity_id = ?)
              and (?::text is null or lower(coalesce(e.full_name, '')) like ? escape '\\' or (a.actor_employee_id is null and a.action = 'LOGIN' and lower(a.entity_id) like ? escape '\\'))
              and (?::date is null or a.at >= ?::date) and (?::date is null or a.at < ?::date + 1)""";
        return new AuditQuery(where, Arrays.asList(
            action, action, role, role, outcome, outcome, entityType, entityType, entityId, entityId, like, like, like, from, from, to, to));
    }

    private List<Map<String, Object>> auditRows(AuditQuery q, String sort, String dir, int limit, int offset) {
        String col = sort == null || sort.isBlank() ? null : AUDIT_SORTS.get(sort);
        if (sort != null && !sort.isBlank() && col == null) throw ApiException.bad("BAD_SORT", "Unsupported sort field " + sort);
        if (dir != null && !dir.equals("asc") && !dir.equals("desc")) throw ApiException.bad("BAD_SORT", "dir must be asc or desc");
        String order = (col == null ? "a.id desc" : col + ("desc".equals(dir) ? " desc" : " asc") + ", a.id desc");   // column names come from the allow-list only
        List<Object> args = new ArrayList<>(q.args()); args.add(limit); args.add(offset);
        return new ArrayList<>(jdbc.queryForList("""
            select a.id, a.at, a.actor_role as "actorRole", e.full_name as "actorName", a.action, a.entity_type as "entityType", a.entity_id as "entityId", a.outcome,
                   a.before_json::text as before, a.after_json::text as after, a.source_ref as "sourceRef", a.correlation_id as "correlationId"
            from audit_event a left join employee e on e.id = a.actor_employee_id
            where """ + q.where() + " order by " + order + " limit ? offset ?", args.toArray()).stream().map(r -> (Map<String, Object>) r).toList());
    }

    @GetMapping("/audit")
    public Page<Map<String, Object>> audit(Caller c, @RequestParam(required = false) String action, @RequestParam(required = false) String actor, @RequestParam(required = false) String role,
                                           @RequestParam(required = false) String outcome, @RequestParam(required = false) String entityType,
                                           @RequestParam(required = false) String entityId, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
                                           @RequestParam(required = false) String sort, @RequestParam(required = false) String dir,
                                           @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("TRAINING");
        int sz = Page.size(size), pg = Page.page(page);
        var q = auditFilter(action, actor, role, outcome, entityType, entityId, from, to);
        Integer total = jdbc.queryForObject("select count(*) from audit_event a left join employee e on e.id = a.actor_employee_id where " + q.where(), Integer.class, q.args().toArray());
        return new Page<>(auditRows(q, sort, dir, sz, pg * sz), pg, sz, total == null ? 0 : total);       // paged in SQL: no unbounded load
    }

    /** Distinct values for the filter controls. */
    @GetMapping("/audit/facets")
    public Map<String, Object> auditFacets(Caller c) {
        c.require("TRAINING");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("actions", jdbc.queryForList("select distinct action from audit_event order by action", String.class));
        m.put("roles", jdbc.queryForList("select distinct actor_role from audit_event order by actor_role", String.class));
        m.put("outcomes", List.of("OK", "DENIED", "FAILED"));
        return m;
    }

    /** CSV of exactly the filtered view (up to 50,000 rows). The export itself is audited. */
    @GetMapping("/audit/export")
    public org.springframework.http.ResponseEntity<byte[]> auditExport(Caller c, @RequestParam(required = false) String action, @RequestParam(required = false) String actor, @RequestParam(required = false) String role,
                                           @RequestParam(required = false) String outcome, @RequestParam(required = false) String entityType,
                                           @RequestParam(required = false) String entityId, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        c.require("TRAINING");
        var rows = auditRows(auditFilter(action, actor, role, outcome, entityType, entityId, from, to), null, null, 50_000, 0);
        StringBuilder sb = new StringBuilder("\uFEFF").append("Id,At,ActorRole,ActorName,Action,EntityType,EntityId,Outcome,CorrelationId\r\n");
        for (var r : rows) {
            sb.append(String.join(",", java.util.stream.Stream.of("id", "at", "actorRole", "actorName", "action", "entityType", "entityId", "outcome", "correlationId")
                    .map(k -> AnalyticsController.cell("at".equals(k) && r.get(k) instanceof java.sql.Timestamp ts ? ts.toInstant().toString() : r.get(k))).toList())).append("\r\n");
        }
        audit.record(c, "EXPORT_CREATED", "report", "audit-log", "OK", null, Map.of("rows", rows.size(), "action", String.valueOf(action), "role", String.valueOf(role), "outcome", String.valueOf(outcome)), null);
        return org.springframework.http.ResponseEntity.ok().contentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audit-log.csv\"").body(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
