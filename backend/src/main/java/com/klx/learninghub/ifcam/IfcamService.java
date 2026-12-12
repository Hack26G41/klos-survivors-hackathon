package com.klx.learninghub.ifcam;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.importer.ImportService;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Reconciles the previous IFCAM directory with current HR into the fixed 28-column contract plus a field-level Change Report (FD 3.5). */
@Service
public class IfcamService {
    static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    static final String FALLBACK_ID = "I9000035";
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final DataService data; private final AuditService audit;

    public IfcamService(JdbcTemplate jdbc, TransactionTemplate tx, DataService data, AuditService audit) { this.jdbc = jdbc; this.tx = tx; this.data = data; this.audit = audit; }

    record Change(String id, String action, String field, String before, String after) {}

    @SuppressWarnings("unchecked")
    public Map<String, Object> synchronize(Caller actor, LocalDate refOverride) { return synchronize(actor, refOverride, "MANUAL"); }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> synchronize(Caller actor, LocalDate refOverride, String trigger) {
        Snapshot s = data.get();
        LocalDate ref = refOverride == null ? s.config.referenceDate() : refOverride;
        List<String> cols = ImportService.directoryColumns();
        List<Map<String, String>> baseline = new ArrayList<>();
        jdbc.query("select data::text from ifcam_baseline_record order by ordinal", rs -> { baseline.add((Map<String, String>) Json.read(rs.getString(1), LinkedHashMap.class)); });
        if (baseline.isEmpty()) throw ApiException.invalid("NO_BASELINE", "The previous IFCAM directory has not been imported");

        Map<String, Emp> byExt = new HashMap<>();
        for (Emp e : s.employees.values()) if (e.ifcamId() != null) byExt.put(e.ifcamId(), e);
        List<Change> changes = new ArrayList<>(); List<String> exceptions = new ArrayList<>();
        List<Map<String, String>> out = new ArrayList<>();
        Set<String> departed = new HashSet<>();

        for (Map<String, String> prev : baseline) {
            String id = prev.get("ExternalId");
            Emp e = byExt.get(id);
            if (e == null) { out.add(copy(prev)); exceptions.add("ABSENT_FROM_HR:" + id + ":previous row preserved"); continue; }
            if (!e.active(ref)) { changes.add(new Change(id, "Removed", "*", Json.write(prev), "")); departed.add(id); continue; }
            Map<String, String> row = copy(prev);
            String mail = e.emailKlx() != null ? e.emailKlx() : e.email();
            if (mail != null) { row.put("Login", mail); row.put("Mail", mail); }
            String[] nm = splitName(e.name()); if (nm != null) { row.put("FirstName", nm[0]); row.put("LastName", nm[1]); }
            String code = nz(e.internalCode()) != null ? e.internalCode() : nz(e.externalCode());
            if (code != null) row.put("Code", code);
            if (nz(e.jobTitle()) != null) row.put("PositionTitle", e.jobTitle());
            LocalDate js = e.intern() != null ? e.intern() : e.entry();
            if (js != null) row.put("JobStartedOn#", FR.format(js));
            row.put("Category", e.category());
            // Unknown BU: PIFOR eligibility cannot be established, so structure and training codes stay as they were (FD 3.4).
            if (ComplianceEngine.supportedBu(s, e.bu())) {
                row.put("Structures.Structure.ExternalId", s.structure.get(e.bu()));
                row.put("OptionalField4#", piforFor(s, e, exceptions, id));
            } else exceptions.add("UNSUPPORTED_BU:" + id + ":" + e.bu() + ":existing row preserved");
            normalizeDefaults(row);
            row.put("ManagerExternalId#", prev.get("ManagerExternalId#")); // resolved below once the final population is known
            out.add(row);
            row.put("_emp", e.id().toString());
        }
        // new joiners (active people without a directory identity), sorted by generated ExternalId
        Set<String> linked = new HashSet<>(); for (Emp e : byExt.values()) linked.add(e.id().toString());
        TreeMap<String, Map<String, String>> added = new TreeMap<>();
        for (Emp e : s.employees.values()) {
            if (e.ifcamId() != null || !e.active(ref)) continue;
            String code = nz(e.internalCode()) != null ? e.internalCode() : nz(e.externalCode());
            if (code == null) { exceptions.add("NEW_WITHOUT_CODE:" + e.display()); continue; }
            if (!ComplianceEngine.supportedBu(s, e.bu())) { exceptions.add("QUARANTINED_UNKNOWN_BU:" + e.display() + ":" + e.bu()); continue; }
            String id = "NEW-" + code;
            if (added.containsKey(id)) { exceptions.add("CONFLICTING_GENERATED_ID:" + id); continue; }
            Map<String, String> r = new LinkedHashMap<>(); for (String c : cols) r.put(c, "");
            String mail = e.emailKlx() != null ? e.emailKlx() : e.email();
            String[] nm = splitName(e.name());
            r.put("ExternalId", id); r.put("Login", nz(mail) == null ? "" : mail); r.put("Mail", nz(mail) == null ? "" : mail);
            r.put("FirstName", nm == null ? "" : nm[0]); r.put("LastName", nm == null ? "" : nm[1]);
            r.put("Import_DomainExternalId", "462"); r.put("Structures.Structure.ExternalId", s.structure.get(e.bu())); r.put("Import_CodeProfils", "Apprenant");
            String g = "Male".equalsIgnoreCase(e.gender()) ? "1" : "Female".equalsIgnoreCase(e.gender()) ? "2" : "";
            r.put("Prefix", g); r.put("Gender", g); if (e.birth() != null) r.put("BornOn", FR.format(e.birth()));
            r.put("PositionTitle", nz(e.jobTitle()) == null ? "" : e.jobTitle());
            LocalDate js = e.intern() != null ? e.intern() : e.entry(); r.put("JobStartedOn#", js == null ? "" : FR.format(js));
            r.put("Category", e.category()); r.put("Code", code); r.put("Language!", "2"); r.put("OptionalEnumField4#", "1");
            r.put("OptionalField4#", piforFor(s, e, exceptions, id)); r.put("ImportName", "Generic");
            r.put("_emp", e.id().toString());
            added.put(id, r);
        }
        out.addAll(added.values());

        // manager resolution against the final export
        Map<String, Map<String, String>> byId = new HashMap<>(); Map<UUID, String> idOfEmp = new HashMap<>();
        for (var r : out) { byId.put(r.get("ExternalId"), r); if (r.get("_emp") != null) idOfEmp.put(UUID.fromString(r.get("_emp")), r.get("ExternalId")); }
        Map<String, String> prevMgr = new HashMap<>(); for (var p : baseline) prevMgr.put(p.get("ExternalId"), p.get("ManagerExternalId#"));
        for (var r : out) {
            if (r.get("_emp") == null) continue;
            Emp e = s.emp(UUID.fromString(r.get("_emp")));
            String mgrId = null;
            if (e.managerId() != null) { Emp m = s.emp(e.managerId()); if (m != null && m.active(ref) && idOfEmp.containsKey(m.id())) mgrId = idOfEmp.get(m.id()); }
            if (mgrId == null) {
                Map<String, String> fb = byId.get(FALLBACK_ID);
                if (fb != null && !FALLBACK_ID.equals(r.get("ExternalId")) && fb.get("_emp") != null && s.emp(UUID.fromString(fb.get("_emp"))).active(ref)) mgrId = FALLBACK_ID;
                else { mgrId = ""; exceptions.add("MANAGER_UNAVAILABLE:" + r.get("ExternalId")); }
            }
            r.put("ManagerExternalId#", mgrId);
        }
        // references must exist in the final export; cycles: clear the earliest output-row edge in the cycle
        for (var r : out) { String m = r.get("ManagerExternalId#"); if (!m.isEmpty() && !byId.containsKey(m)) { r.put("ManagerExternalId#", ""); exceptions.add("INVALID_MANAGER_REFERENCE:" + r.get("ExternalId")); } }
        Map<String, Integer> pos = new HashMap<>(); for (int i = 0; i < out.size(); i++) pos.put(out.get(i).get("ExternalId"), i);
        Set<String> cleared = new HashSet<>();
        for (var start : out) {
            List<String> path = new ArrayList<>(); Set<String> seen = new LinkedHashSet<>(); String cur = start.get("ExternalId");
            while (cur != null && !cur.isEmpty() && seen.add(cur)) { path.add(cur); String m = byId.get(cur).get("ManagerExternalId#"); cur = m.isEmpty() ? null : m; }
            if (cur != null && !cur.isEmpty() && seen.contains(cur)) {
                List<String> cyc = path.subList(path.indexOf(cur), path.size());
                String earliest = cyc.stream().min(Comparator.comparingInt(pos::get)).orElse(cyc.get(0));
                byId.get(earliest).put("ManagerExternalId#", ""); exceptions.add("MANAGER_CYCLE_CLEARED:" + earliest);
            }
        }
        // change detection against the normalized previous directory
        Map<String, Map<String, String>> prevById = new HashMap<>(); for (var p : baseline) prevById.put(p.get("ExternalId"), p);
        for (var r : out) {
            r.remove("_emp");
            Map<String, String> p = prevById.get(r.get("ExternalId"));
            if (p == null) { changes.add(new Change(r.get("ExternalId"), "Added", "*", "", Json.write(ordered(r, cols)))); continue; }
            for (String col : cols) {
                String before = norm(col, p.get(col)), after = norm(col, r.get(col));
                if (!before.equals(after)) changes.add(new Change(r.get("ExternalId"), "Modified", col, before, after));
            }
        }
        List<Map<String, String>> finalRows = out.stream().map(r -> ordered(r, cols)).toList();
        String hash = sha(Json.write(finalRows) + "|" + Json.write(changes.stream().map(c -> List.of(c.id(), c.action(), c.field(), c.before(), c.after())).toList()));
        var existing = jdbc.queryForList("select id from ifcam_run where input_hash = ? and status = 'COMPLETED'", UUID.class, hash);
        if (!existing.isEmpty()) return summary(existing.get(0), true);
        UUID run = UUID.randomUUID();
        long added_ = changes.stream().filter(c -> c.action().equals("Added")).count(), mod = changes.stream().filter(c -> c.action().equals("Modified")).map(Change::id).distinct().count(), rem = changes.stream().filter(c -> c.action().equals("Removed")).count();
        tx.executeWithoutResult(st -> {
            jdbc.update("insert into ifcam_run(id, reference_date, config_revision, actor, input_hash, status, rows_out, added, modified, removed, exceptions, trigger_kind) values (?,?,?,?,?, 'COMPLETED', ?,?,?,?, ?::jsonb, ?)",
                    run, ref, s.config.revision(), actor == null ? "SYSTEM" : actor.id(), hash, finalRows.size(), (int) added_, (int) mod, (int) rem, Json.write(exceptions), trigger);
            List<Object[]> rows = new ArrayList<>(); int i = 0;
            for (var r : finalRows) rows.add(new Object[]{run, i++, r.get("ExternalId"), Json.write(r)});
            jdbc.batchUpdate("insert into ifcam_directory_record(run_id, ordinal, external_id, data) values (?,?,?,?::jsonb)", rows);
            List<Object[]> ch = new ArrayList<>();
            for (Change c : changes) ch.add(new Object[]{run, c.id(), c.action(), c.field(), c.before(), c.after()});
            jdbc.batchUpdate("insert into ifcam_change(run_id, external_id, action, field, before_value, after_value) values (?,?,?,?,?,?)", ch);
            audit.record(actor, "IFCAM_SYNCHRONIZED", "ifcam_run", run.toString(), "OK", null, Map.of("rows", finalRows.size(), "changes", changes.size(), "referenceDate", ref.toString(), "exceptions", exceptions.size()), "ifcam");
        });
        return summary(run, false);
    }

