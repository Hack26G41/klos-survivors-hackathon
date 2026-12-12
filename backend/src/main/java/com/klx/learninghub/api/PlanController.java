package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;

/** Employee plan and calendar (ICS), manager heatmap and at-risk list, saved filters. */
@RestController
@RequestMapping("/api/v1")
public class PlanController {
    private final JdbcTemplate jdbc; private final DataService data; private final ScopeService scope; private final ComplianceEngine engine; private final AuditService audit;
    private static final SecureRandom RNG = new SecureRandom();

    public PlanController(JdbcTemplate jdbc, DataService data, ScopeService scope, ComplianceEngine engine, AuditService audit) {
        this.jdbc = jdbc; this.data = data; this.scope = scope; this.engine = engine; this.audit = audit;
    }

    // ------------------------------------------------------------------ my plan
    @GetMapping("/plan")
    public Map<String, Object> plan(Caller c) {
        c.require("EMPLOYEE");
        Snapshot s = data.get(); List<Map<String, Object>> items = new ArrayList<>();
        for (Assignment a : s.assignments) {
            if (!a.employeeId().equals(c.employeeId())) continue;
            boolean active = "ACTIVE".equals(a.state());
            if (!active && !"RECOMMENDED".equals(a.type())) continue;
            if ("RECOMMENDED".equals(a.type()) && !active) continue;      // accepted recommendations appear through their enrolment
            Course co = s.courses.get(a.courseId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", "MANDATORY".equals(a.type()) ? "ASSIGNED" : "RECOMMENDED".equals(a.type()) ? "RECOMMENDED" : "ENROLLED");
            m.put("title", co == null ? a.courseId() : co.title()); m.put("courseId", a.courseId()); m.put("url", co == null ? null : co.url());
            m.put("status", "RECOMMENDED".equals(a.type()) ? "Awaiting your decision" : "In progress"); m.put("date", a.target() == null ? null : a.target().toString()); m.put("id", a.id());
            m.put("orderable", co != null && co.orderable());
            items.add(m);
        }
        for (Request r : s.requests.values()) {
            if (!r.employeeId().equals(c.employeeId()) || r.courseId() == null) continue;
            Course co = s.courses.get(r.courseId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", "REQUESTED"); m.put("title", co == null ? r.courseId() : co.title()); m.put("courseId", r.courseId()); m.put("url", "APPROVED".equals(r.state()) && co != null ? co.url() : null);
            m.put("status", r.state() + ("PENDING".equals(r.state()) && r.stage() != null ? " · " + r.stage() : "")); m.put("date", r.date() == null ? null : r.date().toString()); m.put("id", r.requestId());
            m.put("state", r.state()); m.put("stage", r.stage());
            items.add(m);
        }
        items.sort(Comparator.comparing((Map<String, Object> m) -> order(String.valueOf(m.get("kind")))).thenComparing(m -> String.valueOf(m.get("date") == null ? "9999" : m.get("date"))));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Map<String, Object> m : items) counts.merge(String.valueOf(m.get("kind")), 1, Integer::sum);
        return Map.of("items", items, "counts", counts);
    }
    private static int order(String k) { return switch (k) { case "ASSIGNED" -> 0; case "RECOMMENDED" -> 1; case "ENROLLED" -> 2; default -> 3; }; }

    // ------------------------------------------------------------------ calendar
    List<Ics.Event> eventsFor(UUID emp) {
        Snapshot s = data.get(); List<Ics.Event> out = new ArrayList<>();
        for (Obligation o : engine.compute(s).byEmployeeObl().getOrDefault(emp, List.of())) {
            if (o.deadline() == null) continue;
            boolean done = "COMPLETED".equals(o.trainingStatus());
            out.add(new Ics.Event("obl-" + emp + "-" + o.key().hashCode(), o.deadline(), (done ? "[Done] " : "Deadline: ") + o.title(), "Status: " + o.compliance() + (o.late() ? " (late)" : "")));
        }
        for (Cert ce : s.certs) if (ce.employeeId().equals(emp) && ce.expires() != null && ce.relevant())
            out.add(new Ics.Event("cert-" + ce.certId(), ce.expires(), "Certification expires: " + ce.name(), ce.issuer()));
        for (Assignment a : s.assignments) if (a.employeeId().equals(emp) && "ACTIVE".equals(a.state()) && a.target() != null && !"RECOMMENDED".equals(a.type())) {
            Course co = s.courses.get(a.courseId());
            out.add(new Ics.Event("asg-" + a.id(), a.target(), "Target date: " + (co == null ? a.courseId() : co.title()), null));
        }
        out.sort(Comparator.comparing(Ics.Event::date).thenComparing(Ics.Event::uid));
        return out;
    }

    @GetMapping("/calendar/events")
    public List<Map<String, Object>> events(Caller c) {
        c.require("EMPLOYEE");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Ics.Event e : eventsFor(c.employeeId())) out.add(Map.of("id", e.uid(), "date", e.date().toString(), "title", e.summary(), "detail", String.valueOf(e.description() == null ? "" : e.description())));
        return out;
    }

