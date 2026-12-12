package com.klx.learninghub.career;

import tools.jackson.databind.JsonNode;
import com.klx.learninghub.api.LearningController;
import com.klx.learninghub.api.Views;
import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.common.AuditService;
import com.klx.learninghub.common.Json;
import com.klx.learninghub.domain.DataService;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.domain.NotificationService;
import com.klx.learninghub.domain.ScopeService;
import com.klx.learninghub.domain.Snapshot;
import com.klx.learninghub.security.Caller;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * One shared map, job position → seniority → skills → courses, behind onboarding, career paths, the workforce view and course drafts.
 * The HR data has no skill matrix, so a person's skills come from two sources, always shown separately:
 * what their current position and seniority imply (ROLE) and courses they completed (TRAINING).
 */
@Service
public class CareerService {
    public record Skill(String id, String name, Pattern rx, String draftTitle, List<String> topics) {}
    public record Position(String id, String title, String family, int rank, List<String> hrTitles, List<String> skills, List<String> next) {}

    public static final String ROLE = "ROLE", TRAINING = "TRAINING", MISSING = "MISSING";
    static final String CAREER_PREFIX = "CAREER-", ONBOARDING_PREFIX = "ONB-";

    private final DataService data; private final JdbcTemplate jdbc; private final LearningController learning; private final AuditService audit;
    private final NotificationService notes; private final ScopeService scope;
    final Map<String, Skill> skills = new LinkedHashMap<>();
    final Map<String, Position> positions = new LinkedHashMap<>();
    private final Map<String, String> byHrTitle = new HashMap<>();
    private final Map<String, String> levelLabels = new LinkedHashMap<>();
    private final Map<String, Double> implied = new HashMap<>();
    final int onboardingWindowDays, onboardingTargetDays;
    private final List<String> onboardingCore = new ArrayList<>(), onboardingOptional = new ArrayList<>();
    private final String about;

    public CareerService(DataService data, JdbcTemplate jdbc, LearningController learning, AuditService audit, NotificationService notes, ScopeService scope) {
        this.data = data; this.jdbc = jdbc; this.learning = learning; this.audit = audit; this.notes = notes; this.scope = scope;
        JsonNode fw;
        try (InputStream in = new ClassPathResource("career/framework.json").getInputStream()) { fw = Json.MAPPER.readTree(in); }
        catch (Exception e) { throw new IllegalStateException("career/framework.json cannot be read", e); }
        about = fw.path("about").asText();
        fw.path("seniority").path("labels").properties().forEach(e -> levelLabels.put(e.getKey(), e.getValue().asText()));
        fw.path("seniority").path("impliedShare").properties().forEach(e -> implied.put(e.getKey(), e.getValue().asDouble()));
        for (JsonNode n : fw.path("skills")) {
            JsonNode d = n.path("draft");
            List<String> topics = new ArrayList<>(); d.path("topics").forEach(t -> topics.add(t.asText()));
            skills.put(n.path("id").asText(), new Skill(n.path("id").asText(), n.path("name").asText(), Pattern.compile(n.path("keywords").asText(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
                    d.path("title").isMissingNode() ? null : d.path("title").asText(), topics));
        }
        for (JsonNode n : fw.path("positions")) {
            Position p = new Position(n.path("id").asText(), n.path("title").asText(), n.path("family").asText(), n.path("rank").asInt(), strings(n.path("hrTitles")), strings(n.path("skills")), strings(n.path("next")));
            for (String s : p.skills()) if (!skills.containsKey(s)) throw new IllegalStateException("Unknown skill " + s + " in position " + p.id());
            positions.put(p.id(), p);
            for (String t : p.hrTitles()) byHrTitle.put(t.toLowerCase(Locale.ROOT), p.id());
        }
        JsonNode onb = fw.path("onboarding");
        onboardingWindowDays = onb.path("windowDays").asInt(90); onboardingTargetDays = onb.path("targetDays").asInt(60);
        onboardingCore.addAll(strings(onb.path("core"))); onboardingOptional.addAll(strings(onb.path("coreOptional")));
    }

    private static List<String> strings(JsonNode a) { List<String> l = new ArrayList<>(); a.forEach(x -> l.add(x.asText())); return l; }

    // ------------------------------------------------------------------ index, rebuilt when the data snapshot changes
    private record Index(Snapshot snap, Map<UUID, String> seniority, Map<String, Set<String>> evidenceCourses, Map<String, List<Course>> offer,
                         Map<UUID, Set<String>> completed, Map<UUID, Set<String>> enrolled) {}
    private volatile Index idx;

    private Index index() {
        Snapshot s = data.get(); Index i = idx;
        if (i != null && i.snap() == s) return i;
        Map<UUID, String> sen = new HashMap<>();
        jdbc.query("select id, seniority from employee", rs -> { sen.put((UUID) rs.getObject(1), rs.getString(2)); });
        Map<String, Set<String>> ev = new HashMap<>(); Map<String, List<Course>> offer = new HashMap<>();
        Map<String, Set<String>> links = new HashMap<>();
        jdbc.query("select skill_id, course_id from skill_course_link", rs -> { links.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getString(2)); });
        for (Skill k : skills.values()) {
            Set<String> all = new LinkedHashSet<>(); List<Course> open = new ArrayList<>();
            for (Course c : s.courses.values()) {
                boolean match = (c.title() != null && k.rx().matcher(c.title()).find()) || links.getOrDefault(k.id(), Set.of()).contains(c.courseId());
                if (!match) continue;
                all.add(c.courseId());
                if (c.orderable()) open.add(c);
            }
            ev.put(k.id(), all); offer.put(k.id(), open);
        }
        Map<UUID, Set<String>> done = new HashMap<>();
        LocalDate ref = s.config.referenceDate();
        for (Activity a : s.activities) if (a.employeeId() != null && a.courseId() != null && a.completed() && (a.completionDate() == null || !a.completionDate().isAfter(ref)))
            done.computeIfAbsent(a.employeeId(), k -> new HashSet<>()).add(a.courseId());
        Map<UUID, Set<String>> enr = new HashMap<>();
        for (Assignment a : s.assignments) if ("ACTIVE".equals(a.state()) && !"RECOMMENDED".equals(a.type())) enr.computeIfAbsent(a.employeeId(), k -> new HashSet<>()).add(a.courseId());
        i = new Index(s, sen, ev, offer, done, enr);
        idx = i;
        return i;
    }

    // ------------------------------------------------------------------ the person's skills
    public Position positionOf(Emp e) { return e == null || e.jobTitle() == null ? null : positions.get(byHrTitle.get(e.jobTitle().strip().toLowerCase(Locale.ROOT))); }
    public String levelLabel(String seniority) { return seniority == null || seniority.isBlank() ? "Unknown" : levelLabels.getOrDefault(seniority, seniority); }

    /** The skills a position and seniority imply: all of them for a Senior, the first half (listed by importance) for Experienced, none for a Junior. */
    List<String> impliedSkills(Position p, String seniority) {
        if (p == null) return List.of();
        double share = implied.getOrDefault(seniority == null ? "" : seniority, 0.0);
        return p.skills().subList(0, (int) Math.round(share * p.skills().size()));
    }

    /** Skill → courses the person completed that teach it. */
    Map<String, List<String>> evidence(UUID emp) {
        Index i = index(); Set<String> done = i.completed().getOrDefault(emp, Set.of());
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (Skill k : skills.values()) {
            List<String> titles = i.evidenceCourses().get(k.id()).stream().filter(done::contains).map(id -> courseTitle(i.snap(), id)).toList();
            if (!titles.isEmpty()) out.put(k.id(), titles);
        }
        return out;
    }

    private static String courseTitle(Snapshot s, String id) { Course c = s.courses.get(id); return c == null ? id : String.valueOf(c.title()); }

    private Map<String, Object> skillRow(String skillId, String state, List<String> ev) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", skillId); m.put("name", skills.get(skillId).name()); m.put("state", state); m.put("evidence", ev == null ? List.of() : ev);
        return m;
    }

