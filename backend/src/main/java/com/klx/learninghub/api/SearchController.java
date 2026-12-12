package com.klx.learninghub.api;

import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Global search (Ctrl/Cmd+K). Courses follow the catalogue rules (only Training sees inactive ones); people exist only for roles
 * that may see people and only inside {@link ScopeService#visible}, so the palette never reveals anyone the screens would not.
 */
@RestController
@RequestMapping("/api/v1")
public class SearchController {
    private static final int LIMIT = 6;
    private final DataService data; private final ScopeService scope;
    public SearchController(DataService data, ScopeService scope) { this.data = data; this.scope = scope; }

    @GetMapping("/search")
    public Map<String, Object> search(Caller c, @RequestParam String q) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        String needle = q == null ? "" : q.trim().toLowerCase();
        if (needle.length() < 2) throw ApiException.bad("QUERY_TOO_SHORT", "Type at least 2 characters");
        Snapshot s = data.get();
        List<Map<String, Object>> courses = new ArrayList<>();
        for (Course x : s.courses.values().stream().sorted(Comparator.comparing((Course k) -> String.valueOf(k.title()), String.CASE_INSENSITIVE_ORDER).thenComparing(Course::courseId)).toList()) {
            if (!c.is("TRAINING") && !x.active()) continue;
            if (!(String.valueOf(x.title()).toLowerCase().contains(needle) || x.courseId().toLowerCase().contains(needle))) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", x.courseId()); m.put("title", x.title()); m.put("provider", x.provider()); m.put("active", x.active()); m.put("suspended", x.suspended());
            courses.add(m);
            if (courses.size() >= LIMIT) break;
        }
        List<Map<String, Object>> people = new ArrayList<>();
        if (c.is("MANAGER") || c.is("TRAINING")) {
            for (UUID id : scope.visible(c)) {
                Emp e = s.emp(id);
                if (e == null || !(e.name().toLowerCase().contains(needle) || String.valueOf(e.display()).toLowerCase().contains(needle))) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", e.id()); m.put("name", e.name()); m.put("email", e.display()); m.put("businessUnit", e.bu());
                people.add(m);
            }
            people.sort(Comparator.comparing(m -> String.valueOf(m.get("name")), String.CASE_INSENSITIVE_ORDER));
            if (people.size() > LIMIT) people = new ArrayList<>(people.subList(0, LIMIT));
        }
        return Map.of("courses", courses, "people", people);
    }
}
