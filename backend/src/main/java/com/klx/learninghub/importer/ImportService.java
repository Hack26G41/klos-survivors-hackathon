package com.klx.learninghub.importer;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.DataService;
import com.klx.learninghub.importer.Sources.Row;
import com.klx.learninghub.security.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;

/**
 * Ordered, idempotent baseline importer. Each adapter is keyed by (adapter, file SHA-256): importing the same
 * bytes twice returns the previous job and creates no rows. Rejected rows become diagnostics with file and row.
 */
@Service
public class ImportService {
    private static final Logger log = LoggerFactory.getLogger(ImportService.class);

    public static final LocalDate REFERENCE = LocalDate.of(2026, 12, 10);

    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final Props props;
    private final AuditService audit; private final DataService data;

    public ImportService(JdbcTemplate jdbc, TransactionTemplate tx, Props props, AuditService audit, DataService data) {
        this.jdbc = jdbc; this.tx = tx; this.props = props; this.audit = audit; this.data = data;
    }

    /** Adapter definition in dependency order. */
    record Adapter(String name, String relPath, Ctx.Loader loader) {}

    static final class Ctx {
        interface Loader { void load(Ctx c, Path file) throws Exception; }
        final UUID jobId = UUID.randomUUID(); final String adapter; String file;
        int read, loaded, rejected; final List<Object[]> diags = new ArrayList<>();
        Ctx(String adapter) { this.adapter = adapter; }
        void diag(String sev, String code, String field, int row, String msg, String raw) {
            diags.add(new Object[]{jobId, sev, code, field, file, row, msg, raw == null ? null : (raw.length() > 500 ? raw.substring(0, 500) : raw)});
        }
        void reject(String code, String field, Row r, String msg) { rejected++; diag("ERROR", code, field, r.number(), msg, r.raw()); }
    }

    private List<Adapter> adapters() {
        String R = "01_Reference_Datasets/", C = "02_Complementary_Datasets/";
        return List.of(
            new Adapter("IFCAM_STRUCTURE", R + "Referencial_IFCAM_Structure_2026.xlsx", this::structure),
            new Adapter("IFCAM_PIFOR_LIST", R + "IFCAM_PIFOR_Training_List_2026.xlsx", this::piforList),
            new Adapter("KLX360_HR", R + "KLx360_Employee_ 18 Nov 2026 15_15.xlsx", this::hr),
            new Adapter("CONTRACT_HISTORY", C + "Employee_Contract_History.csv", this::contracts),
            new Adapter("IFCAM_PREVIOUS_DIRECTORY", R + "generic_KLx_AC_PIFOR_20261106.csv", this::previousDirectory),
            new Adapter("EMPLOYEE_MOVEMENTS", C + "Employee_Movements.csv", this::movements),
            new Adapter("TRAINING_CATALOGUE", C + "Training_Catalogue.csv", this::catalogue),
            new Adapter("PIFOR_COURSE_MAPPING", C + "PIFOR_Course_Mapping.csv", this::piforMapping),
            new Adapter("IFCAM_ACTIVITY", R + "20261118_Extract_IFCAM - Copia.csv", this::ifcamActivity),
            new Adapter("LINKEDIN_ACTIVITY", R + "LinkedIn_LearnerDetail_30Sep2026-31Oct2026.csv", this::linkedin),
            new Adapter("PLURALSIGHT_ACTIVITY", R + "Pluralsight_CourseSummary_202610.csv", this::pluralsight),
            new Adapter("TRAINING_ASSIGNMENTS", C + "Training_Assignments.csv", this::assignments),
            new Adapter("TRAINING_REQUESTS", C + "Training_Requests.csv", this::requests),
            new Adapter("TRAINING_APPROVALS", C + "Training_Approvals.csv", this::approvals),
            new Adapter("SUPPLEMENTARY_ACTIVITY", C + "Supplementary_Learning_Activity.csv", this::supplementary),
            new Adapter("CERTIFICATIONS", C + "Certifications.csv", this::certifications),
            new Adapter("PLATFORM_ACCESS", C + "Platform_Access.csv", this::platformAccess),
            new Adapter("LEARNING_PATHS", C + "Learning_Paths.csv", this::learningPaths),
            new Adapter("LEARNING_PATH_ASSIGNMENTS", C + "Learning_Path_Assignments.csv", this::pathAssignments)
        );
    }