    private Map<String, Object> positionView(Position p) {
        if (p == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id()); m.put("title", p.title()); m.put("family", p.family()); m.put("rank", p.rank()); m.put("hrTitles", p.hrTitles());
        m.put("skills", p.skills().stream().map(k -> Map.of("id", k, "name", skills.get(k).name())).toList()); m.put("next", p.next());
        return m;
    }

    public List<Map<String, Object>> positions() { return positions.values().stream().map(this::positionView).toList(); }

    // ------------------------------------------------------------------ career plan
    public Map<String, Object> plan(Caller c, UUID emp, String currentId, String targetId) {
        Index i = index(); Snapshot s = i.snap(); Emp e = s.emp(emp);
        if (e == null) throw ApiException.notFound();
        Position fromHr = positionOf(e);
        Position current = currentId == null || currentId.isBlank() ? fromHr : positions.get(currentId);
        if (currentId != null && !currentId.isBlank() && current == null) throw ApiException.invalid("UNKNOWN_POSITION", "Unknown current position " + currentId);
        Position target = targetId == null ? null : positions.get(targetId);
        String seniority = i.seniority().get(emp);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("employeeId", emp); out.put("employeeName", e.name()); out.put("jobTitle", e.jobTitle()); out.put("seniority", levelLabel(seniority));
        out.put("current", positionView(current)); out.put("currentFromHr", fromHr != null && current == fromHr);
        out.put("suggestedTargets", current == null ? List.of() : current.next());
        out.put("referenceDate", s.config.referenceDate());
        String existing = s.pathAssignments.stream().filter(a -> a.employeeId().equals(emp) && a.pathId().startsWith(CAREER_PREFIX)).map(PathAssign::pathId).findFirst().orElse(null);
        out.put("startedPathId", existing); out.put("startedPathName", existing == null ? null : s.pathNames.get(existing));
        if (target == null) {
            if (targetId != null && !targetId.isBlank()) throw ApiException.invalid("UNKNOWN_POSITION", "Unknown target position " + targetId);
            return out;
        }
        Map<String, List<String>> ev = evidence(emp);
        Set<String> role = new LinkedHashSet<>(impliedSkills(current, seniority));
        List<Map<String, Object>> rows = new ArrayList<>(); List<String> missing = new ArrayList<>();
        for (String k : target.skills()) {
            String state = role.contains(k) ? ROLE : ev.containsKey(k) ? TRAINING : MISSING;
            rows.add(skillRow(k, state, ev.get(k)));
            if (state.equals(MISSING)) missing.add(k);
        }
        Set<String> done = i.completed().getOrDefault(emp, Set.of()), enrolled = i.enrolled().getOrDefault(emp, Set.of());
        Map<String, Map<String, Object>> picked = new LinkedHashMap<>(); List<Map<String, Object>> uncovered = new ArrayList<>();
        for (String k : missing) {
            List<Course> options = i.offer().get(k).stream().filter(co -> !done.contains(co.courseId())).sorted(Comparator
                    .comparing((Course co) -> !enrolled.contains(co.courseId()))
                    .thenComparing(co -> -missing.stream().filter(m -> i.offer().get(m).contains(co)).count())
                    .thenComparing(co -> "Compliance".equalsIgnoreCase(co.category()))
                    .thenComparing(co -> co.hours() == null ? BigDecimal.valueOf(9999) : co.hours())
                    .thenComparing(Course::courseId)).limit(1).toList();   // one course per missing skill keeps the path short
            if (options.isEmpty()) { uncovered.add(Map.of("id", k, "name", skills.get(k).name())); continue; }
            for (Course co : options) {
                Map<String, Object> m = picked.computeIfAbsent(co.courseId(), id -> {
                    Map<String, Object> v = new LinkedHashMap<>(Views.course(co)); v.put("skills", new ArrayList<String>()); v.put("enrolled", enrolled.contains(co.courseId())); return v;
                });
                @SuppressWarnings("unchecked") List<String> ks = (List<String>) m.get("skills");
                if (!ks.contains(skills.get(k).name())) ks.add(skills.get(k).name());
            }
        }
        long held = rows.stream().filter(r -> !MISSING.equals(r.get("state"))).count();
        BigDecimal hours = picked.values().stream().map(m -> (BigDecimal) m.get("durationHours")).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        out.put("target", positionView(target)); out.put("skills", rows);
        out.put("readiness", Math.round(held * 100.0 / target.skills().size()));
        out.put("courses", new ArrayList<>(picked.values())); out.put("uncoveredSkills", uncovered);
        out.put("totalHours", hours.setScale(1, RoundingMode.HALF_UP)); out.put("coursesWithoutDuration", picked.values().stream().filter(m -> m.get("durationHours") == null).count());
        out.put("pathId", careerPathId(emp, target.id()));
        out.put("note", "Skills marked ROLE are implied by your current position and seniority; TRAINING ones by courses you completed. A plan prepares you for a review; it does not promote anyone.");
        return out;
    }

