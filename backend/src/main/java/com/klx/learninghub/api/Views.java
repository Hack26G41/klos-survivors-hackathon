package com.klx.learninghub.api;

import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.domain.Snapshot;

import java.util.*;

/** DTO mapping helpers shared by controllers. */
public final class Views {
    private Views() {}

    public static Map<String, Object> emp(Emp e, EmpStatus st) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id()); m.put("name", e.name()); m.put("email", e.display()); m.put("category", e.category());
        m.put("businessUnit", e.bu()); m.put("team", e.team()); m.put("role", e.role()); m.put("jobTitle", e.jobTitle());
        m.put("active", e.activeFlag()); m.put("managerName", e.managerName()); m.put("managerId", e.managerId());
        m.put("ifcamExternalId", e.ifcamId());
        m.put("complianceStatus", st == null ? null : st.status());
        return m;
    }

    public static Map<String, Object> course(Course c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.courseId()); m.put("provider", c.provider()); m.put("providerContentId", c.contentId()); m.put("title", c.title());
        m.put("category", c.category()); m.put("durationHours", c.hours()); m.put("costEur", c.cost()); m.put("active", c.active()); m.put("suspended", c.suspended());
        m.put("url", c.url()); m.put("free", c.cost() != null && c.cost().signum() == 0); m.put("version", c.version());
        return m;
    }

    public static Map<String, Object> obligation(Obligation o, Snapshot s) {
        Map<String, Object> m = new LinkedHashMap<>();
        Emp e = s.emp(o.employeeId());
        m.put("employeeId", o.employeeId()); m.put("employeeName", e == null ? null : e.name());
        m.put("key", o.key()); m.put("kind", o.kind()); m.put("refId", o.refId()); m.put("title", o.title()); m.put("deadline", o.deadline());
        m.put("completionDate", o.completion()); m.put("trainingStatus", o.trainingStatus()); m.put("compliance", o.compliance());
        m.put("late", o.late()); m.put("sources", o.sources()); m.put("evidence", o.evidence()); m.put("progress", o.progress());
        return m;
    }

    public static Map<String, Object> activity(Activity a, Snapshot s) {
        Map<String, Object> m = new LinkedHashMap<>();
        Course c = a.courseId() == null ? null : s.courses.get(a.courseId());
        m.put("id", a.id()); m.put("provider", a.provider()); m.put("courseId", a.courseId()); m.put("title", c != null ? c.title() : a.contentName());
        m.put("progress", a.progress()); m.put("completed", a.completed()); m.put("completionDate", a.completionDate()); m.put("activityDate", a.activityDate());
        m.put("hours", a.hours()); m.put("requestId", a.requestId()); m.put("source", a.sourceFile() + "#" + a.sourceRow());
        return m;
    }

    public static Map<String, Object> request(Request r, Snapshot s, boolean minimal) {
        Map<String, Object> m = new LinkedHashMap<>();
        Emp e = s.emp(r.employeeId()); Course c = r.courseId() == null ? null : s.courses.get(r.courseId());
        m.put("id", r.requestId()); m.put("courseId", r.courseId()); m.put("courseTitle", c == null ? null : c.title());
        m.put("certificationId", r.certificationId());
        m.put("costEur", r.cost()); m.put("paid", r.paid()); m.put("requestDate", r.date()); m.put("state", r.state()); m.put("currentStage", r.stage()); m.put("version", r.version());
        if (!minimal) { m.put("employeeId", r.employeeId()); m.put("employeeName", e == null ? null : e.name()); m.put("durationHours", r.hours()); m.put("justification", r.justification()); m.put("costCenter", r.costCenter()); }
        else { m.put("employeeName", e == null ? null : e.name()); m.put("durationHours", r.hours()); }
        List<Map<String, Object>> ds = new ArrayList<>();
        for (Decision d : r.decisions()) ds.add(Map.of("sequence", d.sequence(), "role", d.role(), "decision", d.decision(), "date", String.valueOf(d.date())));
        m.put("decisions", ds);
        m.put("managerStageSkipped", "PENDING".equals(r.state()) && "TRAINING".equals(r.stage()) && r.decisions().stream().noneMatch(d -> "MANAGER".equals(d.role())));
        return m;
    }

    public static Map<String, Object> cert(Cert c, Snapshot s) {
        Map<String, Object> m = new LinkedHashMap<>();
        Emp e = s.emp(c.employeeId());
        m.put("id", c.certId()); m.put("employeeId", c.employeeId()); m.put("employeeName", e == null ? null : e.name()); m.put("name", c.name()); m.put("issuer", c.issuer());
        m.put("obtainedDate", c.obtained()); m.put("expirationDate", c.expires()); m.put("roleRelevant", c.relevant()); m.put("validationState", c.state());
        m.put("evidenceReference", c.evidence()); m.put("validatedAt", c.validatedAt()); m.put("renewsCertificationId", c.renews());
        boolean expired = c.expires() != null && c.expires().isBefore(s.config.referenceDate());
        m.put("expired", expired); m.put("validity", expired ? "EXPIRED" : "VALID");
        return m;
    }
}
