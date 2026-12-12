package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.Course;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.net.URI;
import java.util.*;

@RestController
@RequestMapping("/api/v1/courses")
public class CatalogueController {
    private final DataService data; private final JdbcTemplate jdbc; private final AuditService audit;
    public CatalogueController(DataService data, JdbcTemplate jdbc, AuditService audit) { this.data = data; this.jdbc = jdbc; this.audit = audit; }

    @GetMapping
    public Page<Map<String, Object>> list(Caller c, @RequestParam(required = false) String q, @RequestParam(required = false) String provider, @RequestParam(required = false) String category,
                                          @RequestParam(required = false) Boolean active, @RequestParam(required = false) Boolean free, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        String needle = q == null ? null : q.toLowerCase();
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, java.time.LocalDate> mine = null;
        if (c.is("EMPLOYEE")) {
            var snap = data.get(); java.time.LocalDate ref = snap.config.referenceDate(); Map<String, java.time.LocalDate> m = new HashMap<>();
            for (var a : snap.activities) if (c.employeeId().equals(a.employeeId()) && a.courseId() != null && a.completed() && a.completionDate() != null && !a.completionDate().isAfter(ref)) m.merge(a.courseId(), a.completionDate(), (p1, p2) -> p1.isAfter(p2) ? p1 : p2);
            mine = m;
        }
        for (Course x : data.get().courses.values()) {
            if (!c.is("TRAINING") && !x.active()) continue;                    // non-Training roles see the active public catalogue only
            if (active != null && x.active() != active) continue;
            if (provider != null && !provider.equalsIgnoreCase(x.provider())) continue;
            if (category != null && !category.equalsIgnoreCase(x.category())) continue;
            if (free != null && (x.cost() != null && x.cost().signum() == 0) != free) continue;
            if (needle != null && !(String.valueOf(x.title()).toLowerCase().contains(needle) || x.courseId().toLowerCase().contains(needle))) continue;
            Map<String, Object> v = new LinkedHashMap<>(Views.course(x));
            if (mine != null) v.put("completedOn", mine.get(x.courseId()));   // so "Enrol again" can say when
            rows.add(v);
        }
        return Page.of(rows, page, size);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Course x = data.get().courses.get(id);
        if (x == null || (!x.active() && !c.is("TRAINING"))) throw ApiException.notFound();
        return Views.course(x);
    }

    public record CourseBody(String provider, String title, String description, String category, BigDecimal durationHours, BigDecimal costEur, String url, String providerContentId) {}