    static String careerPathId(UUID emp, String target) { return CAREER_PREFIX + emp.toString().substring(0, 8) + "-" + target; }

    /** Saves the plan as a personal learning path and enrols the person in its free courses (free courses need no approval). */
    public Map<String, Object> start(Caller c, String currentId, String targetId) {
        c.require("EMPLOYEE");
        Map<String, Object> plan = plan(c, c.employeeId(), currentId, targetId);
        if (plan.get("target") == null) throw ApiException.invalid("VALIDATION_FAILED", "Choose a target position");
        @SuppressWarnings("unchecked") List<Map<String, Object>> courses = (List<Map<String, Object>>) plan.get("courses");
        if (courses.isEmpty()) throw ApiException.invalid("NOTHING_TO_PLAN", "You already have every skill this position needs, so there is no course to plan");
        Snapshot s = data.get(); LocalDate ref = s.config.referenceDate();
        String pathId = (String) plan.get("pathId");
        boolean already = s.pathAssignments.stream().anyMatch(a -> a.id().equals(pathId));
        @SuppressWarnings("unchecked") Map<String, Object> cur = (Map<String, Object>) plan.get("current");
        @SuppressWarnings("unchecked") Map<String, Object> tgt = (Map<String, Object>) plan.get("target");
        String name = "Career path: " + (cur == null ? "current role" : cur.get("title")) + " → " + tgt.get("title");
        if (!already) {
            jdbc.update("insert into learning_path(path_id, name) values (?, ?) on conflict (path_id) do update set name = excluded.name", pathId, name);
            jdbc.update("delete from learning_path_module where path_id = ?", pathId);
            int seq = 1;
            for (Map<String, Object> co : courses) { jdbc.update("insert into learning_path_module(path_id, module_id, course_id, mandatory, sequence) values (?,?,?,true,?)", pathId, "M" + seq, co.get("id"), seq); seq++; }
            jdbc.update("insert into learning_path_assignment(assignment_id, employee_id, path_id, assigned_date, target_date) values (?,?,?,?,?)", pathId, c.employeeId(), pathId, ref, ref.plusMonths(6));
            data.invalidate();
        }
        int enrolledNow = 0;
        for (Map<String, Object> co : courses) {
            if (!Boolean.TRUE.equals(co.get("free")) || Boolean.TRUE.equals(co.get("enrolled"))) continue;
            try { learning.enrolFree(c, String.valueOf(co.get("id"))); enrolledNow++; } catch (ApiException ex) { /* already enrolled or no longer offered: the path still lists it */ }
        }
        if (!already) audit.record(c, "CAREER_PATH_STARTED", "learning_path", pathId, null, Map.of("target", targetId, "courses", courses.size(), "enrolled", enrolledNow));
        data.invalidate();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pathId", pathId); out.put("name", name); out.put("alreadyStarted", already); out.put("courses", courses.size()); out.put("enrolled", enrolledNow); out.put("route", "/employee/paths");
        return out;
    }

