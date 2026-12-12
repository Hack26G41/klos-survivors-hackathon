package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

/** Scheduled IFCAM synchronization: daily time, next-run, last attempt and run history. */
@RestController
@RequestMapping("/api/v1/ifcam/schedule")
public class IfcamScheduleController {
    private final ScheduledJobs jobs; private final SettingsService settings; private final JdbcTemplate jdbc; private final AuditService audit;
    public IfcamScheduleController(ScheduledJobs jobs, SettingsService settings, JdbcTemplate jdbc, AuditService audit) { this.jobs = jobs; this.settings = settings; this.jdbc = jdbc; this.audit = audit; }

    public record Body(Boolean enabled, String time) {}

    private Map<String, Object> view() {
        Map<String, Object> m = new LinkedHashMap<>();
        LocalDateTime next = jobs.nextRun(LocalDateTime.now());
        m.put("enabled", jobs.enabled()); m.put("time", jobs.time().toString()); m.put("timeZone", ZoneId.systemDefault().getId());
        m.put("nextRun", next == null ? null : next.atZone(ZoneId.systemDefault()).toOffsetDateTime().toString());
        String last = settings.get(ScheduledJobs.LAST_ATTEMPT, null);
        m.put("lastAttempt", last == null ? null : Json.read(last, LinkedHashMap.class));
        List<Map<String, Object>> hist = new ArrayList<>();
        for (var r : jdbc.queryForList("select id, created_at, trigger_kind, status, added, modified, removed, rows_out from ifcam_run order by created_at desc limit 15")) {
            Map<String, Object> h = new LinkedHashMap<>(); h.put("id", r.get("id")); h.put("createdAt", r.get("created_at").toString()); h.put("trigger", r.get("trigger_kind")); h.put("status", r.get("status"));
            h.put("added", r.get("added")); h.put("modified", r.get("modified")); h.put("removed", r.get("removed")); h.put("rows", r.get("rows_out")); hist.add(h);
        }
        m.put("history", hist);
        return m;
    }

    @GetMapping
    public Map<String, Object> get(Caller c) { c.require("TRAINING"); return view(); }

    @PutMapping
    public Map<String, Object> put(Caller c, @RequestBody Body b) {
        c.require("TRAINING");
        Map<String, String> f = new LinkedHashMap<>();
        if (b == null || b.enabled() == null) f.put("enabled", "required");
        LocalTime t = null;
        if (b != null && b.time() != null) { try { t = LocalTime.parse(b.time()); } catch (Exception e) { f.put("time", "invalid"); } } else f.put("time", "required");
        if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Check the schedule", f);
        Map<String, Object> before = Map.of("enabled", jobs.enabled(), "time", jobs.time().toString());
        settings.put(ScheduledJobs.ENABLED, String.valueOf(b.enabled()), c.id());
        settings.put(ScheduledJobs.TIME, t.withSecond(0).withNano(0).toString(), c.id());
        audit.record(c, "IFCAM_SCHEDULE_CHANGED", "ifcam_schedule", "schedule", before, Map.of("enabled", b.enabled(), "time", t.toString()));
        return view();
    }
}
