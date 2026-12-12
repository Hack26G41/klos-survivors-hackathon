package com.klx.learninghub.domain;

import com.klx.learninghub.common.Props;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;

/**
 * Reminder delivery: in-app notification (always), e-mail and Teams webhook (when configured).
 * Opt-out applies to the e-mail and Teams channels of non-mandatory messages; a mandatory message is one about an
 * obligation that is already overdue (Non-Compliant). Every attempt is logged per channel in reminder_log.
 */
@Service
public class ReminderService {
    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
    private final JdbcTemplate jdbc; private final DataService data; private final ComplianceEngine engine; private final NotificationService notes;
    private final Props props; private final ObjectProvider<JavaMailSender> mail;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public ReminderService(JdbcTemplate jdbc, DataService data, ComplianceEngine engine, NotificationService notes, Props props, ObjectProvider<JavaMailSender> mail) {
        this.jdbc = jdbc; this.data = data; this.engine = engine; this.notes = notes; this.props = props; this.mail = mail;
    }

    public boolean optedOut(UUID emp) {
        List<Boolean> v = jdbc.queryForList("select email_optout from notification_pref where employee_id = ?", Boolean.class, emp);
        return !v.isEmpty() && v.get(0);
    }

    /** Last time a reminder of this kind about this obligation reached the person in-app (null when never). */
    public java.time.OffsetDateTime lastReminded(UUID emp, String key, String kind) {
        List<java.time.OffsetDateTime> v = jdbc.queryForList("select max(sent_at) from reminder_log where recipient_employee_id = ? and coalesce(obligation_key,'') = coalesce(?,'') and kind = ? and channel = 'INAPP' and status = 'SENT'",
                java.time.OffsetDateTime.class, emp, key, kind);
        return v.isEmpty() ? null : v.get(0);
    }

    /** True when a reminder for the same obligation was already sent inside the configured reminder interval. */
    public boolean withinInterval(UUID emp, String key, String kind) {
        Integer days = data.get().config.reminderDays();
        Integer n = jdbc.queryForObject("select count(*) from reminder_log where recipient_employee_id = ? and coalesce(obligation_key,'') = coalesce(?,'') and kind = ? and channel = 'INAPP' and status = 'SENT' and sent_at > now() - (? || ' days')::interval",
                Integer.class, emp, key, kind, String.valueOf(Math.max(days, 1)));
        return n != null && n > 0;
    }

    /** Deliver one reminder. Returns the per-channel outcome. */
    public Map<String, String> deliver(Caller sender, UUID recipient, String kind, String obligationKey, String title, String body, boolean mandatory, String resType, String resId, String dedupe) {
        Map<String, String> out = new LinkedHashMap<>();
        int created = notes.notify(recipient, "EMPLOYEE", kind, title, body, resType, resId, dedupe);
        out.put("INAPP", created > 0 ? "SENT" : "DUPLICATE");
        log(sender, recipient, obligationKey, kind, "INAPP", out.get("INAPP"), null);
        if (created == 0) return out;
        boolean opted = !mandatory && optedOut(recipient);
        Emp e = data.get().emp(recipient);
        out.put("EMAIL", opted ? "OPTED_OUT" : sendMail(e, title, body));
        log(sender, recipient, obligationKey, kind, "EMAIL", out.get("EMAIL"), null);
        if (props.teamsWebhook != null && !props.teamsWebhook.isBlank()) {
            out.put("TEAMS", opted ? "OPTED_OUT" : sendTeams(e, title, body));
            log(sender, recipient, obligationKey, kind, "TEAMS", out.get("TEAMS"), null);
        }
        return out;
    }

    private String sendMail(Emp e, String title, String body) {
        JavaMailSender sender = mail.getIfAvailable();
        String to = e == null ? null : (e.emailKlx() != null ? e.emailKlx() : e.email());
        if (!props.mailEnabled || sender == null) return "SKIPPED";
        if (to == null || to.isBlank()) return "NO_ADDRESS";
        try {
            SimpleMailMessage m = new SimpleMessageBuilder().build(props.mailFrom, to, title, body);
            sender.send(m);
            return "SENT";
        } catch (Exception ex) { log.warn("Mail failed: {}", ex.getMessage()); return "FAILED"; }
    }

    private static final class SimpleMessageBuilder {
        SimpleMailMessage build(String from, String to, String subject, String body) {
            SimpleMailMessage m = new SimpleMailMessage(); m.setFrom(from); m.setTo(to); m.setSubject(subject); m.setText(body == null ? "" : body); return m;
        }
    }

    private String sendTeams(Emp e, String title, String body) {
        try {
            String text = (e == null ? "" : e.name() + ": ") + title + (body == null ? "" : " — " + body);
            String json = "{\"text\":" + com.klx.learninghub.common.Json.write(text) + "}";
            HttpResponse<Void> r = http.send(HttpRequest.newBuilder(URI.create(props.teamsWebhook)).timeout(Duration.ofSeconds(8)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.discarding());
            return r.statusCode() / 100 == 2 ? "SENT" : "FAILED";
        } catch (Exception ex) { log.warn("Teams webhook failed: {}", ex.getMessage()); return "FAILED"; }
    }

    private void log(Caller sender, UUID recipient, String key, String kind, String channel, String status, String detail) {
        jdbc.update("insert into reminder_log(sender_employee_id, sender_role, recipient_employee_id, obligation_key, kind, channel, status, detail) values (?,?,?,?,?,?,?,?)",
                sender == null ? null : sender.employeeId(), sender == null ? "SYSTEM" : sender.role(), recipient, key, kind, channel, status, detail);
    }

    // ------------------------------------------------------------------ scheduled scan
    /** Daily scan: deadline approaching (At Risk) and expiring certifications, using the configured warning windows. */
    public Map<String, Integer> scan() {
        Snapshot s = data.get(); LocalDate ref = s.config.referenceDate();
        ComplianceResult r = engine.compute(s);
        int deadline = 0, cert = 0;
        for (Obligation o : r.obligations()) {
            Emp e = s.emp(o.employeeId());
            if (e == null || !e.active(ref)) continue;
            if (!ComplianceEngine.AT_RISK.equals(o.compliance())) continue;
            if (withinInterval(o.employeeId(), o.key(), "DEADLINE_APPROACHING")) continue;
            long days = ComplianceEngine.daysUntil(ref, o.deadline());
            deliver(null, o.employeeId(), "DEADLINE_APPROACHING", o.key(), "Deadline in " + days + " day" + (days == 1 ? "" : "s") + ": " + o.title(), "Deadline " + o.deadline(), false,
                    "obligation", o.key(), "DEADLINE:" + o.employeeId() + ":" + o.key() + ":" + LocalDate.now());
            deadline++;
        }
        for (Cert c : s.certs) {
            if (c.expires() == null || !c.relevant()) continue;
            Emp e = s.emp(c.employeeId());
            if (e == null || !e.active(ref)) continue;
            long days = ComplianceEngine.daysUntil(ref, c.expires());
            if (days < 0 || days > s.config.warnCert()) continue;
            String key = "CERT:" + c.certId();
            if (withinInterval(c.employeeId(), key, "CERT_EXPIRING")) continue;
            deliver(null, c.employeeId(), "CERT_EXPIRING", key, "Certification expiring in " + days + " day" + (days == 1 ? "" : "s") + ": " + c.name(), "Expires " + c.expires(), false,
                    "certification", c.certId(), "CERTEXP:" + c.certId() + ":" + c.expires() + ":" + LocalDate.now());
            cert++;
        }
        return Map.of("deadlineReminders", deadline, "certificationReminders", cert);
    }
}