    // ------------------------------------------------------------------ workforce view
    public record Assumptions(double targetSeniorShare, double readiness, double juniorFloor) {
        public Assumptions {
            if (targetSeniorShare < 0 || targetSeniorShare > 1 || readiness <= 0 || readiness > 1 || juniorFloor < 0 || juniorFloor > 1)
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Shares are between 0 and 100 %");
        }
    }

    private static final class Bucket {
        final String key, title, family; int headcount, junior, experienced, senior, unknown, ready, close;
        Bucket(String key, String title, String family) { this.key = key; this.title = title; this.family = family; }
    }

    public Map<String, Object> workforce(Caller c, Assumptions a) {
        c.require("MANAGER", "TRAINING");
        Index i = index(); Snapshot s = i.snap(); LocalDate ref = s.config.referenceDate();
        Map<String, Bucket> byPos = new LinkedHashMap<>(), byFam = new LinkedHashMap<>();
        Map<String, int[]> skillNeed = new LinkedHashMap<>();             // skill -> [people needing it, holding, holding through training only]
        Map<String, Set<String>> skillPositions = new LinkedHashMap<>();
        Map<String, Integer> unmapped = new TreeMap<>(); int scopeCount = 0;
        for (UUID id : scope.activeVisible(c)) {
            Emp e = s.emp(id); if (e == null || !e.active(ref)) continue;
            if (c.is("MANAGER") && id.equals(c.employeeId())) continue;
            scopeCount++;
            Position p = positionOf(e);
            if (p == null) { unmapped.merge(e.jobTitle() == null || e.jobTitle().isBlank() ? "(no job title)" : e.jobTitle(), 1, Integer::sum); continue; }
            String sen = i.seniority().get(id);
            Set<String> role = new HashSet<>(impliedSkills(p, sen)); Map<String, List<String>> ev = evidence(id);
            long held = p.skills().stream().filter(k -> role.contains(k) || ev.containsKey(k)).count();
            double coverage = held / (double) p.skills().size();
            for (Bucket b : List.of(byPos.computeIfAbsent(p.id(), k -> new Bucket(p.id(), p.title(), p.family())), byFam.computeIfAbsent(p.family(), k -> new Bucket(p.family(), p.family(), p.family())))) {
                b.headcount++;
                if ("Senior".equals(sen)) b.senior++; else if ("Junior".equals(sen)) b.junior++; else if ("Expér.".equals(sen)) b.experienced++; else b.unknown++;
                if (!"Senior".equals(sen)) { if (coverage >= a.readiness()) b.ready++; else if (coverage >= Math.max(0.6, a.readiness() - 0.2)) b.close++; }   // close: at least one skill beyond what the role implies
            }
            for (String k : p.skills()) {
                int[] n = skillNeed.computeIfAbsent(k, x -> new int[3]); n[0]++;
                if (role.contains(k) || ev.containsKey(k)) n[1]++;
                if (!role.contains(k) && ev.containsKey(k)) n[2]++;
                skillPositions.computeIfAbsent(k, x -> new TreeSet<>()).add(p.title());
            }
        }
        List<Map<String, Object>> families = byFam.values().stream().map(b -> bucketView(b, a)).toList();
        List<Map<String, Object>> rows = byPos.values().stream().sorted(Comparator.comparing((Bucket b) -> b.family).thenComparing(b -> positions.get(b.key).rank()).thenComparing(b -> b.title)).map(b -> bucketView(b, a)).toList();
        List<Map<String, Object>> skillRows = new ArrayList<>();
        for (var en : skillNeed.entrySet()) {
            int[] n = en.getValue(); Skill k = skills.get(en.getKey());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", k.id()); m.put("name", k.name()); m.put("peopleNeeding", n[0]); m.put("peopleWithSkill", n[1]); m.put("throughTraining", n[2]);
            m.put("coverage", n[0] == 0 ? null : Math.round(n[1] * 100.0 / n[0])); m.put("gap", n[0] - n[1]);
            m.put("courses", i.offer().get(k.id()).size()); m.put("noCourse", i.offer().get(k.id()).isEmpty()); m.put("positions", skillPositions.get(k.id()));
            m.put("draftPending", i.offer().get(k.id()).isEmpty() && c.is("TRAINING") && pendingDraft(k.id()) != null);
            skillRows.add(m);
        }
        skillRows.sort(Comparator.comparing((Map<String, Object> m) -> !Boolean.TRUE.equals(m.get("noCourse"))).thenComparing(m -> -((Integer) m.get("gap"))));
        Bucket total = new Bucket("ALL", "All", "All");
        for (Bucket b : byFam.values()) { total.headcount += b.headcount; total.junior += b.junior; total.experienced += b.experienced; total.senior += b.senior; total.unknown += b.unknown; total.ready += b.ready; total.close += b.close; }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scope", c.is("MANAGER") ? "TEAM" : "COMPANY"); out.put("referenceDate", ref);
        out.put("people", scopeCount); out.put("mapped", total.headcount); out.put("unmapped", scopeCount - total.headcount);
        out.put("unmappedTitles", unmapped.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(8).map(x -> Map.of("jobTitle", x.getKey(), "people", x.getValue())).toList());
        out.put("total", bucketView(total, a)); out.put("families", families); out.put("positions", rows); out.put("skills", skillRows);
        out.put("assumptions", Map.of("targetSeniorShare", Math.round(a.targetSeniorShare() * 100), "readiness", Math.round(a.readiness() * 100), "juniorFloor", Math.round(a.juniorFloor() * 100),
                "impliedSkills", "Senior: all skills of the position; Experienced: the first half; Junior: none. Completed courses add skills on top.",
                "framework", about));
        return out;
    }

