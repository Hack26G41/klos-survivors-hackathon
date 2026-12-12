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

/** Assignments, recommendations and voluntary enrolments (AT01). */
@RestController
@RequestMapping("/api/v1")
public class LearningController {
    private final DataService data; private final ScopeService scope; private final JdbcTemplate jdbc; private final TransactionTemplate tx;
    private final AuditService audit; private final NotificationService notes; private final Idempotency idem;

    public LearningController(DataService data, ScopeService scope, JdbcTemplate jdbc, TransactionTemplate tx, AuditService audit, NotificationService notes, Idempotency idem) {
        this.data = data; this.scope = scope; this.jdbc = jdbc; this.tx = tx; this.audit = audit; this.notes = notes; this.idem = idem;
    }

    private Map<String, Object> view(Assignment a, Snapshot s) {
        Emp e = s.emp(a.employeeId()); Course c = s.courses.get(a.courseId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id()); m.put("employeeId", a.employeeId()); m.put("employeeName", e == null ? null : e.name()); m.put("courseId", a.courseId());
        m.put("courseTitle", c == null ? a.courseId() : c.title()); m.put("type", a.type()); m.put("assignedDate", a.assigned()); m.put("targetDate", a.target()); m.put("state", a.state());
        return m;
    }

    @GetMapping("/assignments")
    public Page<Map<String, Object>> assignments(Caller c, @RequestParam(required = false) String type, @RequestParam(required = false) String employeeId,
                                                 @RequestParam(required = false) String courseId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        return list(c, type, employeeId, courseId, page, size, false);
    }

    @GetMapping("/recommendations")
    public Page<Map<String, Object>> recommendations(Caller c, @RequestParam(required = false) String employeeId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        return list(c, "RECOMMENDED", employeeId, null, page, size, true);
    }

