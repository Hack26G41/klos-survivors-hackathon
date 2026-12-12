package com.klx.learninghub.domain;

import com.klx.learninghub.ai.AssistantService;
import com.klx.learninghub.api.WorkflowController;
import com.klx.learninghub.common.AuditService;
import com.klx.learninghub.common.Json;
import com.klx.learninghub.common.Props;
import com.klx.learninghub.ifcam.IfcamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;

/** Daily maintenance (reminders, SLA escalation, compliance snapshot) and the scheduled IFCAM synchronization. Single-instance scheduler. */
@Component
public class ScheduledJobs {
    private static final Logger log = LoggerFactory.getLogger(ScheduledJobs.class);
    public static final String ENABLED = "ifcam_schedule_enabled", TIME = "ifcam_schedule_time", LAST_DAY = "ifcam_schedule_last_day", LAST_ATTEMPT = "ifcam_schedule_last_attempt";
    private final Props props; private final ReminderService reminders; private final WorkflowController workflow; private final TrendService trends;
    private final SettingsService settings; private final IfcamService ifcam; private final JdbcTemplate jdbc; private final AuditService audit; private final AssistantService assistant; private final com.klx.learninghub.ai.Actions actions;

    public ScheduledJobs(Props props, ReminderService reminders, WorkflowController workflow, TrendService trends, SettingsService settings, IfcamService ifcam, JdbcTemplate jdbc, AuditService audit, AssistantService assistant, com.klx.learninghub.ai.Actions actions) {
        this.props = props; this.reminders = reminders; this.workflow = workflow; this.trends = trends; this.settings = settings; this.ifcam = ifcam; this.jdbc = jdbc; this.audit = audit; this.assistant = assistant; this.actions = actions;
    }

    @Scheduled(cron = "${klx.jobs.daily-cron:0 0 6 * * *}")
    public void daily() {
        if (!props.jobsEnabled) return;
        try {
            Map<String, Integer> r = reminders.scan(); int esc = workflow.escalate(); int snap = trends.snapshotNow(); int ret = assistant.applyRetention();
            audit.record(null, "DAILY_JOBS", "system", "daily", "OK", null, Map.of("reminders", r, "escalations", esc, "snapshotRows", snap, "assistantRetention", ret), "scheduler");
        } catch (RuntimeException e) { log.error("Daily jobs failed", e); }
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    public void tick() {
        if (!props.jobsEnabled) return;
        try {
            Integer emps = jdbc.queryForObject("select count(*) from employee", Integer.class);
            assistant.purgeDeleted();
            if (emps != null && emps > 0) actions.deliverPersonalReminders();
            if (emps != null && emps > 0) trends.backfillIfEmpty();
            if (due(LocalDateTime.now())) runScheduledSync();
        } catch (RuntimeException e) { log.error("Scheduler tick failed", e); }
    }

    public boolean enabled() { return "true".equals(settings.get(ENABLED, "false")); }
    public LocalTime time() { try { return LocalTime.parse(settings.get(TIME, "02:00")); } catch (Exception e) { return LocalTime.of(2, 0); } }

    boolean due(LocalDateTime now) {
        if (!enabled()) return false;
        return !now.toLocalDate().toString().equals(settings.get(LAST_DAY, "")) && !now.toLocalTime().isBefore(time());
    }

    /** Next planned run (null when disabled). */
    public LocalDateTime nextRun(LocalDateTime now) {
        if (!enabled()) return null;
        LocalDateTime today = now.toLocalDate().atTime(time());
        boolean doneToday = now.toLocalDate().toString().equals(settings.get(LAST_DAY, ""));
        return doneToday ? today.plusDays(1) : (today.isBefore(now) ? now : today);
    }

    public void runScheduledSync() {
        String day = LocalDate.now().toString();
        settings.put(LAST_DAY, day, "scheduler");
        Map<String, Object> attempt = new LinkedHashMap<>(); attempt.put("at", OffsetDateTime.now().toString());
        try {
            Map<String, Object> r = ifcam.synchronize(null, null, "SCHEDULED");
            attempt.put("status", "OK"); attempt.put("runId", String.valueOf(r.get("id"))); attempt.put("replayed", r.get("replayed")); attempt.put("changes", r.get("added") + "/" + r.get("modified") + "/" + r.get("removed"));
        } catch (RuntimeException e) { attempt.put("status", "FAILED"); attempt.put("error", String.valueOf(e.getMessage())); log.error("Scheduled IFCAM sync failed", e); }
        settings.put(LAST_ATTEMPT, Json.write(attempt), "scheduler");
    }
}
