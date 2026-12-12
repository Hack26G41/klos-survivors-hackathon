package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

/** Compliance trend over time and read-only "what if the reference date were X". */
@RestController
@RequestMapping("/api/v1")
public class TrendController {
    private final TrendService trends; private final DataService data; private final JdbcTemplate jdbc; private final AuditService audit; private final ScopeService scope; private final ComplianceEngine engine;
    public TrendController(TrendService trends, DataService data, JdbcTemplate jdbc, AuditService audit, ScopeService scope, ComplianceEngine engine) {
        this.trends = trends; this.data = data; this.jdbc = jdbc; this.audit = audit; this.scope = scope; this.engine = engine;
    }

    /** Scopes the caller may chart. Manager: own team only. Training: company, every BU and every team. */
    @GetMapping("/trends/scopes")
    public Map<String, Object> scopes(Caller c) {
        c.require("MANAGER", "TRAINING");
        if (c.is("MANAGER")) return Map.of("scopes", List.of(Map.of("type", "MANAGER", "value", c.id(), "label", "My team")));
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(Map.of("type", "COMPANY", "value", "ALL", "label", "Whole company"));
        for (String t : List.of("BU", "TEAM"))
            for (String v : jdbc.queryForList("select distinct scope_value from compliance_snapshot where scope_type = ? order by 1", String.class, t)) out.add(Map.of("type", t, "value", v, "label", v));
        return Map.of("scopes", out);
    }

    @GetMapping("/trends")
    public Map<String, Object> trend(Caller c, @RequestParam(defaultValue = "COMPANY") String scope, @RequestParam(required = false) String value) {
        c.require("MANAGER", "TRAINING");
        String type = scope.toUpperCase(), v = value;
        if (c.is("MANAGER")) { type = "MANAGER"; v = c.id(); }
        else if (!List.of("COMPANY", "BU", "TEAM").contains(type)) throw ApiException.invalid("BAD_SCOPE", "scope must be COMPANY, BU or TEAM");
        if (type.equals("COMPANY")) v = "ALL";
        if (v == null || v.isBlank()) throw ApiException.invalid("BAD_SCOPE", "value is required for this scope");
        return Map.of("scope", type, "value", v, "points", trends.series(type, v));
    }

    @PostMapping("/trends/snapshot")
    public Map<String, Object> snapshot(Caller c) {
        c.require("TRAINING");
        int n = trends.snapshotNow();
        audit.record(c, "SNAPSHOT_TAKEN", "compliance_snapshot", data.get().config.referenceDate().toString(), null, Map.of("rows", n));
        return Map.of("rows", n, "date", data.get().config.referenceDate().toString());
    }

    /** Read-only preview of compliance at another date; nothing is stored or notified. */
    @GetMapping("/compliance/what-if")
    public Map<String, Object> whatIf(Caller c, @RequestParam String date) {
        c.require("TRAINING");
        LocalDate d; try { d = LocalDate.parse(date); } catch (Exception e) { throw ApiException.invalid("BAD_DATE", "date must be yyyy-MM-dd"); }
        Snapshot s = data.get(); LocalDate ref = s.config.referenceDate();
        if (d.isBefore(ref.minusYears(2)) || d.isAfter(ref.plusYears(2))) throw ApiException.invalid("BAD_DATE", "date must be within two years of the reference date");
        Map<String, Object> out = new LinkedHashMap<>(trends.compare(s, s, ref, d));
        out.put("referenceDate", ref.toString()); out.put("whatIfDate", d.toString()); out.put("readOnly", true);
        return out;
    }
}