    @GetMapping(value = "/calendar.ics", produces = "text/calendar;charset=UTF-8")
    public ResponseEntity<byte[]> ics(Caller c) {
        c.require("EMPLOYEE");
        byte[] b = Ics.calendar("My learning deadlines", data.get().config.referenceDate(), eventsFor(c.employeeId())).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"learning-deadlines.ics\"").contentType(MediaType.parseMediaType("text/calendar;charset=UTF-8")).body(b);
    }

    private String token(UUID emp, boolean rotate) {
        List<String> t = jdbc.queryForList("select token from calendar_token where employee_id = ?", String.class, emp);
        if (!t.isEmpty() && !rotate) return t.get(0);
        byte[] raw = new byte[24]; RNG.nextBytes(raw); String tok = HexFormat.of().formatHex(raw);
        jdbc.update("insert into calendar_token(employee_id, token) values (?,?) on conflict (employee_id) do update set token = excluded.token, created_at = now()", emp, tok);
        return tok;
    }

    /** Subscribe link (secret URL; rotate or revoke at any time). */
    @GetMapping("/calendar/subscription")
    public Map<String, Object> subscription(Caller c) {
        c.require("EMPLOYEE");
        List<String> t = jdbc.queryForList("select token from calendar_token where employee_id = ?", String.class, c.employeeId());
        return t.isEmpty() ? Map.of("enabled", false) : Map.of("enabled", true, "path", "/api/v1/calendar/feed/" + t.get(0) + ".ics");
    }

    @PostMapping("/calendar/subscription")
    public Map<String, Object> enable(Caller c, @RequestParam(defaultValue = "false") boolean rotate) {
        c.require("EMPLOYEE");
        String tok = token(c.employeeId(), rotate);
        audit.record(c, rotate ? "CALENDAR_LINK_ROTATED" : "CALENDAR_LINK_ENABLED", "employee", c.id(), null, Map.of("enabled", true));
        return Map.of("enabled", true, "path", "/api/v1/calendar/feed/" + tok + ".ics");
    }

    @DeleteMapping("/calendar/subscription")
    public Map<String, Object> disable(Caller c) {
        c.require("EMPLOYEE");
        jdbc.update("delete from calendar_token where employee_id = ?", c.employeeId());
        audit.record(c, "CALENDAR_LINK_REVOKED", "employee", c.id(), null, Map.of("enabled", false));
        return Map.of("enabled", false);
    }

    /** Public feed: the secret token is the credential. */
    @GetMapping(value = "/calendar/feed/{token}.ics", produces = "text/calendar;charset=UTF-8")
    public ResponseEntity<byte[]> feed(@PathVariable String token) {
        if (token == null || !token.matches("[0-9a-f]{48}")) throw ApiException.notFound();
        List<UUID> e = jdbc.queryForList("select employee_id from calendar_token where token = ?", UUID.class, token);
        if (e.isEmpty()) throw ApiException.notFound();
        var emp = data.get().emp(e.get(0));
        if (emp == null || !emp.active(data.get().config.referenceDate())) throw ApiException.notFound();
        byte[] b = Ics.calendar("My learning deadlines", data.get().config.referenceDate(), eventsFor(e.get(0))).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "private, no-store").header("X-Robots-Tag", "noindex").contentType(MediaType.parseMediaType("text/calendar;charset=UTF-8")).body(b);
    }

    // ------------------------------------------------------------------ heatmap and at-risk
    private static final List<String> SEVERITY = List.of(ComplianceEngine.NON_COMPLIANT, ComplianceEngine.AT_RISK, ComplianceEngine.UNRESOLVED, ComplianceEngine.COMPLIANT);

    @GetMapping("/team/heatmap")
    public Map<String, Object> heatmap(Caller c, @RequestParam(required = false) String q, @RequestParam(required = false) String team, @RequestParam(required = false) String status,
                                       @RequestParam(required = false) String bu, @RequestParam(required = false) Integer columns, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("MANAGER", "TRAINING");
        Snapshot s = data.get(); ComplianceResult r = engine.compute(s);
        if (status != null && !SEVERITY.contains(status)) throw ApiException.invalid("BAD_STATUS", "Unknown status");
        int cols = Math.max(1, Math.min(columns == null ? 12 : columns, 30));
        Set<UUID> people = new LinkedHashSet<>();
        for (UUID id : scope.activeVisible(c)) {
            Emp e = s.emp(id);
            if (q != null && !q.isBlank() && !e.name().toLowerCase().contains(q.strip().toLowerCase())) continue;
            if (team != null && !team.isBlank() && !team.equals(e.team())) continue;
            if (bu != null && !bu.isBlank() && !bu.equals(e.bu())) continue;
            people.add(id);
        }
        Map<String, int[]> freq = new HashMap<>(); Map<String, String> titles = new HashMap<>();
        for (UUID id : people) for (Obligation o : r.byEmployeeObl().getOrDefault(id, List.of())) { freq.computeIfAbsent(o.key(), k -> new int[1])[0]++; titles.putIfAbsent(o.key(), o.title()); }
        List<String> keys = new ArrayList<>(freq.keySet());
        keys.sort(Comparator.<String>comparingInt(k -> -freq.get(k)[0]).thenComparing(k -> String.valueOf(titles.get(k))));
        if (keys.size() > cols) keys = keys.subList(0, cols);
        List<Map<String, Object>> columnsOut = new ArrayList<>();
        for (String k : keys) columnsOut.add(Map.of("key", k, "title", String.valueOf(titles.get(k)), "people", freq.get(k)[0]));
        List<Map<String, Object>> rows = new ArrayList<>(); Set<String> teams = new TreeSet<>(), bus = new TreeSet<>();
        for (UUID id : scope.activeVisible(c)) { Emp e = s.emp(id); if (e.team() != null) teams.add(e.team()); if (e.bu() != null) bus.add(e.bu()); }
        for (UUID id : people) {
            Map<String, String> cells = new LinkedHashMap<>(); String worst = null; int wi = 99;
            Map<String, Obligation> mine = new HashMap<>();
            for (Obligation o : r.byEmployeeObl().getOrDefault(id, List.of())) mine.put(o.key(), o);
            for (String k : keys) { Obligation o = mine.get(k); cells.put(k, o == null ? null : o.compliance()); }
            for (Obligation o : mine.values()) { int i = SEVERITY.indexOf(o.compliance()); if (i >= 0 && i < wi) { wi = i; worst = o.compliance(); } }
            if (status != null && mine.values().stream().noneMatch(o -> status.equals(o.compliance()))) continue;
            Emp e = s.emp(id); Map<String, Object> m = new LinkedHashMap<>();
            m.put("employeeId", id); m.put("name", e.name()); m.put("team", e.team()); m.put("bu", e.bu()); m.put("worst", worst); m.put("cells", cells);
            rows.add(m);
        }
        rows.sort(Comparator.comparingInt((Map<String, Object> m) -> m.get("worst") == null ? 98 : SEVERITY.indexOf((String) m.get("worst"))).thenComparing(m -> String.valueOf(m.get("name"))));
        Page<Map<String, Object>> p = Page.of(rows, page, size);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("columns", columnsOut); out.put("items", p.items()); out.put("page", p.page()); out.put("size", p.size()); out.put("total", p.total());
        out.put("teams", teams); out.put("businessUnits", bus); out.put("referenceDate", s.config.referenceDate().toString());
        return out;
    }

    /** Open obligations (At Risk or already overdue) whose deadline is on or before the end of the reference month. */
    @GetMapping("/team/at-risk")
    public Page<Map<String, Object>> atRisk(Caller c, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("MANAGER", "TRAINING");
        Snapshot s = data.get(); LocalDate ref = s.config.referenceDate(), end = ref.withDayOfMonth(ref.lengthOfMonth());
        ComplianceResult r = engine.compute(s); List<Map<String, Object>> out = new ArrayList<>();
        for (UUID id : scope.activeVisible(c))
            for (Obligation o : r.byEmployeeObl().getOrDefault(id, List.of())) {
                if (!(ComplianceEngine.AT_RISK.equals(o.compliance()) || ComplianceEngine.NON_COMPLIANT.equals(o.compliance())) || o.deadline() == null || o.deadline().isAfter(end)) continue;
                Map<String, Object> m = new LinkedHashMap<>(); Emp e = s.emp(id);
                m.put("employeeId", id); m.put("employeeName", e.name()); m.put("team", e.team()); m.put("key", o.key()); m.put("title", o.title()); m.put("deadline", o.deadline().toString());
                m.put("compliance", o.compliance()); m.put("daysLeft", ComplianceEngine.daysUntil(ref, o.deadline()));
                out.add(m);
            }
        out.sort(Comparator.comparing((Map<String, Object> m) -> (String) m.get("deadline")).thenComparing(m -> String.valueOf(m.get("employeeName"))));
        return Page.of(out, page, size);
    }

    // ------------------------------------------------------------------ saved filters
    public record FilterBody(String page, String name, String query) {}
    private static final java.util.regex.Pattern QUERY = java.util.regex.Pattern.compile("[A-Za-z0-9_=&.%,:+~ -]{0,500}");
    private static final java.util.regex.Pattern PAGE = java.util.regex.Pattern.compile("[a-z0-9/_-]{1,60}");

    @GetMapping("/saved-filters")
    public List<Map<String, Object>> filters(Caller c, @RequestParam String page) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        if (!PAGE.matcher(page).matches()) throw ApiException.invalid("VALIDATION_FAILED", "Invalid page key");
        return new ArrayList<>(jdbc.queryForList("select id, name, query from saved_filter where employee_id = ? and page = ? order by name", c.employeeId(), page));
    }

    @PostMapping("/saved-filters")
    public Map<String, Object> saveFilter(Caller c, @RequestBody FilterBody b) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        Map<String, String> f = new LinkedHashMap<>();
        String name = b == null || b.name() == null ? "" : b.name().strip();
        if (name.isEmpty() || name.length() > 60) f.put("name", name.isEmpty() ? "required" : "too_long");
        if (b == null || b.page() == null || !PAGE.matcher(b.page()).matches()) f.put("page", "invalid");
        if (b == null || b.query() == null || !QUERY.matcher(b.query()).matches()) f.put("query", "invalid");
        if (!f.isEmpty()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Check the filter name and query", f);
        Integer n = jdbc.queryForObject("select count(*) from saved_filter where employee_id = ? and page = ?", Integer.class, c.employeeId(), b.page());
        if (n != null && n >= 20) throw ApiException.invalid("TOO_MANY_FILTERS", "Up to 20 saved filters per page");
        UUID id = UUID.randomUUID();
        jdbc.update("insert into saved_filter(id, employee_id, page, name, query) values (?,?,?,?,?) on conflict (employee_id, page, name) do update set query = excluded.query", id, c.employeeId(), b.page(), name, b.query());
        return Map.of("name", name, "page", b.page(), "query", b.query());
    }

    @DeleteMapping("/saved-filters/{id}")
    public Map<String, Object> deleteFilter(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE");
        UUID u = scope.parse(id);
        if (jdbc.update("delete from saved_filter where id = ? and employee_id = ?", u, c.employeeId()) == 0) throw ApiException.notFound();
        return Map.of("deleted", true);
    }
}