    private static String[] splitName(String full) {
        if (full == null || full.isBlank()) return null;
        String[] t = full.strip().split("\\s+", 2);
        return new String[]{t[0], t.length > 1 ? t[1] : ""};
    }
    private static String nz(String s) { return s == null || s.isBlank() ? null : s.strip(); }
    private static Map<String, String> copy(Map<String, String> m) { return new LinkedHashMap<>(m); }
    private static Map<String, String> ordered(Map<String, String> r, List<String> cols) { Map<String, String> o = new LinkedHashMap<>(); for (String c : cols) o.put(c, r.getOrDefault(c, "") == null ? "" : r.getOrDefault(c, "")); return o; }

    private static void normalizeDefaults(Map<String, String> row) {
        row.put("PasswordClear!", ""); row.put("OptionalField5", ""); row.put("ImportName", "Generic");
        String lang = row.get("Language!"); if (!"1".equals(lang) && !"2".equals(lang)) row.put("Language!", "2");
        if (nz(row.get("Import_CodeProfils")) == null) row.put("Import_CodeProfils", "Apprenant");
    }

    private String piforFor(Snapshot s, Emp e, List<String> exceptions, String id) {
        if (!ComplianceEngine.supportedBu(s, e.bu())) return "";
        String g = ComplianceEngine.piforGroup(e.category(), e.bu(), e.role());
        if (g == null) { exceptions.add("NO_PIFOR_RULE:" + id); return ""; }
        return s.piforGroupCodes.getOrDefault(g, "");
    }