    private Page<Map<String, Object>> list(Caller c, String type, String employeeId, String courseId, Integer page, Integer size, boolean recOnly) {
        Snapshot s = data.get(); Set<UUID> vis = scope.visible(c);
        UUID emp = employeeId == null ? null : scope.parse(employeeId);
        if (emp != null && !vis.contains(emp)) throw ApiException.notFound();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Assignment a : s.assignments) {
            if (!vis.contains(a.employeeId())) continue;
            if (type != null && !type.equals(a.type())) continue;
            if (emp != null && !emp.equals(a.employeeId())) continue;
            if (courseId != null && !courseId.equals(a.courseId())) continue;
            if (!recOnly && c.is("EMPLOYEE") && a.type().equals("VOLUNTARY") && false) continue;
            rows.add(view(a, s));
        }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("assignedDate"))).reversed().thenComparing(m -> String.valueOf(m.get("id"))));
        return Page.of(rows, page, size);
    }

    public record Target(String kind, List<String> values) {}
    public record AssignBody(String courseId, String type, LocalDate targetDate, List<String> employeeIds, List<Target> targets) {}

    /** Training: EMPLOYEE, BU, DEPARTMENT or ROLE targets. Manager: explicit direct-report employees only. */
    @PostMapping("/assignments")
    public Map<String, Object> assign(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody AssignBody b) {
        c.require("MANAGER", "TRAINING");
        return idem.run(c, "assign", key, b, () -> doAssign(c, b));
    }

    /** Who an assignment would reach. Managers: explicit direct reports only. Training: people, or active employees matching BU / team / role. */
    private Set<UUID> resolveTargets(Caller c, Snapshot s, AssignBody b) {
        Set<UUID> targets = new LinkedHashSet<>();
        if (c.is("MANAGER")) {
            if (b.targets() != null && !b.targets().isEmpty()) throw ApiException.forbidden();      // no group promotion for managers
            for (String id : Optional.ofNullable(b.employeeIds()).orElse(List.of())) {
                UUID u = scope.parse(id);
                if (!s.isDirectReport(c.employeeId(), u)) { audit.deny(c, "ASSIGN_DENIED", "employee", id); throw ApiException.notFound(); }
                targets.add(u);
            }
        } else {
            for (String id : Optional.ofNullable(b.employeeIds()).orElse(List.of())) { UUID u = scope.parse(id); if (s.emp(u) == null) throw ApiException.notFound(); targets.add(u); }
            for (Target t : Optional.ofNullable(b.targets()).orElse(List.of())) {
                if (t.kind() == null || t.values() == null) throw ApiException.bad("BAD_TARGET", "target kind and values required");
                for (Emp e : s.employees.values()) {
                    if (!e.active(s.config.referenceDate())) continue;
                    boolean hit = switch (t.kind().toUpperCase()) {
                        case "EMPLOYEE" -> t.values().contains(e.id().toString());
                        case "BU" -> t.values().contains(e.bu());
                        case "DEPARTMENT" -> t.values().contains(e.team());
                        case "ROLE" -> t.values().contains(e.role());
                        default -> throw ApiException.invalid("BAD_TARGET_KIND", "Unsupported target kind " + t.kind());
                    };
                    if (hit) targets.add(e.id());
                }
            }
        }
        return targets;
    }

    public record PreviewBody(String courseId, String type, List<String> employeeIds, List<Target> targets) {}

    /** How many people an assignment would reach, and how many of them already have an identical open assignment. Read-only. */
    @PostMapping("/assignments/preview")
    public Map<String, Object> preview(Caller c, @RequestBody PreviewBody b) {
        c.require("MANAGER", "TRAINING");
        Snapshot s = data.get();
        Set<UUID> targets = resolveTargets(c, s, new AssignBody(b.courseId(), b.type(), null, b.employeeIds(), b.targets()));
        int dup = 0;
        if (b.courseId() != null && !targets.isEmpty()) {
            String type = b.type() == null ? "MANDATORY" : b.type();
            for (UUID u : targets) {
                Integer n = jdbc.queryForObject("select count(*) from training_assignment where employee_id = ? and course_id = ? and type = ? and state = 'ACTIVE'", Integer.class, u, b.courseId(), type);
                if (n != null && n > 0) dup++;
            }
        }
        return Map.of("people", targets.size(), "alreadyAssigned", dup, "willCreate", targets.size() - dup);
    }

    /** Values a Training user can target by group, with how many active employees each reaches. kind = BU, DEPARTMENT or ROLE. */
    @GetMapping("/assignments/target-values")
    public List<Map<String, Object>> targetValues(Caller c, @RequestParam String kind, @RequestParam(required = false) String q) {
        c.require("TRAINING");
        Snapshot s = data.get();
        Map<String, Long> counts = new TreeMap<>();
        for (Emp e : s.employees.values()) {
            if (!e.active(s.config.referenceDate())) continue;
            String v = switch (kind.toUpperCase()) { case "BU" -> e.bu(); case "DEPARTMENT" -> e.team(); case "ROLE" -> e.role(); default -> throw ApiException.invalid("BAD_TARGET_KIND", "Unsupported target kind " + kind); };
            if (v == null || v.isBlank()) continue;
            if (q != null && !q.isBlank() && !v.toLowerCase().contains(q.toLowerCase())) continue;
            counts.merge(v, 1L, Long::sum);
        }
        return counts.entrySet().stream().limit(50).map(e -> Map.<String, Object>of("value", e.getKey(), "people", e.getValue())).toList();
    }

    private Map<String, Object> doAssign(Caller c, AssignBody b) {
        Snapshot s = data.get();
        Course course = b.courseId() == null ? null : s.courses.get(b.courseId());
        if (course == null) throw ApiException.invalid("UNKNOWN_COURSE", "Course not found");
        if (course.suspended()) throw ApiException.invalid("COURSE_SUSPENDED", "This offer is suspended and cannot be used");
        if (!course.active()) throw ApiException.invalid("COURSE_INACTIVE", "Course is not active");
        String type = b.type() == null ? "MANDATORY" : b.type();
        if (!List.of("MANDATORY", "RECOMMENDED").contains(type)) throw ApiException.invalid("BAD_TYPE", "type must be MANDATORY or RECOMMENDED");
        if (type.equals("MANDATORY") && b.targetDate() == null) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "TARGET_DATE_REQUIRED", "A mandatory assignment requires a target date", Map.of("targetDate", "required"));
        Set<UUID> targets = resolveTargets(c, s, b);
        if (targets.isEmpty()) throw ApiException.invalid("NO_TARGETS", "No employee matches the selected targets");
        List<UUID> created = new ArrayList<>();
        tx.executeWithoutResult(st -> {
            for (UUID u : targets) {
                // an identical open assignment is not duplicated
                Integer dup = jdbc.queryForObject("select count(*) from training_assignment where employee_id = ? and course_id = ? and type = ? and state = 'ACTIVE' and target_date is not distinct from ?", Integer.class, u, b.courseId(), type, b.targetDate());
                if (dup != null && dup > 0) continue;
                UUID id = UUID.randomUUID();
                jdbc.update("insert into training_assignment(id, employee_id, course_id, type, assigned_date, target_date, actor, origin) values (?,?,?,?,?,?,?,?)",
                        id, u, b.courseId(), type, s.config.referenceDate(), type.equals("MANDATORY") ? b.targetDate() : null, c.id() + ":" + c.role(), c.role());
                created.add(id);
                String title = type.equals("MANDATORY") ? "Mandatory training assigned: " + course.title() : "Recommended training: " + course.title();
                notes.notify(u, "EMPLOYEE", type.equals("MANDATORY") ? "MANDATORY_ASSIGNMENT" : "RECOMMENDATION", title, type.equals("MANDATORY") ? "Target date " + b.targetDate() : null, "assignment", id.toString(), "ASSIGN:" + id);
            }
            audit.record(c, type.equals("MANDATORY") ? "ASSIGNMENT_CREATED" : "RECOMMENDATION_CREATED", "course", b.courseId(), null, Map.of("targets", targets.size(), "created", created.size(), "targetDate", String.valueOf(b.targetDate())));
        });
        data.invalidate();
        notes.projectTransitions();
        return Map.of("courseId", b.courseId(), "type", type, "requested", targets.size(), "created", created.size(), "ids", created);
    }

    public record RecommendBody(List<String> employeeIds, List<String> courseIds) {}

    /** Manager recommends optional courses to direct reports; recommendations never affect compliance. */
    @PostMapping("/recommendations")
    public Map<String, Object> recommend(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody RecommendBody b) {
        c.require("MANAGER");
        return idem.run(c, "recommend", key, b, () -> {
            if (b.employeeIds() == null || b.employeeIds().isEmpty() || b.courseIds() == null || b.courseIds().isEmpty()) throw ApiException.invalid("NO_TARGETS", "employeeIds and courseIds are required");
            int created = 0;
            for (String courseId : b.courseIds()) {
                Map<String, Object> r = doAssign(c, new AssignBody(courseId, "RECOMMENDED", null, b.employeeIds(), null));
                created += (Integer) r.get("created");
            }
            return Map.of("created", created);
        });
    }

    public record AcceptBody(List<String> ids, Boolean all) {}

    /** Accept selected recommendation IDs or all pending ones (mutually exclusive). Each acceptance creates a voluntary enrolment with lineage. */
    @PostMapping("/recommendations/accept")
    public Map<String, Object> accept(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody AcceptBody b) {
        c.require("EMPLOYEE");
        return idem.run(c, "accept", key, b, () -> {
            boolean all = Boolean.TRUE.equals(b.all()); boolean explicit = b.ids() != null && !b.ids().isEmpty();
            if (all == explicit) throw ApiException.invalid("ACCEPT_MODE", "Provide either explicit ids or all=true, not both or neither");
            Snapshot s = data.get();
            List<Assignment> pending = s.assignments.stream().filter(a -> a.employeeId().equals(c.employeeId()) && a.type().equals("RECOMMENDED") && a.state().equals("ACTIVE")).toList();
            List<Assignment> chosen;
            if (all) chosen = pending;
            else {
                Set<String> want = new HashSet<>(b.ids()); chosen = new ArrayList<>();
                for (Assignment a : pending) if (want.remove(a.id().toString())) chosen.add(a);
                if (!want.isEmpty()) throw ApiException.notFound();     // somebody else's or unknown recommendation id
            }
            for (Assignment a : chosen) { Course cc = s.courses.get(a.courseId()); if (cc != null && cc.suspended()) throw ApiException.invalid("COURSE_SUSPENDED", "A recommended offer is suspended and cannot be accepted"); }
            List<UUID> enrolments = new ArrayList<>();
            tx.executeWithoutResult(st -> {
                for (Assignment a : chosen) {
                    jdbc.update("update training_assignment set state = 'ACCEPTED', accepted_at = now() where id = ?", a.id());
                    UUID en = UUID.randomUUID();
                    jdbc.update("insert into training_assignment(id, employee_id, course_id, type, assigned_date, actor, origin) values (?,?,?,'VOLUNTARY',?,?,?)", en, a.employeeId(), a.courseId(), s.config.referenceDate(), c.id() + ":EMPLOYEE", "RECOMMENDATION:" + a.id());
                    enrolments.add(en);
                    audit.record(c, "RECOMMENDATION_ACCEPTED", "assignment", a.id().toString(), null, Map.of("enrolment", en, "course", a.courseId()));
                }
            });
            data.invalidate();
            return Map.of("accepted", chosen.size(), "enrolmentIds", enrolments);
        });
    }

    public record EnrolBody(String courseId) {}

    /** Voluntary self-enrolment: active free course only, no approval. */
    @PostMapping("/enrolments")
    public Map<String, Object> enrol(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody EnrolBody b) {
        c.require("EMPLOYEE");
        return idem.run(c, "enrol", key, b, () -> enrolFree(c, b.courseId()));
    }

    /** A free course is assigned straight away: free voluntary self-enrolment bypasses approval (FD 2.9). */
    public Map<String, Object> enrolFree(Caller c, String courseId) {
        c.require("EMPLOYEE");
        EnrolBody b = new EnrolBody(courseId);
        {
            Course course = b.courseId() == null ? null : data.get().courses.get(b.courseId());
            if (course == null) throw ApiException.notFound();
            if (course.suspended()) throw ApiException.invalid("COURSE_SUSPENDED", "This offer is suspended and cannot be used");
            if (!course.active()) throw ApiException.invalid("COURSE_INACTIVE", "Course is not active");
            if (course.cost() == null || course.cost().signum() != 0) throw ApiException.invalid("COURSE_NOT_FREE", "Only free courses allow self-enrolment; submit a training request instead");
            Integer dup = jdbc.queryForObject("select count(*) from training_assignment where employee_id = ? and course_id = ? and type = 'VOLUNTARY' and state = 'ACTIVE'", Integer.class, c.employeeId(), b.courseId());
            if (dup != null && dup > 0) throw ApiException.conflict("ALREADY_ENROLLED", "Already enrolled");
            UUID id = UUID.randomUUID();
            jdbc.update("insert into training_assignment(id, employee_id, course_id, type, assigned_date, actor, origin) values (?,?,?,'VOLUNTARY',?,?, 'SELF')", id, c.employeeId(), b.courseId(), data.get().config.referenceDate(), c.id() + ":EMPLOYEE");
            audit.record(c, "ENROLLED", "course", b.courseId(), null, Map.of("enrolment", id));
            data.invalidate();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", id); out.put("courseId", b.courseId()); out.put("type", "VOLUNTARY"); out.put("title", String.valueOf(course.title()));
            out.put("completedBefore", lastCompletion(data.get(), c.employeeId(), b.courseId()));   // enrolling again is allowed: a new attempt, the old completion stays
            return out;
        }
    }

    /** The person's latest completion of a course up to the reference date, or null. */
    public static java.time.LocalDate lastCompletion(Snapshot s, UUID emp, String courseId) {
        java.time.LocalDate ref = s.config.referenceDate();
        return s.activities.stream().filter(a -> emp.equals(a.employeeId()) && courseId.equals(a.courseId()) && a.completed() && a.completionDate() != null && !a.completionDate().isAfter(ref))
                .map(Activity::completionDate).max(Comparator.naturalOrder()).orElse(null);
    }

    public static boolean isFree(Course course) { return course != null && course.cost() != null && course.cost().signum() == 0; }
}