    private Map<String, Object> bucketView(Bucket b, Assumptions a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", b.key); m.put("title", b.title); m.put("family", b.family); m.put("headcount", b.headcount);
        m.put("junior", b.junior); m.put("experienced", b.experienced); m.put("senior", b.senior); m.put("unknownSeniority", b.unknown);
        m.put("seniorShare", b.headcount == 0 ? null : Math.round(b.senior * 100.0 / b.headcount));
        m.put("readyForReview", b.ready); m.put("closeToReady", b.close);
        Signal sg = recommend(b.headcount, b.junior, b.senior, b.ready, b.close, a);
        int need = sg.need(), promote = sg.promote(), train = sg.train(), hire = sg.hire(), hireJuniors = sg.hireJuniors(); String action = sg.action();
        m.put("seniorsNeeded", Math.max(0, need)); m.put("promote", promote); m.put("trainToSenior", train); m.put("hireSeniors", hire); m.put("hireJuniors", hireJuniors);
        m.put("action", action); m.put("why", why(action, b, need, promote, train, hire, hireJuniors, a));
        return m;
    }

    /** The train-or-hire signal for one group of people. Seniors short of the target come first from people ready for review, then from people close to ready, then from hiring. */
    public record Signal(int need, int promote, int train, int hire, int hireJuniors, String action) {}

    public static Signal recommend(int headcount, int junior, int senior, int ready, int close, Assumptions a) {
        int need = (int) Math.ceil(a.targetSeniorShare() * headcount - 1e-9) - senior;
        if (need > 0) {
            int promote = Math.min(need, ready), train = Math.min(need - promote, close), hire = need - promote - train;
            return new Signal(need, promote, train, hire, 0, hire > promote + train ? "HIRE_SENIORS" : train > 0 ? "TRAIN_TO_SENIOR" : "PROMOTE");
        }
        int juniors = Math.max(0, (int) Math.ceil(a.juniorFloor() * headcount - 1e-9) - junior);
        return new Signal(need, 0, 0, 0, juniors, juniors > 0 ? "GROW_JUNIORS" : "BALANCED");
    }

    private static String why(String action, Bucket b, int need, int promote, int train, int hire, int juniors, Assumptions a) {
        String share = b.headcount == 0 ? "0" : String.valueOf(Math.round(b.senior * 100.0 / b.headcount));
        return switch (action) {
            case "HIRE_SENIORS" -> share + "% seniors against a " + Math.round(a.targetSeniorShare() * 100) + "% target: " + need + " more needed, only " + (promote + train) + " can get there from inside. Hire " + hire + ".";
            case "TRAIN_TO_SENIOR" -> need + " more seniors needed: " + promote + " ready for review now, " + train + " close enough to train, " + hire + " to hire.";
            case "PROMOTE" -> need + " more seniors needed and " + promote + " people are ready for a review.";
            case "GROW_JUNIORS" -> share + "% seniors, at or above target, but only " + b.junior + " juniors: hire " + juniors + " to build the next generation.";
            default -> share + "% seniors and enough juniors: no hiring signal.";
        };
    }

    public Map<String, Object> framework() {
        Index i = index();
        List<Map<String, Object>> ks = skills.values().stream().map(k -> {
            Map<String, Object> m = new LinkedHashMap<>(); m.put("id", k.id()); m.put("name", k.name()); m.put("courses", i.offer().get(k.id()).size());
            m.put("positions", positions.values().stream().filter(p -> p.skills().contains(k.id())).map(Position::title).toList()); return m;
        }).toList();
        return Map.of("about", about, "skills", ks, "positions", positions());
    }

    // ------------------------------------------------------------------ onboarding
    LocalDate startOf(Emp e) { return e.intern() != null ? e.intern() : e.entry(); }

    /** Core company modules, then one starter course for each of the position's first three skills, then the optional welcome module. */
    public Map<String, Object> onboardingTemplate(Position p) {
        Index i = index(); Snapshot s = i.snap();
        String pathId = ONBOARDING_PREFIX + (p == null ? "general" : p.id());
        List<Map<String, Object>> modules = new ArrayList<>(); Set<String> used = new HashSet<>();
        for (String id : onboardingCore) addModule(s, modules, used, id, true, "Company basics");
        if (p != null) for (String k : p.skills().subList(0, Math.min(3, p.skills().size()))) {
            i.offer().get(k).stream().filter(co -> !used.contains(co.courseId()) && !"Compliance".equalsIgnoreCase(co.category()))
                    .min(Comparator.comparing((Course co) -> co.hours() == null ? BigDecimal.valueOf(9999) : co.hours()).thenComparing(Course::courseId))
                    .ifPresent(co -> addModule(s, modules, used, co.courseId(), true, skills.get(k).name()));
        }
        for (String id : onboardingOptional) addModule(s, modules, used, id, false, "Getting started");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pathId", pathId); m.put("name", "KLx onboarding: " + (p == null ? "general" : p.title())); m.put("position", p == null ? null : p.title()); m.put("modules", modules);
        return m;
    }