    /** Run the full baseline. Returns one summary per adapter. */
    public synchronized List<Map<String, Object>> runAll(Caller actor) {
        ensureConfig();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Adapter a : adapters()) out.add(runAdapter(a, actor));
        tx.executeWithoutResult(s -> { seedKnowledge(); resolveLinks(); });
        data.invalidate();
        return out;
    }

    public List<Map<String, Object>> adapterNames() {
        return adapters().stream().map(a -> Map.<String, Object>of("adapter", a.name(), "file", a.relPath())).toList();
    }

    /** Upload path: replaces the on-disk dataset file after validating the adapter name and allow-listed file name. */
    public Map<String, Object> importUpload(Caller actor, String adapterName, String originalName, byte[] bytes) throws IOException {
        Adapter a = adapters().stream().filter(x -> x.name().equals(adapterName)).findFirst()
                .orElseThrow(() -> ApiException.invalid("UNKNOWN_ADAPTER", "Unknown adapter " + adapterName));
        if (bytes.length == 0 || bytes.length > 50 * 1024 * 1024) throw ApiException.invalid("BAD_FILE_SIZE", "File empty or larger than 50MB");
        String expected = Paths.get(a.relPath()).getFileName().toString();
        if (originalName == null || !originalName.equals(expected))
            throw ApiException.invalid("FILENAME_NOT_ALLOWED", "Adapter " + adapterName + " expects the file name '" + expected + "'");
        Path tmp = Files.createTempFile("klx-import-", "-" + expected.replaceAll("[^A-Za-z0-9._-]", "_"));
        try {
            Files.write(tmp, bytes);
            Map<String, Object> res = runAdapterFile(a, tmp, expected, actor);
            data.invalidate();
            return res;
        } finally { Files.deleteIfExists(tmp); }
    }

    /**
     * Dry run: validates the allow-listed adapter/file name, runs the real loader inside a transaction that is always rolled back,
     * and reports what would be loaded or rejected with diagnostics. Nothing is stored (no import job, no data change).
     */
    public synchronized Map<String, Object> dryRun(Caller actor, String adapterName, String originalName, byte[] bytes) throws IOException {
        Adapter a = adapters().stream().filter(x -> x.name().equals(adapterName)).findFirst()
                .orElseThrow(() -> ApiException.invalid("UNKNOWN_ADAPTER", "Unknown adapter " + adapterName));
        if (bytes.length == 0 || bytes.length > 50 * 1024 * 1024) throw ApiException.invalid("BAD_FILE_SIZE", "File empty or larger than 50MB");
        String expected = Paths.get(a.relPath()).getFileName().toString();
        if (originalName == null || !originalName.equals(expected))
            throw ApiException.invalid("FILENAME_NOT_ALLOWED", "Adapter " + adapterName + " expects the file name '" + expected + "'");
        Path tmp = Files.createTempFile("klx-dry-", "-" + expected.replaceAll("[^A-Za-z0-9._-]", "_"));
        try {
            Files.write(tmp, bytes);
            String hash = Sources.sha256(tmp);
            boolean alreadyImported = !jdbc.queryForList("select 1 from import_job where adapter = ? and file_hash = ?", a.name(), hash).isEmpty();
            Ctx c = new Ctx(a.name()); c.file = expected; String[] status = {"WOULD_COMPLETE"};
            tx.executeWithoutResult(s -> {
                try { a.loader().load(c, tmp); }
                catch (Exception e) { status[0] = "WOULD_FAIL"; c.diag("FATAL", "ADAPTER_FAILED", null, 0, String.valueOf(e.getMessage()), null); }
                s.setRollbackOnly();
            });
            List<Map<String, Object>> diags = new ArrayList<>();
            for (Object[] d : c.diags) { if (diags.size() >= 200) break; Map<String, Object> m = new LinkedHashMap<>(); m.put("severity", d[1]); m.put("code", d[2]); m.put("field", d[3]); m.put("row", d[5]); m.put("message", d[6]); diags.add(m); }
            Map<String, Integer> byCode = new TreeMap<>(); for (Object[] d : c.diags) byCode.merge(String.valueOf(d[2]), 1, Integer::sum);
            audit.record(actor, "IMPORT_DRY_RUN", "import_job", a.name(), "OK", null, Map.of("adapter", a.name(), "read", c.read, "loaded", c.loaded, "rejected", c.rejected), expected);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("adapter", a.name()); m.put("dryRun", true); m.put("status", status[0]); m.put("rowsRead", c.read); m.put("rowsLoaded", c.loaded); m.put("rowsRejected", c.rejected);
            m.put("alreadyImported", alreadyImported); m.put("diagnostics", diags); m.put("diagnosticsTotal", c.diags.size()); m.put("byCode", byCode); m.put("fileName", expected);
            return m;
        } finally { Files.deleteIfExists(tmp); }
    }

    private Map<String, Object> runAdapter(Adapter a, Caller actor) {
        Path p = Paths.get(props.dataDir).resolve(a.relPath());
        if (!Files.exists(p)) {
            return Map.of("adapter", a.name(), "status", "MISSING_FILE", "file", a.relPath());
        }
        return runAdapterFile(a, p, Paths.get(a.relPath()).getFileName().toString(), actor);
    }

    private Map<String, Object> runAdapterFile(Adapter a, Path p, String fileName, Caller actor) {
        String hash;
        try { hash = Sources.sha256(p); } catch (IOException e) { throw new IllegalStateException(e); }
        var prev = jdbc.queryForList("select id, status, rows_read, rows_loaded, rows_rejected from import_job where adapter = ? and file_hash = ?", a.name(), hash);
        if (!prev.isEmpty()) {
            Map<String, Object> m = new LinkedHashMap<>(prev.get(0)); m.put("adapter", a.name()); m.put("replayed", true);
            return m;
        }
        Ctx c = new Ctx(a.name()); c.file = fileName;
        String status = "COMPLETED";
        try {
            tx.executeWithoutResult(s -> {
                try { a.loader().load(c, p); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new RuntimeException(e); }
            });
        } catch (Exception e) {
            log.error("Import {} failed", a.name(), e);
            status = "FAILED"; c.diag("FATAL", "ADAPTER_FAILED", null, 0, String.valueOf(e.getMessage()), null);
        }
        final String st = status;
        tx.executeWithoutResult(s -> {
            jdbc.update("insert into import_job(id, adapter, file_name, file_hash, status, rows_read, rows_loaded, rows_rejected, finished_at, actor) values (?,?,?,?,?,?,?,?, now(), ?)",
                    c.jobId, a.name(), fileName, hash, st, c.read, c.loaded, c.rejected, actor == null ? "SYSTEM" : actor.id());
            if (!c.diags.isEmpty()) jdbc.batchUpdate("insert into import_diagnostic(job_id, severity, code, field, source_file, source_row, message, raw) values (?,?,?,?,?,?,?,?)", c.diags);
        });
        audit.record(actor, "IMPORT", "import_job", c.jobId.toString(), st.equals("FAILED") ? "FAILED" : "OK", null,
                Map.of("adapter", a.name(), "hash", hash, "read", c.read, "loaded", c.loaded, "rejected", c.rejected), fileName);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.jobId); m.put("adapter", a.name()); m.put("status", st);
        m.put("rows_read", c.read); m.put("rows_loaded", c.loaded); m.put("rows_rejected", c.rejected); m.put("replayed", false);
        return m;
    }

    // ------------------------------------------------------------------ reference
    private void ensureConfig() {
        Integer n = jdbc.queryForObject("select count(*) from business_configuration", Integer.class);
        if (n != null && n == 0) {
            jdbc.update("insert into business_configuration(revision, active, reference_date, interval_start, interval_end, changed_by) values (1, true, ?, ?, ?, 'initialization')",
                    REFERENCE, LocalDate.of(2026, 1, 1), REFERENCE);
        }
    }

    private void need(Ctx c, List<String> have, String... cols) {
        for (String col : cols) if (!have.contains(col)) throw new IllegalStateException("Missing required column '" + col + "' in " + c.file);
    }

    private void structure(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.xlsx(p, 0, 0, h); need(c, h, "BU KLx 360", "Structure Name");
        for (Row r : rows) { c.read++; if (r.get("BU KLx 360") == null) { c.reject("MISSING_BU", "BU KLx 360", r, "BU missing"); continue; }
            jdbc.update("insert into ifcam_structure(bu, structure_id) values (?,?) on conflict (bu) do update set structure_id = excluded.structure_id", r.get("BU KLx 360"), r.get("Structure Name")); c.loaded++; }
    }

    private void piforList(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.xlsx(p, 0, 0, h);
        need(c, h, "KLx Int or Ext", "Trainings groups target", "PIFOR training list to fullfil \"annuaire\"");
        for (Row r : rows) { c.read++;
            String codes = normTokens(r.get("PIFOR training list to fullfil \"annuaire\""));
            jdbc.update("insert into pifor_group(target_group, category, codes) values (?,?,?) on conflict (target_group) do update set codes = excluded.codes",
                    r.get("Trainings groups target"), "INT".equalsIgnoreCase(r.get("KLx Int or Ext")) ? "KLx_Int" : "KLx_Ext", codes); c.loaded++; }
    }

    public static String normTokens(String s) {
        if (s == null) return "";
        return Arrays.stream(s.split("\\|")).map(String::strip).filter(x -> !x.isEmpty()).distinct().sorted().reduce((a, b) -> a + "|" + b).orElse("");
    }

    // ------------------------------------------------------------------ people
    private static final List<String> HR_REQUIRED = List.of("Full Name", "Employee Type", "Business Unit", "Email K Lx", "Is Active");

    private void hr(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.xlsx(p, 0, 0, h);
        need(c, h, HR_REQUIRED.toArray(new String[0]));
        Set<String> seen = new HashSet<>();
        for (Row r : rows) {
            c.read++;
            try {
                String emailKlx = Sources.email(r.get("Email K Lx")), email = Sources.email(r.get("Email")), client = Sources.email(r.get("Client Email"));
                String ref = emailKlx != null ? emailKlx : email != null ? email : r.get("Internal KLx") != null ? r.get("Internal KLx") : r.get("External KLx");
                if (ref == null) { c.reject("MISSING_IDENTITY", "Email K Lx", r, "No usable identity"); continue; }
                if (!seen.add(ref)) { c.reject("DUPLICATE_PERSON", "Email K Lx", r, "Duplicate source person " + ref); continue; }
                LocalDate entry = Sources.iso(r.get("Entry Date")), intern = Sources.iso(r.get("Internalization Date")), leave = Sources.iso(r.get("Leave Date"));
                Boolean active = Sources.bool(r.get("Is Active"));
                UUID id = UUID.randomUUID();
                String bu = firstBu(r.get("Business Unit"));
                jdbc.update("""
                    insert into employee(id, person_ref, full_name, short_name, employee_type, internal_code, external_code, organization, business_unit, other_bu, team, other_team,
                      email, email_klx, client_email, profile, seniority, entry_date, internalization_date, leave_date, role, manager_name, manager_email, gender, birth_date, job_title, is_active, source_row, source_hash)
                    values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                    id, ref, r.get("Full Name"), r.get("Short Name"), r.get("Employee Type"), r.get("Internal KLx"), r.get("External KLx"), r.get("Organization"),
                    bu, r.get("Other BU"), r.get("Team"), r.get("Other Team"), email, emailKlx, client, r.get("Profile"), r.get("Seniority"),
                    entry, intern, leave, r.get("Role"), r.get("Manager"), Sources.email(r.get("Manager Email")), r.get("Gender"), Sources.iso(r.get("Date Of Birth")),
                    r.get("Job Title"), Boolean.TRUE.equals(active), r.number(), c.file);
                for (String a : new String[]{emailKlx, email, client}) if (a != null) alias(id, a, "HR", c.file);
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    static String firstBu(String s) {
        if (s == null) return null;
        String f = s.split("[,;|]")[0].strip();
        return canonicalBu(f);
    }
    static String canonicalBu(String f) {
        return switch (f) { case "AZQORE BPO" -> "AZQORE"; case "CAIWE Client Data" -> "CAIWM"; case "CAA - OneShot" -> "One Shot"; default -> f; };
    }

    void alias(UUID emp, String alias, String kind, String source) {
        jdbc.update("insert into employee_alias(alias, employee_id, kind, source) values (lower(?),?,?,?) on conflict do nothing", alias.strip(), emp, kind, source);
    }

    private void contracts(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "PersonReference", "SourceRow");
        for (Row r : rows) {
            c.read++;
            try {
                String ref = Sources.email(r.get("PersonReference"));
                var found = jdbc.queryForList("select id from employee where person_ref = ?", UUID.class, ref);
                UUID emp = found.isEmpty() ? null : found.get(0);
                if (emp == null) {
                    var viaAlias = jdbc.queryForList("select distinct employee_id from employee_alias where alias = ?", UUID.class, ref);
                    if (viaAlias.size() == 1) emp = viaAlias.get(0);
                }
                if (emp == null) { c.diag("WARN", "UNRESOLVED_PERSON_REFERENCE", "PersonReference", r.number(), "No current HR person for " + ref, null); }
                jdbc.update("insert into employee_contract(person_ref, source_row, employee_id, business_unit, entry_date, internalization_date, leave_date, email_klx, is_active) values (?,?,?,?,?,?,?,?,?) on conflict do nothing",
                        ref, Integer.parseInt(r.get("SourceRow") == null ? "0" : r.get("SourceRow")), emp, r.get("Business Unit"), Sources.iso(r.get("Entry Date")), Sources.iso(r.get("Internalization Date")), Sources.iso(r.get("Leave Date")),
                        Sources.email(r.get("Email K Lx")), Sources.bool(r.get("Is Active")));
                if (emp != null) {
                    // historical aliases accepted only through explicit PersonReference continuity
                    for (String k : new String[]{"Email K Lx", "Email", "Client Email"}) { String a = Sources.email(r.get(k)); if (a != null) alias(emp, a, "CONTRACT_HISTORY", c.file); }
                    alias(emp, ref, "CONTRACT_HISTORY", c.file);
                }
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private static final List<String> DIR_COLS = List.of("ExternalId", "Login", "LastName", "FirstName", "Mail", "Import_DomainExternalId", "Structures.Structure.ExternalId",
            "Import_CodeProfils", "Prefix", "PositionTitle", "JobStartedOn#", "Category", "ManagerExternalId#", "Code", "PasswordClear!", "Gender", "BornOn", "DomainStartedOn#",
            "StartedOn#", "FinishedOn#", "Language!", "OptionalField1", "OptionalField2", "OptionalField3", "OptionalField4#", "OptionalEnumField4#", "OptionalField5", "ImportName");
    public static List<String> directoryColumns() { return DIR_COLS; }
    static final Map<String, String> PREV_RENAMES = Map.of("ExternalID", "ExternalId", "Email", "Mail", "JobStartedOn", "JobStartedOn#", "ManagerExternalId", "ManagerExternalId#",
            "DomainStartedOn", "DomainStartedOn#", "StartedOn", "StartedOn#", "FinishedOn", "FinishedOn#", "OptionalEnumField42", "OptionalEnumField4#");

    private void previousDirectory(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ';', h);
        need(c, h, "ExternalID", "Login", "Email", "Structures.Structure.ExternalId");
        int ord = 0;
        Set<String> seen = new HashSet<>();
        for (Row r : rows) {
            c.read++;
            Map<String, String> d = new LinkedHashMap<>();
            for (String col : DIR_COLS) d.put(col, "");
            for (var e : r.v().entrySet()) { String k = PREV_RENAMES.getOrDefault(e.getKey(), e.getKey()); if (d.containsKey(k)) d.put(k, e.getValue() == null ? "" : e.getValue().strip()); }
            d.put("PasswordClear!", ""); d.put("OptionalField5", ""); d.put("ImportName", "Generic");
            if (!d.get("Language!").equals("1") && !d.get("Language!").equals("2")) d.put("Language!", "2");
            d.put("OptionalField4#", normTokens(d.get("OptionalField4#")));
            String ext = d.get("ExternalId");
            if (ext.isBlank() || !seen.add(ext)) { c.reject("BAD_EXTERNAL_ID", "ExternalID", r, "Missing or duplicate ExternalID"); continue; }
            jdbc.update("insert into ifcam_baseline_record(ordinal, external_id, data) values (?,?,?::jsonb)", ord++, ext, Json.write(d));
            c.loaded++;
        }
    }

    private void movements(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "MovementID", "EffectiveDate", "BeforeJSON", "AfterJSON");
        for (Row r : rows) {
            c.read++;
            try {
                LocalDate eff = Sources.iso(r.get("EffectiveDate"));
                Json.read(r.get("BeforeJSON") == null ? "{}" : r.get("BeforeJSON"), Map.class);
                Json.read(r.get("AfterJSON") == null ? "{}" : r.get("AfterJSON"), Map.class);
                jdbc.update("insert into employee_movement(movement_id, scenario, effective_date, email_before, external_id_before, before_json, after_json) values (?,?,?,?,?,?::jsonb,?::jsonb) on conflict do nothing",
                        r.get("MovementID"), r.get("Scenario"), eff, Sources.email(r.get("EmployeeEmailBefore")), r.get("EmployeeExternalIDBefore"),
                        r.get("BeforeJSON") == null ? "{}" : r.get("BeforeJSON"), r.get("AfterJSON") == null ? "{}" : r.get("AfterJSON"));
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    /** Links previous directory rows to HR people (ExternalId) and applies effective movements at the reference date. */
    void resolveLinks() {
        var base = jdbc.queryForList("select external_id, data->>'Mail' as mail, data->>'Login' as login, data->>'Code' as code from ifcam_baseline_record");
        for (var b : base) {
            Set<UUID> ids = new HashSet<>();
            for (String k : new String[]{"mail", "login"}) {
                String a = Sources.email((String) b.get(k));
                if (a != null) ids.addAll(jdbc.queryForList("select distinct employee_id from employee_alias where alias = ?", UUID.class, a));
            }
            if (ids.size() == 1) jdbc.update("update employee set ifcam_external_id = ? where id = ? and ifcam_external_id is null", b.get("external_id"), ids.iterator().next());
        }
        applyMovements(REFERENCE);
    }

    static final Map<String, String> JSON_TO_COL = Map.ofEntries(Map.entry("Full Name", "full_name"), Map.entry("Short Name", "short_name"), Map.entry("Employee Type", "employee_type"),
            Map.entry("Internal KLx", "internal_code"), Map.entry("External KLx", "external_code"), Map.entry("Organization", "organization"), Map.entry("Business Unit", "business_unit"),
            Map.entry("Other BU", "other_bu"), Map.entry("Team", "team"), Map.entry("Email K Lx", "email_klx"), Map.entry("Email", "email"), Map.entry("Client Email", "client_email"),
            Map.entry("Manager", "manager_name"), Map.entry("Manager Email", "manager_email"), Map.entry("Job Title", "job_title"), Map.entry("Role", "role"),
            Map.entry("Is Active", "is_active"), Map.entry("Leave Date", "leave_date"), Map.entry("Entry Date", "entry_date"), Map.entry("Internalization Date", "internalization_date"),
            Map.entry("Gender", "gender"), Map.entry("Date Of Birth", "birth_date"), Map.entry("Profile", "profile"), Map.entry("Seniority", "seniority"));
    static final Set<String> DATE_COLS = Set.of("leave_date", "entry_date", "internalization_date", "birth_date");
    static final Set<String> EMAIL_COLS = Set.of("email_klx", "email", "client_email", "manager_email");

    /** MovementID is the idempotency key: a movement applies at most once (applied flag). */
    @SuppressWarnings("unchecked")
    public int applyMovements(LocalDate asOf) {
        int applied = 0;
        var ms = jdbc.queryForList("select * from employee_movement where applied = false and effective_date <= ? order by effective_date, movement_id", asOf);
        for (var m : ms) {
            Map<String, Object> after = Json.read(m.get("after_json").toString(), Map.class);
            String scenario = (String) m.get("scenario");
            UUID emp = null;
            if (m.get("email_before") != null) {
                var ids = jdbc.queryForList("select distinct employee_id from employee_alias where alias = ?", UUID.class, m.get("email_before"));
                if (ids.size() == 1) emp = ids.get(0);
            }
            if (emp == null && m.get("external_id_before") != null) {
                var ids = jdbc.queryForList("select id from employee where ifcam_external_id = ?", UUID.class, m.get("external_id_before"));
                if (ids.size() == 1) emp = ids.get(0);
            }
            if ("New Joiner".equals(scenario)) {
                String ref = Sources.email((String) after.get("Email K Lx"));
                var ex = jdbc.queryForList("select id from employee where person_ref = ?", UUID.class, ref);
                if (!ex.isEmpty()) emp = ex.get(0);
                else {
                    emp = UUID.randomUUID();
                    jdbc.update("insert into employee(id, person_ref, full_name, is_active, created_by_movement, entry_date) values (?,?,?,true,?,?)", emp, ref, after.get("Full Name"), m.get("movement_id"), m.get("effective_date"));
                }
            }
            if (emp == null) { jdbc.update("insert into import_diagnostic(severity, code, source_file, message) values ('ERROR','MOVEMENT_UNRESOLVED','Employee_Movements.csv',?)", "Movement " + m.get("movement_id") + " target not resolved"); continue; }
            Map<String, Object> before = jdbc.queryForMap("select * from employee where id = ?", emp);
            Object oldEmail = before.get("email_klx");
            List<String> sets = new ArrayList<>(); List<Object> args = new ArrayList<>();
            for (var e : after.entrySet()) {
                String col = JSON_TO_COL.get(e.getKey());
                if (col == null) continue;
                Object v = e.getValue();
                sets.add(col + " = ?");
                if (v == null) args.add(null);
                else if (col.equals("is_active")) args.add(Boolean.parseBoolean(v.toString()));
                else if (DATE_COLS.contains(col)) args.add(java.sql.Date.valueOf(Sources.iso(v.toString())));
                else if (EMAIL_COLS.contains(col)) args.add(Sources.email(v.toString()));
                else args.add(v.toString());
            }
            if ("Departure".equals(scenario) && !after.containsKey("Leave Date")) { sets.add("leave_date = ?"); args.add(java.sql.Date.valueOf((LocalDate) ((java.sql.Date) m.get("effective_date")).toLocalDate())); }
            if (!sets.isEmpty()) { args.add(emp); jdbc.update("update employee set " + String.join(", ", sets) + " where id = ?", args.toArray()); }
            if (oldEmail != null) alias(emp, oldEmail.toString(), "MOVEMENT", "Employee_Movements.csv");
            Object newEmail = after.get("Email K Lx");
            if (newEmail != null) alias(emp, newEmail.toString(), "MOVEMENT", "Employee_Movements.csv");
            jdbc.update("update employee_movement set applied = true, applied_at = now(), employee_id = ? where movement_id = ?", emp, m.get("movement_id"));
            audit.record(null, "MOVEMENT_APPLIED", "employee", emp.toString(), "OK", Map.of("movement", m.get("movement_id"), "before", filterBefore(before, after.keySet())), after, "Employee_Movements.csv");
            applied++;
        }
        return applied;
    }

    private Map<String, Object> filterBefore(Map<String, Object> row, Set<String> keys) {
        Map<String, Object> o = new LinkedHashMap<>();
        for (String k : keys) { String col = JSON_TO_COL.get(k); if (col != null) o.put(k, row.get(col) == null ? null : row.get(col).toString()); }
        return o;
    }

    // ------------------------------------------------------------------ catalogue / activity
    private void catalogue(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "CourseID", "Provider", "Title", "DurationHours", "CostEUR", "Active");
        for (Row r : rows) {
            c.read++;
            try {
                var dur = Sources.dec(r.get("DurationHours")); var cost = Sources.dec(r.get("CostEUR"));
                if (dur != null && dur.signum() < 0 || cost != null && cost.signum() < 0) { c.reject("NEGATIVE_VALUE", "DurationHours/CostEUR", r, "Negative amount"); continue; }
                jdbc.update("insert into provider(code, name) values (?,?) on conflict do nothing", r.get("Provider"), r.get("Provider"));
                jdbc.update("insert into course(course_id, provider, provider_content_id, title, category, duration_hours, cost_eur, active, external_url, suspended) values (?,?,?,?,?,?,?,?,?,?) on conflict (course_id) do nothing",
                        r.get("CourseID"), r.get("Provider"), r.get("ProviderContentID"), r.get("Title"), r.get("Category"), dur, cost, Boolean.TRUE.equals(Sources.bool(r.get("Active"))), r.get("ExternalURL"),
                        r.get("Title") != null && r.get("Title").strip().regionMatches(true, 0, "[Offre suspendue]", 0, 17));
                c.loaded++;
            } catch (IllegalArgumentException | org.springframework.dao.DataIntegrityViolationException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private void piforMapping(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "PIFORCode", "CourseID", "InitialDeadlineDays");
        for (Row r : rows) { c.read++;
            try {
                int days = Integer.parseInt(r.get("InitialDeadlineDays"));
                Integer known = jdbc.queryForObject("select count(*) from course where course_id = ?", Integer.class, r.get("CourseID"));
                if (known == 0) { c.reject("UNKNOWN_COURSE", "CourseID", r, "Course not in catalogue"); continue; }
                jdbc.update("insert into pifor_mapping(pifor_code, course_id, provider_content_id, initial_deadline_days) values (?,?,?,?) on conflict (pifor_code) do update set course_id = excluded.course_id", r.get("PIFORCode"), r.get("CourseID"), r.get("ProviderContentID"), days); c.loaded++;
            } catch (NumberFormatException e) { c.reject("BAD_VALUE", "InitialDeadlineDays", r, "Not an integer"); } }
    }

    private Map<String, String> courseIndex() {
        Map<String, String> m = new HashMap<>();
        jdbc.query("select course_id, provider, provider_content_id from course", rs -> {
            m.put("id|" + rs.getString(1), rs.getString(1));
            if (rs.getString(3) != null) m.put(rs.getString(2).toLowerCase() + "|" + rs.getString(3), rs.getString(1));
        });
        return m;
    }

    private Function<String, UUID> resolver(Ctx c) {
        return email -> {
            var ids = jdbc.queryForList("select distinct employee_id from employee_alias where alias = ?", UUID.class, email);
            return ids.size() == 1 ? ids.get(0) : null;
        };
    }
    /** Cached alias resolution: value null means unresolved; ambiguity recorded separately. */
    private final class Identity {
        final Map<String, Set<UUID>> idx = new HashMap<>();
        Identity() { jdbc.query("select alias, employee_id from employee_alias", rs -> { idx.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add((UUID) rs.getObject(2)); }); }
        UUID resolve(Ctx c, Row r, String field, String email) {
            String e = Sources.email(email);
            if (e == null) { c.diag("WARN", "MISSING_IDENTITY", field, r.number(), "No email on source row", r.raw()); return null; }
            Set<UUID> s = idx.get(e);
            if (s == null) { c.diag("WARN", "UNRESOLVED_IDENTITY", field, r.number(), "No HR person matches " + e, null); return null; }
            if (s.size() > 1) { c.diag("WARN", "AMBIGUOUS_IDENTITY", field, r.number(), "Several people match " + e, null); return null; }
            return s.iterator().next();
        }
    }

    private static final String ACT_SQL = """
        insert into learning_activity(provider, source_file, source_row, source_key, employee_id, provider_email, provider_user, course_id, provider_content_id, content_name,
          progress, completion_date, activity_date, start_date, registration_end, hours, estimated_hours, request_id, success, attempts, kind, completed)
        values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) on conflict (source_key) do nothing""";

    private void ifcamActivity(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ';', h);
        need(c, h, "Email address", "Grouping code", "Date de la première complétude", "1ère complétude", "Temps passé (min)", "Progression %", "Start of registration", "End of registration");
        Map<String, String> idx = courseIndex(); Identity ident = new Identity();
        String hash = Sources.sha256(p).substring(0, 12);
        for (Row r : rows) {
            c.read++;
            try {
                String email = r.get("Email address") != null ? r.get("Email address") : r.get("ID");
                UUID emp = ident.resolve(c, r, "Email address", email);
                var comp = Sources.fr(r.get("Date de la première complétude") != null ? r.get("Date de la première complétude") : r.get("1ère complétude"));
                var last = Sources.fr(r.get("Dernier accès")); var start = Sources.fr(r.get("Start of registration")); var end = Sources.fr(r.get("End of registration"));
                var minutes = Sources.dec(r.get("Temps passé (min)")); var est = Sources.dec(r.get("Durée estimée (en minutes)"));
                var prog = Sources.dec(r.get("Progression %"));
                if (prog != null && (prog.signum() < 0 || prog.doubleValue() > 100)) { c.reject("PROGRESS_OUT_OF_RANGE", "Progression %", r, "Outside 0..100"); continue; }
                String content = r.get("Grouping code");
                String course = idx.get("ifcam|" + content);
                if (course == null) c.diag("WARN", "UNMATCHED_COURSE", "Grouping code", r.number(), "No catalogue course for " + content, null);
                var activity = last != null ? last : comp != null ? comp : start;
                if (activity == null) c.diag("WARN", "UNDATED_ACTIVITY", "Dernier accès", r.number(), "No activity period date", null);
                jdbc.update(ACT_SQL, "IFCAM", c.file, r.number(), "IFCAM:" + hash + ":" + r.number(), emp, Sources.email(email), r.get("ExternalId"), course, content, r.get("Formation"),
                        prog, comp, activity, start, end, minutes == null ? null : minutes.divide(java.math.BigDecimal.valueOf(60), 10, java.math.RoundingMode.HALF_UP),
                        est == null ? null : est.divide(java.math.BigDecimal.valueOf(60), 10, java.math.RoundingMode.HALF_UP), null, r.get("Success"),
                        Optional.ofNullable(r.get("Nbre d'inscriptions")).map(Integer::parseInt).orElse(null), "REGISTRATION", comp != null);
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private void linkedin(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h);
        need(c, h, "Email", "Content ID", "Hours Viewed (LinkedIn Learning and Organization Content Only)", "Percent Completed", "Completed At (PST/PDT)");
        Map<String, String> idx = courseIndex(); Identity ident = new Identity();
        String hash = Sources.sha256(p).substring(0, 12);
        for (Row r : rows) {
            c.read++;
            try {
                UUID emp = ident.resolve(c, r, "Email", r.get("Email"));
                String pc = r.get("Percent Completed"); var prog = pc == null ? null : Sources.dec(pc.replace("%", ""));
                if (prog != null && (prog.signum() < 0 || prog.doubleValue() > 100)) { c.reject("PROGRESS_OUT_OF_RANGE", "Percent Completed", r, "Outside 0..100"); continue; }
                var comp = Sources.us(r.get("Completed At (PST/PDT)")); var last = Sources.us(r.get("Last Viewed During Time Range (PST/PDT)")); var started = Sources.us(r.get("Started (PST/PDT)"));
                boolean done = comp != null || (prog != null && prog.compareTo(java.math.BigDecimal.valueOf(100)) == 0);
                var act = last != null ? last : comp != null ? comp : started;
                if (act == null) c.diag("WARN", "UNDATED_ACTIVITY", "Last Viewed", r.number(), "No activity period date", null);
                String content = r.get("Content ID");
                String course = idx.get("linkedin|" + content);
                if (course == null) c.diag("WARN", "UNMATCHED_COURSE", "Content ID", r.number(), "No catalogue course for " + content, null);
                jdbc.update(ACT_SQL, "LinkedIn", c.file, r.number(), "LI:" + hash + ":" + r.number(), emp, Sources.email(r.get("Email")), r.get("Unique User ID"), course, content, r.get("Content Name"),
                        prog, comp != null ? comp : (done ? act : null), act, started, null, Sources.clock(r.get("Hours Viewed (LinkedIn Learning and Organization Content Only)")), null, null, null, null, r.get("Content Type"), done);
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private void pluralsight(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h);
        need(c, h, "Email", "ContentId", "TotalHours", "CompletionPercentage", "LastViewDate", "Year", "Month");
        Map<String, String> idx = courseIndex(); Identity ident = new Identity();
        String hash = Sources.sha256(p).substring(0, 12);
        for (Row r : rows) {
            c.read++;
            try {
                UUID emp = ident.resolve(c, r, "Email", r.get("Email"));
                var raw = Sources.dec(r.get("CompletionPercentage"));
                if (raw != null && (raw.signum() < 0 || raw.doubleValue() > 1)) { c.reject("PROGRESS_OUT_OF_RANGE", "CompletionPercentage", r, "Raw fraction outside 0..1"); continue; }
                var prog = raw == null ? null : raw.multiply(java.math.BigDecimal.valueOf(100));
                boolean done = raw != null && raw.compareTo(java.math.BigDecimal.ONE) == 0;
                var last = Sources.iso(r.get("LastViewDate"));
                String content = r.get("ContentId"); String course = idx.get("pluralsight|" + content);
                if (course == null) c.diag("WARN", "UNMATCHED_COURSE", "ContentId", r.number(), "No catalogue course for " + content, null);
                jdbc.update(ACT_SQL, "Pluralsight", c.file, r.number(), "PS:" + hash + ":" + r.number(), emp, Sources.email(r.get("Email")), null, course, content, r.get("ContentName"),
                        prog, done ? last : null, last, Sources.iso(r.get("StartDate")), null, Sources.dec(r.get("TotalHours")), Sources.dec(r.get("ContentDuration")), null, null, null, r.get("ContentType"), done);
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private void supplementary(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "ActivityID", "EmployeeEmail", "CourseID", "ProgressPercent", "ActivityDate", "Hours");
        Identity ident = new Identity(); Map<String, String> idx = courseIndex();
        for (Row r : rows) {
            c.read++;
            try {
                UUID emp = ident.resolve(c, r, "EmployeeEmail", r.get("EmployeeEmail"));
                String course = idx.get("id|" + r.get("CourseID"));
                if (course == null) { c.reject("UNKNOWN_COURSE", "CourseID", r, "Course not in catalogue"); continue; }
                var prog = Sources.dec(r.get("ProgressPercent"));
                if (prog != null && (prog.signum() < 0 || prog.doubleValue() > 100)) { c.reject("PROGRESS_OUT_OF_RANGE", "ProgressPercent", r, "Outside 0..100"); continue; }
                var comp = Sources.iso(r.get("CompletionDate")); var act = Sources.iso(r.get("ActivityDate"));
                boolean done = comp != null || (prog != null && prog.compareTo(java.math.BigDecimal.valueOf(100)) == 0);
                String reqId = r.get("RequestID");
                if (reqId != null) { // explicit link must point at the same person and course
                    var q = jdbc.queryForList("select employee_id, course_id from training_request where request_id = ?", reqId);
                    if (!q.isEmpty() && (!Objects.equals(q.get(0).get("employee_id"), emp) || !course.equals(q.get(0).get("course_id")))) { c.reject("REQUEST_LINK_MISMATCH", "RequestID", r, "RequestID refers to another person or course"); continue; }
                }
                jdbc.update(ACT_SQL, "Supplementary", c.file, r.number(), "SUP:" + r.get("ActivityID"), emp, Sources.email(r.get("EmployeeEmail")), null, course, r.get("ProviderContentID"), null,
                        prog, comp != null ? comp : (done ? act : null), act, null, null, Sources.dec(r.get("Hours")), null, reqId, null, null, "SUPPLEMENTARY", done);
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    // ------------------------------------------------------------------ workflow
    private void assignments(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "AssignmentID", "EmployeeEmail", "CourseID", "Type", "AssignedDate");
        Identity ident = new Identity(); Map<String, String> idx = courseIndex();
        for (Row r : rows) {
            c.read++;
            try {
                UUID emp = ident.resolve(c, r, "EmployeeEmail", r.get("EmployeeEmail"));
                if (emp == null) { c.rejected++; continue; }
                if (idx.get("id|" + r.get("CourseID")) == null) { c.reject("UNKNOWN_COURSE", "CourseID", r, "Course not in catalogue"); continue; }
                String type = switch (String.valueOf(r.get("Type")).toLowerCase()) { case "mandatory" -> "MANDATORY"; case "recommendation", "recommended" -> "RECOMMENDED"; case "voluntary" -> "VOLUNTARY"; default -> null; };
                if (type == null) { c.reject("BAD_TYPE", "Type", r, "Unknown assignment type"); continue; }
                var target = Sources.iso(r.get("TargetDate"));
                if (type.equals("MANDATORY") && target == null) { c.reject("MISSING_TARGET_DATE", "TargetDate", r, "Mandatory assignment requires a target date"); continue; }
                jdbc.update("insert into training_assignment(source_id, employee_id, course_id, type, assigned_date, target_date, origin) values (?,?,?,?,?,?, 'IMPORT') on conflict (source_id) do nothing",
                        r.get("AssignmentID"), emp, r.get("CourseID"), type, Sources.iso(r.get("AssignedDate")), target);
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private void requests(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "RequestID", "EmployeeEmail", "CourseID", "RequestDate", "CostEUR", "State");
        Identity ident = new Identity(); Map<String, String> idx = courseIndex();
        for (Row r : rows) {
            c.read++;
            try {
                UUID emp = ident.resolve(c, r, "EmployeeEmail", r.get("EmployeeEmail"));
                if (emp == null) { c.rejected++; continue; }
                var cost = Sources.dec(r.get("CostEUR"));
                if (cost == null || cost.signum() < 0) { c.reject("BAD_COST", "CostEUR", r, "Cost must be a non-negative EUR amount"); continue; }
                if (idx.get("id|" + r.get("CourseID")) == null) { c.reject("UNKNOWN_COURSE", "CourseID", r, "Course not in catalogue"); continue; }
                jdbc.update("insert into training_request(request_id, employee_id, course_id, request_date, cost_eur, justification, state, paid, source) values (?,?,?,?,?,?,?,?, 'IMPORT') on conflict (request_id) do nothing",
                        r.get("RequestID"), emp, r.get("CourseID"), Sources.iso(r.get("RequestDate")), cost, r.get("Justification"), r.get("State"), cost.signum() > 0);
                // duration comes from the catalogue when the source has none (nullable otherwise)
                jdbc.update("update training_request tr set duration_hours = c.duration_hours from course c where c.course_id = tr.course_id and tr.request_id = ? and tr.duration_hours is null", r.get("RequestID"));
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private void approvals(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "ApprovalID", "RequestID", "Sequence", "Role", "Decision", "DecisionDate");
        Map<String, List<Row>> byReq = new LinkedHashMap<>();
        for (Row r : rows) { c.read++; byReq.computeIfAbsent(String.valueOf(r.get("RequestID")), k -> new ArrayList<>()).add(r); }
        for (var e : byReq.entrySet()) {
            var req = jdbc.queryForList("select paid, state from training_request where request_id = ?", e.getKey());
            if (req.isEmpty()) { for (Row r : e.getValue()) c.reject("UNKNOWN_REQUEST", "RequestID", r, "No such request"); continue; }
            boolean paid = (Boolean) req.get(0).get("paid");
            List<String> stages = paid ? List.of("Manager", "Training", "Finance") : List.of("Manager", "Training");
            e.getValue().sort(Comparator.comparingInt(r -> Integer.parseInt(r.get("Sequence"))));
            String state = "Pending"; int ok = 0; boolean bad = false;
            for (Row r : e.getValue()) {
                try {
                    int seq = Integer.parseInt(r.get("Sequence"));
                    String role = r.get("Role"), dec = r.get("Decision");
                    if (!stages.contains(role) || seq != ok + 1 || !stages.get(ok).equals(role) || !(dec.equals("Approved") || dec.equals("Rejected")) || bad) { c.reject("STAGE_REPLAY_INVALID", "Sequence", r, "Decision out of fixed stage order"); continue; }
                    jdbc.update("insert into approval_decision(request_id, sequence, role, decision, decision_date) values (?,?,?,?,?) on conflict do nothing", e.getKey(), seq, role.toUpperCase(), dec.toUpperCase(), Sources.iso(r.get("DecisionDate")));
                    c.loaded++;
                    if (dec.equals("Rejected")) { state = "Rejected"; bad = true; } else { ok++; if (ok == stages.size()) state = "Approved"; }
                } catch (IllegalArgumentException ex) { c.reject("BAD_VALUE", null, r, ex.getMessage()); }
            }
            String fixture = String.valueOf(req.get(0).get("state"));
            if (!fixture.equals(state)) c.diag("WARN", "STATE_MISMATCH", "State", e.getValue().get(0).number(), "Request " + e.getKey() + " fixture state " + fixture + " differs from decisions-derived " + state, null);
            String stage = state.equals("Pending") ? stages.get(Math.min(ok, stages.size() - 1)).toUpperCase() : null;
            jdbc.update("update training_request set state = ?, current_stage = ? where request_id = ?", state.toUpperCase(), stage, e.getKey());
        }
        // requests without any decision are pending at the Manager stage
        jdbc.update("update training_request set state = upper(state), current_stage = case when upper(state) = 'PENDING' then 'MANAGER' end where source = 'IMPORT' and current_stage is null and upper(state) = 'PENDING'");
    }

    private void certifications(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "CertificationID", "EmployeeEmail", "Name", "ObtainedDate", "ExpirationDate", "RoleRelevant", "ValidationState", "EvidenceReference");
        Identity ident = new Identity();
        for (Row r : rows) {
            c.read++;
            try {
                UUID emp = ident.resolve(c, r, "EmployeeEmail", r.get("EmployeeEmail"));
                if (emp == null) { c.rejected++; continue; }
                if (r.get("EvidenceReference") == null) { c.reject("EVIDENCE_REQUIRED", "EvidenceReference", r, "Evidence reference required"); continue; }
                var ob = Sources.iso(r.get("ObtainedDate")); var ex = Sources.iso(r.get("ExpirationDate"));
                if (ob != null && ex != null && ex.isBefore(ob)) { c.reject("DATE_ORDER", "ExpirationDate", r, "Expiry before obtained date"); continue; }
                jdbc.update("insert into certification(cert_id, employee_id, name, issuer, obtained_date, expiration_date, role_relevant, validation_state, evidence_reference, cost_eur, source) values (?,?,?,?,?,?,?,?,?,?, 'IMPORT') on conflict (cert_id) do nothing",
                        r.get("CertificationID"), emp, r.get("Name"), r.get("Issuer"), ob, ex, Boolean.TRUE.equals(Sources.bool(r.get("RoleRelevant"))),
                        r.get("ValidationState").toUpperCase(), r.get("EvidenceReference"), Sources.dec(r.get("CostEUR")));
                c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); }
        }
    }

    private void platformAccess(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "AccessID", "EmployeeEmail", "Provider", "State");
        Identity ident = new Identity();
        for (Row r : rows) { c.read++;
            try {
                UUID emp = ident.resolve(c, r, "EmployeeEmail", r.get("EmployeeEmail"));
                if (emp == null) { c.rejected++; continue; }
                jdbc.update("insert into platform_access(access_id, employee_id, provider, state, renewal_date) values (?,?,?,?,?) on conflict do nothing", r.get("AccessID"), emp, r.get("Provider"), r.get("State"), Sources.iso(r.get("RenewalDate"))); c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); } }
    }

    private void learningPaths(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "PathID", "PathName", "ModuleID", "CourseID", "Mandatory", "Sequence");
        Map<String, String> idx = courseIndex();
        for (Row r : rows) { c.read++;
            try {
                if (idx.get("id|" + r.get("CourseID")) == null) { c.reject("UNKNOWN_COURSE", "CourseID", r, "Course not in catalogue"); continue; }
                int seq = Integer.parseInt(r.get("Sequence")); if (seq < 1) { c.reject("BAD_SEQUENCE", "Sequence", r, "Sequence must be positive"); continue; }
                jdbc.update("insert into learning_path(path_id, name) values (?,?) on conflict do nothing", r.get("PathID"), r.get("PathName"));
                jdbc.update("insert into learning_path_module(path_id, module_id, course_id, mandatory, sequence) values (?,?,?,?,?) on conflict do nothing", r.get("PathID"), r.get("ModuleID"), r.get("CourseID"), Boolean.TRUE.equals(Sources.bool(r.get("Mandatory"))), seq); c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); } }
        for (var path : jdbc.queryForList("select path_id from learning_path where path_id not in (select path_id from learning_path_module where mandatory)", String.class))
            c.diag("ERROR", "EMPTY_MANDATORY_SET", "Mandatory", 0, "Path " + path + " has no mandatory module; progress is N/A", null);
    }

    private void pathAssignments(Ctx c, Path p) throws Exception {
        List<String> h = new ArrayList<>(); var rows = Sources.csv(p, ',', h); need(c, h, "PathAssignmentID", "EmployeeEmail", "PathID", "AssignedDate", "TargetDate");
        Identity ident = new Identity();
        for (Row r : rows) { c.read++;
            try {
                UUID emp = ident.resolve(c, r, "EmployeeEmail", r.get("EmployeeEmail"));
                if (emp == null) { c.rejected++; continue; }
                Integer known = jdbc.queryForObject("select count(*) from learning_path where path_id = ?", Integer.class, r.get("PathID"));
                if (known == 0) { c.reject("UNKNOWN_PATH", "PathID", r, "Unknown path"); continue; }
                jdbc.update("insert into learning_path_assignment(assignment_id, employee_id, path_id, assigned_date, target_date) values (?,?,?,?,?) on conflict do nothing", r.get("PathAssignmentID"), emp, r.get("PathID"), Sources.iso(r.get("AssignedDate")), Sources.iso(r.get("TargetDate"))); c.loaded++;
            } catch (IllegalArgumentException e) { c.reject("BAD_VALUE", null, r, e.getMessage()); } }
    }

    // ------------------------------------------------------------------ knowledge
    private void seedKnowledge() {
        Integer n = jdbc.queryForObject("select count(*) from knowledge_document", Integer.class);
        if (n != null && n > 0) return;
        String[][] docs = {
            {"Compliance statuses", "PUBLIC", "EMPLOYEE,MANAGER,TRAINING", "A training obligation is Compliant when completed or not yet inside its warning window. It becomes At Risk inside the warning window (15 days for courses of 20 hours or less, 30 days above) and Non-Compliant after the deadline. Due today is At Risk, not overdue. Recommended and voluntary courses never create obligations."},
            {"Approval workflow", "PUBLIC", "EMPLOYEE,MANAGER,TRAINING", "Paid training requests are approved in a fixed order: Manager, then Training, then Finance. Free voluntary self-enrolment on an active free course skips approval. Any rejection ends the request."},
            {"Certifications", "PUBLIC", "EMPLOYEE,MANAGER,TRAINING", "Employees register a certification with name, issuer, dates, role relevance and an evidence reference. Training validates it. Only validated role-relevant certifications create compliance obligations. A renewal links explicitly to the certification it replaces and replaces it only once Training validates the renewal."},
            {"Learning paths", "PUBLIC", "EMPLOYEE,MANAGER,TRAINING", "Path progress equals completed mandatory modules divided by total mandatory modules. A module counts once however many activities exist. Optional modules do not change the denominator."}};
        for (String[] d : docs) jdbc.update("insert into knowledge_document(title, classification, roles, body) values (?,?,?,?)", d[0], d[1], d[2], d[3]);
    }

    /** Provision fixed demo identities (FD 3.9) from private runtime configuration. */
    public void seedDemoUsers(org.springframework.security.crypto.password.PasswordEncoder enc) {
        if (!props.demoEnabled) return;
        String hash = enc.encode(props.demoPassword);
        Map<String, List<String>> users = new LinkedHashMap<>();
        users.put(props.demoEmployee.toLowerCase(), new ArrayList<>(List.of("EMPLOYEE")));
        users.computeIfAbsent(props.demoManager.toLowerCase(), k -> new ArrayList<>()).add("MANAGER");
        users.computeIfAbsent(props.demoTraining.toLowerCase(), k -> new ArrayList<>()).add("TRAINING");
        users.computeIfAbsent(props.demoFinance.toLowerCase(), k -> new ArrayList<>()).add("FINANCE");
        for (var e : users.entrySet()) {
            var ids = jdbc.queryForList("select distinct employee_id from employee_alias where alias = ?", UUID.class, e.getKey());
            if (ids.size() != 1) { log.warn("Demo identity {} not resolvable", e.getKey()); continue; }
            Integer has = jdbc.queryForObject("select count(*) from user_account where lower(login) = ?", Integer.class, e.getKey());
            UUID uid;
            if (has != null && has > 0) uid = jdbc.queryForObject("select id from user_account where lower(login) = ?", UUID.class, e.getKey());
            else { uid = UUID.randomUUID(); jdbc.update("insert into user_account(id, employee_id, login, password_hash) values (?,?,?,?)", uid, ids.get(0), e.getKey(), hash); }
            for (String role : e.getValue()) jdbc.update("insert into user_role(user_id, role) values (?,?) on conflict do nothing", uid, role);
            // every user may also act as an Employee in a separate session (own learning data)
            jdbc.update("insert into user_role(user_id, role) values (?, 'EMPLOYEE') on conflict do nothing", uid);
        }
    }
}