    private void requireSafeUrl(String url) {
        try {
            URI u = new URI(url == null ? "" : url.strip());
            if (u.getScheme() == null || !(u.getScheme().equals("https") || u.getScheme().equals("http")) || u.getHost() == null) throw new IllegalArgumentException();
        } catch (Exception e) { throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_URL", "A safe http(s) URL is required for active courses", Map.of("url", "invalid")); }
    }

    private void validate(CourseBody b, boolean active) {
        Map<String, String> f = new LinkedHashMap<>();
        if (b.title() == null || b.title().isBlank()) f.put("title", "required");
        if (b.category() == null || b.category().isBlank()) f.put("category", "required");
        if (b.provider() == null || b.provider().isBlank()) f.put("provider", "required");
        if (b.durationHours() == null) f.put("durationHours", "required"); else if (b.durationHours().signum() < 0) f.put("durationHours", "must be >= 0");
        if (b.costEur() == null) f.put("costEur", "required"); else if (b.costEur().signum() < 0) f.put("costEur", "must be >= 0");
        if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "REQUIRED_FIELDS_MISSING", "Required course fields missing or invalid", f);
        if (active) {
            try {
                URI u = new URI(b.url() == null ? "" : b.url().strip());
                if (u.getScheme() == null || !(u.getScheme().equals("https") || u.getScheme().equals("http")) || u.getHost() == null) throw new IllegalArgumentException();
            } catch (Exception e) { throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_URL", "A safe http(s) URL is required for active courses", Map.of("url", "invalid")); }
        }
    }

    @PostMapping
    public synchronized Map<String, Object> create(Caller c, @RequestBody CourseBody b) {
        c.require("TRAINING");
        validate(b, true);
        Integer next = jdbc.queryForObject("select coalesce(max(substr(course_id,2)::int),0)+1 from course where course_id ~ '^C[0-9]+$'", Integer.class);
        String id = String.format("C%05d", next);
        jdbc.update("insert into provider(code, name) values (?,?) on conflict do nothing", b.provider(), b.provider());
        jdbc.update("insert into course(course_id, provider, provider_content_id, title, description, category, duration_hours, cost_eur, active, external_url) values (?,?,?,?,?,?,?,?,true,?)",
                id, b.provider(), b.providerContentId(), b.title().strip(), b.description(), b.category(), b.durationHours(), b.costEur(), b.url().strip());
        data.invalidate();
        Map<String, Object> out = Views.course(data.get().courses.get(id));
        audit.record(c, "COURSE_CREATED", "course", id, null, out);
        return out;
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(Caller c, @PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody CourseBody b) {
        c.require("TRAINING");
        Course x = data.get().courses.get(id);
        if (x == null) throw ApiException.notFound();
        validate(b.url() == null ? new CourseBody(b.provider(), b.title(), b.description(), b.category(), b.durationHours(), b.costEur(), x.url(), b.providerContentId()) : b, x.active());
        if (ifMatch == null) throw new ApiException(org.springframework.http.HttpStatus.PRECONDITION_REQUIRED, "VERSION_REQUIRED", "If-Match header with the course version is required");
        int expected; try { expected = Integer.parseInt(ifMatch.replace("\"", "").strip()); } catch (Exception e) { throw ApiException.bad("BAD_IF_MATCH", "If-Match must be the numeric version"); }
        Map<String, Object> before = Views.course(x);
        int n = jdbc.update("update course set provider = ?, title = ?, description = ?, category = ?, duration_hours = ?, cost_eur = ?, external_url = ?, provider_content_id = coalesce(?, provider_content_id), version = version + 1, updated_at = now() where course_id = ? and version = ?",
                b.provider(), b.title().strip(), b.description(), b.category(), b.durationHours(), b.costEur(), b.url() == null ? x.url() : b.url().strip(), b.providerContentId(), id, expected);
        if (n == 0) throw ApiException.conflict("STALE_VERSION", "The course changed; reload and retry");
        data.invalidate();
        Map<String, Object> out = Views.course(data.get().courses.get(id));
        audit.record(c, "COURSE_UPDATED", "course", id, before, out);
        return out;
    }

    /** Deactivation hides the course from new assignments/enrolments; existing obligations still accept evidence. */
    @PostMapping("/{id}/deactivate")
    public Map<String, Object> deactivate(Caller c, @PathVariable String id) {
        c.require("TRAINING");
        Course x = data.get().courses.get(id);
        if (x == null) throw ApiException.notFound();
        Map<String, Object> before = Views.course(x);
        jdbc.update("update course set active = false, version = version + 1, updated_at = now() where course_id = ?", id);
        data.invalidate();
        Map<String, Object> out = Views.course(data.get().courses.get(id));
        audit.record(c, "COURSE_DEACTIVATED", "course", id, before, out);
        return out;
    }

    public record BulkBody(List<String> ids, String action) {}

    /** Bulk catalogue status change. Active/inactive and suspended are independent flags. Per-item results; nothing is all-or-nothing. */
    @PostMapping("/bulk")
    public Map<String, Object> bulk(Caller c, @RequestBody BulkBody b) {
        c.require("TRAINING");
        if (b == null || b.ids() == null || b.ids().isEmpty() || b.ids().size() > 200) throw ApiException.invalid("VALIDATION_FAILED", "Between 1 and 200 course ids are required");
        String action = b.action() == null ? "" : b.action().toUpperCase();
        if (!List.of("ACTIVATE", "DEACTIVATE", "SUSPEND", "UNSUSPEND").contains(action)) throw ApiException.invalid("BAD_ACTION", "action must be ACTIVATE, DEACTIVATE, SUSPEND or UNSUSPEND");
        List<Map<String, Object>> results = new ArrayList<>(); int ok = 0;
        for (String id : new LinkedHashSet<>(b.ids())) {
            Map<String, Object> r = new LinkedHashMap<>(); r.put("id", id);
            Course x = data.get().courses.get(id);
            if (x == null) { r.put("ok", false); r.put("code", "NOT_FOUND"); results.add(r); continue; }
            try {
                if (action.equals("ACTIVATE")) requireSafeUrl(x.url());
                Map<String, Object> before = Views.course(x);
                String set = switch (action) { case "ACTIVATE" -> "active = true"; case "DEACTIVATE" -> "active = false"; case "SUSPEND" -> "suspended = true"; default -> "suspended = false"; };
                jdbc.update("update course set " + set + ", version = version + 1, updated_at = now() where course_id = ?", id);
                data.invalidate();
                audit.record(c, "COURSE_" + action, "course", id, before, Views.course(data.get().courses.get(id)));
                r.put("ok", true); ok++;
            } catch (ApiException e) { r.put("ok", false); r.put("code", e.code); r.put("message", e.getMessage()); }
            results.add(r);
        }
        return Map.of("action", action, "changed", ok, "failed", results.size() - ok, "results", results);
    }
}