    private static String norm(String col, String v) {
        String t = v == null ? "" : v.strip();
        if (col.equals("OptionalField4#")) return ImportService.normTokens(t);
        return t;
    }

    private static String sha(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public Map<String, Object> summary(UUID run, boolean replayed) {
        var r = jdbc.queryForMap("select id, reference_date::text as \"referenceDate\", config_revision as \"configRevision\", created_at as \"createdAt\", trigger_kind as \"trigger\", status, rows_out as \"rows\", added, modified, removed, exceptions::text as exceptions from ifcam_run where id = ?", run);
        Map<String, Object> m = new LinkedHashMap<>(r);
        m.put("exceptions", Json.read((String) r.get("exceptions"), List.class)); m.put("replayed", replayed);
        return m;
    }

    public Map<String, Object> get(UUID run) {
        Integer n = jdbc.queryForObject("select count(*) from ifcam_run where id = ?", Integer.class, run);
        if (n == null || n == 0) throw ApiException.notFound();
        return summary(run, false);
    }

    public Page<Map<String, Object>> changes(UUID run, String action, String field, String externalId, Integer page, Integer size) {
        get(run);
        var rows = jdbc.queryForList("""
            select external_id as "externalId", action, field, before_value as "before", after_value as "after" from ifcam_change
            where run_id = ? and (?::text is null or action = ?) and (?::text is null or field = ?) and (?::text is null or external_id = ?) order by id""", run, action, action, field, field, externalId, externalId);
        Page<Map<String, Object>> out = Page.of(new ArrayList<>(rows.stream().map(r -> (Map<String, Object>) r).toList()), page, size);
        out.items().forEach(this::trace);
        return out;
    }

    /** Where a directory value comes from: the HR row of the person behind the ExternalId and any movement applied to them. */
    private void trace(Map<String, Object> change) {
        String id = (String) change.get("externalId");
        var hr = id.startsWith("NEW-")
                ? jdbc.queryForList("select id, source_row from employee where coalesce(nullif(internal_code, ''), external_code) = ? and ifcam_external_id is null", id.substring(4))
                : jdbc.queryForList("select id, source_row from employee where ifcam_external_id = ?", id);
        change.put("hrSourceRow", hr.size() == 1 ? hr.get(0).get("source_row") : null);
        change.put("movements", hr.size() != 1 ? List.of() : jdbc.queryForList(
                "select movement_id from employee_movement where employee_id = ? and applied order by effective_date, movement_id", String.class, hr.get(0).get("id")));
    }

    static String q(String v, char delim) {
        if (v == null) v = "";
        if (v.indexOf(delim) >= 0 || v.contains("\"") || v.contains("\n") || v.contains("\r")) return "\"" + v.replace("\"", "\"\"") + "\"";
        return v;
    }

    /** UTF-8 BOM, semicolon, CRLF, fixed header order. */
    public byte[] directoryCsv(UUID run) {
        get(run);
        List<String> cols = ImportService.directoryColumns();
        StringBuilder sb = new StringBuilder("﻿").append(String.join(";", cols)).append("\r\n");
        jdbc.query("select data::text from ifcam_directory_record where run_id = ? order by ordinal", rs -> {
            @SuppressWarnings("unchecked") Map<String, String> m = Json.read(rs.getString(1), LinkedHashMap.class);
            sb.append(String.join(";", cols.stream().map(c -> q(m.get(c), ';')).toList())).append("\r\n");
        }, run);
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** UTF-8 BOM, comma, CRLF. */
    public byte[] changesCsv(UUID run) {
        get(run);
        StringBuilder sb = new StringBuilder("﻿").append("ExternalId,Action,Field,Before,After\r\n");
        jdbc.query("select external_id, action, field, before_value, after_value from ifcam_change where run_id = ? order by id", rs -> {
            sb.append(q(rs.getString(1), ',')).append(',').append(q(rs.getString(2), ',')).append(',').append(q(rs.getString(3), ',')).append(',').append(q(rs.getString(4), ',')).append(',').append(q(rs.getString(5), ',')).append("\r\n");
        }, run);
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }
}
