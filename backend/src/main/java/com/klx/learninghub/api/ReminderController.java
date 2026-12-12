package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** Notification preferences, read-all, scheduled-scan trigger, bulk "remind all overdue", per-person nudge and the reminder log. */
@RestController
@RequestMapping("/api/v1/notifications")
public class ReminderController {
    private final JdbcTemplate jdbc; private final DataService data; private final ScopeService scope; private final ComplianceEngine engine;
    private final ReminderService reminders; private final AuditService audit;

    public ReminderController(JdbcTemplate jdbc, DataService data, ScopeService scope, ComplianceEngine engine, ReminderService reminders, AuditService audit) {
        this.jdbc = jdbc; this.data = data; this.scope = scope; this.engine = engine; this.reminders = reminders; this.audit = audit;
    }

    @PostMapping("/read-all")
    public Map<String, Object> readAll(Caller c) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        int n = jdbc.update("update notification set read_at = now() where recipient_employee_id = ? and recipient_role = ? and read_at is null", c.employeeId(), c.role());
        return Map.of("marked", n);
    }

    public record PrefBody(Boolean emailOptOut) {}

    @GetMapping("/preferences")
    public Map<String, Object> prefs(Caller c) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        return Map.of("emailOptOut", reminders.optedOut(c.employeeId()));
    }

    @PutMapping("/preferences")
    public Map<String, Object> setPrefs(Caller c, @RequestBody PrefBody b) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        if (b == null || b.emailOptOut() == null) throw ApiException.invalid("VALIDATION_FAILED", "emailOptOut is required");
        jdbc.update("insert into notification_pref(employee_id, email_optout) values (?,?) on conflict (employee_id) do update set email_optout = excluded.email_optout, updated_at = now()", c.employeeId(), b.emailOptOut());
        audit.record(c, "NOTIFICATION_PREFERENCE", "employee", c.id(), null, Map.of("emailOptOut", b.emailOptOut()));
        return Map.of("emailOptOut", b.emailOptOut());
    }

    /** Training only: runs the daily scan now (deadline approaching, certification expiring). */
    @PostMapping("/scan")
    public Map<String, Integer> scan(Caller c) {
        c.require("TRAINING");
        Map<String, Integer> r = reminders.scan();
        audit.record(c, "REMINDER_SCAN", "reminder", "scan", null, r);
        return r;
    }

    // ------------------------------------------------------------------ bulk overdue
    public record BulkBody(String mode, List<String> employeeIds) {}

    /** People in scope with at least one overdue (Non-Compliant) obligation. */
    private List<Map<String, Object>> overdueTargets(Caller c) {
        Snapshot s = data.get(); var ref = s.config.referenceDate();
        ComplianceResult r = engine.compute(s);
        List<Map<String, Object>> out = new ArrayList<>();
        for (UUID id : scope.activeVisible(c)) {
            List<Obligation> od = r.byEmployeeObl().getOrDefault(id, List.of()).stream().filter(o -> ComplianceEngine.NON_COMPLIANT.equals(o.compliance())).toList();
            if (od.isEmpty()) continue;
            Emp e = s.emp(id);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("employeeId", id); m.put("name", e.name()); m.put("team", e.team()); m.put("bu", e.bu());
            m.put("overdue", od.size()); m.put("titles", od.stream().map(Obligation::title).limit(3).toList());
            m.put("optedOut", reminders.optedOut(id));
            var last = reminders.lastReminded(id, null, "BULK_OVERDUE");
            m.put("lastReminded", last == null ? null : last.toString());
            m.put("alreadyToday", reminders.withinInterval(id, null, "BULK_OVERDUE"));
            out.add(m);
        }
        out.sort(Comparator.comparing((Map<String, Object> m) -> -((Integer) m.get("overdue"))).thenComparing(m -> String.valueOf(m.get("name"))));
        return out;
    }

    /** Manager (direct reports) or Training (company): preview recipients, then send. Send skips people already reminded inside the reminder interval. */
    @PostMapping("/reminders/bulk")
    public Map<String, Object> bulk(Caller c, @RequestBody BulkBody b) {
        c.require("MANAGER", "TRAINING");
        boolean send = b != null && "SEND".equalsIgnoreCase(b.mode());
        List<Map<String, Object>> targets = overdueTargets(c);
        if (b != null && b.employeeIds() != null && !b.employeeIds().isEmpty()) {
            Set<String> pick = new HashSet<>(b.employeeIds());
            targets = targets.stream().filter(t -> pick.contains(String.valueOf(t.get("employeeId")))).toList();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mode", send ? "SEND" : "PREVIEW"); out.put("recipients", targets); out.put("count", targets.size());
        out.put("willSkip", targets.stream().filter(t -> Boolean.TRUE.equals(t.get("alreadyToday"))).count());
        if (!send) return out;
        int sent = 0, skipped = 0; var ref = data.get().config.referenceDate();
        for (Map<String, Object> t : targets) {
            UUID id = (UUID) t.get("employeeId");
            if (Boolean.TRUE.equals(t.get("alreadyToday"))) { skipped++; continue; }
            Map<String, String> r = reminders.deliver(c, id, "BULK_OVERDUE", null, "You have " + t.get("overdue") + " overdue training obligation(s)", String.join(", ", (List<String>) t.get("titles")), true,
                    "obligation", null, "BULK:" + c.employeeId() + ":" + id + ":" + java.time.LocalDate.now());
            if ("SENT".equals(r.get("INAPP"))) sent++; else skipped++;
        }
        out.put("sent", sent); out.put("skipped", skipped);
        audit.record(c, "REMINDER_BULK_SENT", "reminder", "bulk", null, Map.of("recipients", targets.size(), "sent", sent, "skipped", skipped));
        return out;
    }

    public record NudgeBody(String employeeId) {}

    /** Manager nudge: one consolidated message about the person's open obligations, rate-limited by the reminder interval. */
    @PostMapping("/nudge")
    public Map<String, Object> nudge(Caller c, @RequestBody NudgeBody b) {
        c.require("MANAGER", "TRAINING");
        if (b == null || b.employeeId() == null) throw ApiException.invalid("VALIDATION_FAILED", "employeeId is required");
        UUID id = scope.parse(b.employeeId());
        if (!scope.canSee(c, id)) { audit.deny(c, "REMINDER_DENIED", "employee", b.employeeId()); throw ApiException.notFound(); }
        Snapshot s = data.get();
        List<Obligation> open = engine.compute(s).byEmployeeObl().getOrDefault(id, List.of()).stream()
                .filter(o -> ComplianceEngine.AT_RISK.equals(o.compliance()) || ComplianceEngine.NON_COMPLIANT.equals(o.compliance())).toList();
        if (open.isEmpty()) throw ApiException.invalid("NOTHING_TO_REMIND", "This person has no at-risk or overdue obligations");
        if (reminders.withinInterval(id, null, "NUDGE")) return Map.of("sent", false, "duplicate", true);
        boolean overdue = open.stream().anyMatch(o -> ComplianceEngine.NON_COMPLIANT.equals(o.compliance()));
        Map<String, String> r = reminders.deliver(c, id, "NUDGE", null, "Your manager asks you to check your trainings (" + open.size() + " open)", String.join(", ", open.stream().map(Obligation::title).limit(3).toList()), overdue,
                "plan", null, "NUDGE:" + c.employeeId() + ":" + id + ":" + java.time.LocalDate.now());
        audit.record(c, "REMINDER_SENT", "employee", id.toString(), null, Map.of("kind", "NUDGE"));
        return Map.of("sent", "SENT".equals(r.get("INAPP")), "channels", r);
    }

    @GetMapping("/reminders/log")
    public Page<Map<String, Object>> log(Caller c, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("MANAGER", "TRAINING");
        Snapshot s = data.get();
        var rows = c.is("TRAINING")
                ? jdbc.queryForList("select id, sent_at as \"sentAt\", sender_role as \"senderRole\", sender_employee_id as \"senderId\", recipient_employee_id as \"recipientId\", kind, channel, status from reminder_log order by sent_at desc, id desc limit 2000")
                : jdbc.queryForList("select id, sent_at as \"sentAt\", sender_role as \"senderRole\", sender_employee_id as \"senderId\", recipient_employee_id as \"recipientId\", kind, channel, status from reminder_log where sender_employee_id = ? order by sent_at desc, id desc limit 2000", c.employeeId());
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> m = new LinkedHashMap<>(r);
            Emp rec = s.emp((UUID) r.get("recipientId")); Emp snd = r.get("senderId") == null ? null : s.emp((UUID) r.get("senderId"));
            m.put("recipient", rec == null ? null : rec.name()); m.put("sender", snd == null ? "System" : snd.name());
            out.add(m);
        }
        return Page.of(out, page, size);
    }
}