    private static void addModule(Snapshot s, List<Map<String, Object>> modules, Set<String> used, String courseId, boolean mandatory, String why) {
        Course co = s.courses.get(courseId);
        if (co == null || !co.orderable() || !used.add(courseId)) return;
        modules.add(Map.of("courseId", courseId, "title", String.valueOf(co.title()), "mandatory", mandatory, "why", why, "durationHours", co.hours() == null ? "" : co.hours()));
    }

    public Map<String, Object> onboarding(Caller c) {
        c.require("MANAGER", "TRAINING");
        Index i = index(); Snapshot s = i.snap(); LocalDate ref = s.config.referenceDate(), from = ref.minusDays(onboardingWindowDays);
        Map<String, PathAssign> assigned = new HashMap<>();
        for (PathAssign a : s.pathAssignments) if (a.pathId().startsWith(ONBOARDING_PREFIX)) assigned.put(a.employeeId().toString(), a);
        List<Map<String, Object>> rows = new ArrayList<>(); Map<String, Integer> byPath = new TreeMap<>();
        for (UUID id : scope.activeVisible(c)) {
            Emp e = s.emp(id); if (e == null || !e.active(ref) || id.equals(c.employeeId())) continue;
            LocalDate start = startOf(e);
            if (start == null || !start.isAfter(from) || start.isAfter(ref)) continue;
            Position p = positionOf(e); PathAssign a = assigned.get(id.toString());
            String pathId = a != null ? a.pathId() : ONBOARDING_PREFIX + (p == null ? "general" : p.id());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("employeeId", id); m.put("name", e.name()); m.put("jobTitle", e.jobTitle()); m.put("businessUnit", e.bu()); m.put("startDate", start);
            m.put("daysSinceStart", java.time.temporal.ChronoUnit.DAYS.between(start, ref)); m.put("position", p == null ? null : p.title());
            m.put("pathId", pathId); m.put("pathName", a != null ? s.pathNames.get(a.pathId()) : onboardingTemplate(p).get("name"));
            m.put("assigned", a != null); m.put("targetDate", a == null ? null : a.target());
            if (a != null) {
                List<PathModule> mods = s.pathModules.stream().filter(x -> x.pathId().equals(a.pathId()) && x.mandatory()).toList();
                Set<String> done = i.completed().getOrDefault(id, Set.of());
                long ok = mods.stream().filter(x -> done.contains(x.courseId())).count();
                m.put("progress", mods.isEmpty() ? null : Math.round(ok * 100.0 / mods.size()));
            } else m.put("progress", null);
            rows.add(m); if (a == null) byPath.merge(String.valueOf(m.get("pathName")), 1, Integer::sum);
        }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> (LocalDate) m.get("startDate")).reversed().thenComparing(m -> String.valueOf(m.get("name"))));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("referenceDate", ref); out.put("windowDays", onboardingWindowDays); out.put("targetDays", onboardingTargetDays);
        out.put("newcomers", rows); out.put("total", rows.size()); out.put("notAssigned", rows.stream().filter(m -> !Boolean.TRUE.equals(m.get("assigned"))).count());
        out.put("toAssignByPath", byPath);
        return out;
    }

    public List<Map<String, Object>> onboardingTemplates() {
        List<Map<String, Object>> l = new ArrayList<>(); l.add(onboardingTemplate(null));
        for (Position p : positions.values()) l.add(onboardingTemplate(p));
        return l;
    }

    /** Gives each listed newcomer (all those not yet onboarded when the list is empty) the onboarding path of their position. */
    public Map<String, Object> assignOnboarding(Caller c, List<String> employeeIds) {
        c.require("MANAGER", "TRAINING");
        Map<String, Object> view = onboarding(c);
        Set<String> wanted = employeeIds == null || employeeIds.isEmpty() ? null : new HashSet<>(employeeIds);
        Snapshot s = data.get(); LocalDate ref = s.config.referenceDate();
        int done = 0; List<String> skipped = new ArrayList<>();
        @SuppressWarnings("unchecked") List<Map<String, Object>> rows = (List<Map<String, Object>>) view.get("newcomers");
        if (wanted != null) for (String w : wanted) if (rows.stream().noneMatch(r -> r.get("employeeId").toString().equals(w))) { audit.deny(c, "ONBOARDING_DENIED", "employee", w); skipped.add(w); }
        Set<String> created = new HashSet<>(s.pathNames.keySet());
        for (Map<String, Object> r : rows) {
            UUID id = (UUID) r.get("employeeId");
            if (wanted != null && !wanted.contains(id.toString())) continue;
            if (Boolean.TRUE.equals(r.get("assigned"))) { skipped.add(id.toString()); continue; }
            Position p = positionOf(s.emp(id));
            Map<String, Object> t = onboardingTemplate(p);
            String pathId = (String) t.get("pathId");
            if (created.add(pathId)) {
                jdbc.update("insert into learning_path(path_id, name) values (?, ?) on conflict (path_id) do nothing", pathId, t.get("name"));
                @SuppressWarnings("unchecked") List<Map<String, Object>> mods = (List<Map<String, Object>>) t.get("modules");
                int seq = 1;
                for (Map<String, Object> m : mods) { jdbc.update("insert into learning_path_module(path_id, module_id, course_id, mandatory, sequence) values (?,?,?,?,?) on conflict do nothing", pathId, "M" + seq, m.get("courseId"), m.get("mandatory"), seq); seq++; }
            }
            LocalDate start = (LocalDate) r.get("startDate");
            LocalDate target = start.plusDays(onboardingTargetDays); if (target.isBefore(ref.plusDays(14))) target = ref.plusDays(14);
            String assignment = ONBOARDING_PREFIX + id;
            int n = jdbc.update("insert into learning_path_assignment(assignment_id, employee_id, path_id, assigned_date, target_date) values (?,?,?,?,?) on conflict do nothing", assignment, id, pathId, ref, target);
            if (n == 0) { skipped.add(id.toString()); continue; }
            notes.notify(id, "EMPLOYEE", "LEARNING_PATH_ASSIGNED", "Welcome! Your onboarding path: " + t.get("name"), "Target date " + target, "learning_path", pathId, "ONBOARDING:" + id);
            done++;
        }
        if (done > 0) audit.record(c, "ONBOARDING_ASSIGNED", "learning_path", "onboarding", null, Map.of("assigned", done, "skipped", skipped.size()));
        data.invalidate();
        return Map.of("assigned", done, "skipped", skipped.size(), "route", c.is("TRAINING") ? "/training/onboarding" : "/manager/onboarding");
    }

    // ------------------------------------------------------------------ course drafts for skills the catalogue does not cover
    public Map<String, Object> draftFor(Caller c, String skillId, boolean force) {
        c.require("TRAINING");
        Skill k = skills.get(skillId);
        if (k == null) throw ApiException.notFound();
        Index i = index();
        List<Map<String, Object>> existing = i.offer().get(k.id()).stream().limit(5).map(Views::course).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("skill", Map.of("id", k.id(), "name", k.name()));
        out.put("existing", existing);
        if (!existing.isEmpty() && !force) { out.put("draft", null); out.put("note", "The catalogue already has courses for this skill. Link one instead, or ask again to draft a new one anyway."); return out; }
        String pending = pendingDraft(k.id());
        if (pending != null) { out.put("draft", draftView(pending)); out.put("alreadyDrafted", true); out.put("note", "A draft for this skill is already waiting for review."); return out; }
        out.put("draft", createDraft(c, k));
        return out;
    }

    /** What a draft would contain, without saving it (shown on the assistant card before Confirm). */
    public Map<String, Object> draftPreview(String skillId) {
        Skill k = skills.get(skillId);
        if (k == null) throw ApiException.notFound();
        List<String> topics = topics(k);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("skillId", k.id()); m.put("skill", k.name()); m.put("title", draftTitle(k)); m.put("topics", topics);
        m.put("durationHours", BigDecimal.valueOf(topics.size() * 1.5).setScale(1, RoundingMode.HALF_UP)); m.put("provider", "Internal"); m.put("category", "Strategic"); m.put("costEur", BigDecimal.ZERO);
        m.put("neededBy", positions.values().stream().filter(p -> p.skills().contains(k.id())).map(Position::title).toList());
        m.put("existing", index().offer().get(k.id()).size());
        return m;
    }

    private static String draftTitle(Skill k) { return k.draftTitle() != null ? k.draftTitle() : k.name() + ": essentials"; }
    private static List<String> topics(Skill k) {
        if (!k.topics().isEmpty()) return k.topics();
        return List.of("Why " + k.name().toLowerCase(Locale.ROOT) + " matters at KLx", "Core concepts and vocabulary", "Hands-on exercise on a real case", "Common mistakes and how to avoid them", "Where to go next");
    }

    synchronized Map<String, Object> createDraft(Caller c, Skill k) {
        Map<String, Object> pv = draftPreview(k.id());
        Integer next = jdbc.queryForObject("select coalesce(max(substr(course_id,2)::int),0)+1 from course where course_id ~ '^C[0-9]+$'", Integer.class);
        String id = String.format("C%05d", next);
        @SuppressWarnings("unchecked") List<String> topics = (List<String>) pv.get("topics");
        StringBuilder outline = new StringBuilder("Draft prepared by the assistant for the skill “" + k.name() + "”, needed by: " + String.join(", ", (List<String>) pv.get("neededBy")) + ". No catalogue course covered it. Outline:");
        for (int n = 0; n < topics.size(); n++) outline.append("\n").append(n + 1).append(". ").append(topics.get(n));
        outline.append("\nReview the content, set the real link and publish it to make it available.");
        jdbc.update("insert into provider(code, name) values ('Internal', 'Internal') on conflict do nothing");
        jdbc.update("insert into course(course_id, provider, title, description, category, duration_hours, cost_eur, active, external_url, origin) values (?, 'Internal', ?, ?, 'Strategic', ?, 0, false, ?, 'AI_DRAFT')",
                id, pv.get("title"), outline.toString(), pv.get("durationHours"), "https://learning.example.invalid/drafts/" + id);
        jdbc.update("insert into skill_course_link(skill_id, course_id, source, created_by) values (?, ?, 'AI_DRAFT', ?) on conflict do nothing", k.id(), id, c.employeeId());
        audit.record(c, "COURSE_DRAFTED", "course", id, null, Map.of("skill", k.id(), "title", pv.get("title")));
        data.invalidate();
        return draftView(id);
    }

    /** The draft for a skill still waiting for Training's review, if any: a skill gets one draft at a time. */
    String pendingDraft(String skillId) {
        var l = jdbc.queryForList("select c.course_id from skill_course_link l join course c on c.course_id = l.course_id where l.skill_id = ? and l.source = 'AI_DRAFT' and c.origin = 'AI_DRAFT' and not c.active order by c.course_id limit 1", String.class, skillId);
        return l.isEmpty() ? null : l.get(0);
    }

    public Map<String, Object> draftView(String id) {
        var rows = jdbc.queryForList("""
            select c.course_id, c.title, c.description, c.duration_hours, c.cost_eur, c.active, c.external_url, c.origin, c.version, l.skill_id
            from course c left join skill_course_link l on l.course_id = c.course_id and l.source = 'AI_DRAFT' where c.course_id = ?""", id);
        if (rows.isEmpty()) throw ApiException.notFound();
        var r = rows.get(0);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.get("course_id")); m.put("title", r.get("title")); m.put("description", r.get("description")); m.put("durationHours", r.get("duration_hours"));
        m.put("costEur", r.get("cost_eur")); m.put("url", r.get("external_url")); m.put("version", r.get("version"));
        String skill = (String) r.get("skill_id"); m.put("skillId", skill); m.put("skill", skill == null || !skills.containsKey(skill) ? null : skills.get(skill).name());
        boolean active = Boolean.TRUE.equals(r.get("active"));
        m.put("status", "AI_DRAFT_REJECTED".equals(r.get("origin")) ? "REJECTED" : active ? "PUBLISHED" : "AWAITING_REVIEW");
        return m;
    }

    public List<Map<String, Object>> drafts(Caller c) {
        c.require("TRAINING");
        return jdbc.queryForList("select course_id from course where origin in ('AI_DRAFT', 'AI_DRAFT_REJECTED') order by course_id desc", String.class).stream().map(this::draftView).toList();
    }

    public Map<String, Object> publish(Caller c, String id) {
        c.require("TRAINING");
        Map<String, Object> before = draftView(id);
        if (!"AWAITING_REVIEW".equals(before.get("status"))) throw ApiException.invalid("DRAFT_NOT_PENDING", "Only a draft awaiting review can be published");
        jdbc.update("update course set active = true, version = version + 1, updated_at = now() where course_id = ? and origin = 'AI_DRAFT'", id);
        data.invalidate();
        Map<String, Object> after = draftView(id);
        audit.record(c, "COURSE_DRAFT_PUBLISHED", "course", id, before, after);
        return after;
    }

    public Map<String, Object> reject(Caller c, String id, String reason) {
        c.require("TRAINING");
        Map<String, Object> before = draftView(id);
        if (!"AWAITING_REVIEW".equals(before.get("status"))) throw ApiException.invalid("DRAFT_NOT_PENDING", "Only a draft awaiting review can be rejected");
        if (reason == null || reason.strip().length() < 3) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_REQUIRED", "A reason is required", Map.of("reason", "required"));
        jdbc.update("update course set origin = 'AI_DRAFT_REJECTED', version = version + 1, updated_at = now() where course_id = ?", id);
        data.invalidate();
        Map<String, Object> after = draftView(id);
        audit.record(c, "COURSE_DRAFT_REJECTED", "course", id, before, Map.of("status", "REJECTED", "reason", reason.strip()));
        return after;
    }

    public Set<String> skillIds() { return skills.keySet(); }
    public Skill skill(String id) { return skills.get(id); }
    public Position position(String id) { return positions.get(id); }

    /** A position named in free text ("tech lead", "data engineer"), for the assistant. */
    public Position findPosition(String text) {
        if (text == null) return null;
        String t = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ") + " ";
        Position best = null; int bestLen = 0;
        for (Position p : positions.values()) {
            List<String> names = new ArrayList<>(List.of(p.title())); names.addAll(p.hrTitles());
            for (String n : names) {
                String k = " " + n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip() + " ";
                if (t.contains(k) && k.length() > bestLen) { best = p; bestLen = k.length(); }
            }
        }
        return best;
    }

    /** A skill named in free text ("mainframe", "mentoring", "docker"): its name, its id as a whole word, then its course keywords. */
    public Skill findSkill(String text) {
        if (text == null) return null;
        String t = text.toLowerCase(Locale.ROOT);
        for (Skill k : skills.values()) if (t.contains(k.name().toLowerCase(Locale.ROOT))) return k;
        for (Skill k : skills.values()) if (Pattern.compile("\\b" + Pattern.quote(k.id()) + "\\b").matcher(t).find()) return k;
        for (Skill k : skills.values()) if (k.rx().matcher(text).find()) return k;
        return null;
    }
}
