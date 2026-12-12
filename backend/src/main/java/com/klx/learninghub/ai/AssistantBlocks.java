package com.klx.learninghub.ai;

import com.klx.learninghub.ai.ToolGateway.ToolResult;

import java.util.*;

/**
 * Pure presentation layer for assistant answers: turns the typed tool results (the only evidence) into rich blocks, source links and follow-ups.
 * Every figure in a block is copied from the tool data, which is the same engine the screens use; nothing is computed or invented here.
 */
public final class AssistantBlocks {
    private AssistantBlocks() {}
    public static final int MAX_ROWS = 50;

    public record Built(List<Map<String, Object>> blocks, List<Map<String, Object>> sources, List<Map<String, Object>> followUps) {
        public static Built empty() { return new Built(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()); }
    }

    public static final Map<String, List<String>> STARTERS_EMPLOYEE = new LinkedHashMap<>(), STARTERS_MANAGER = new LinkedHashMap<>(), STARTERS_TRAINING = new LinkedHashMap<>(), STARTERS_FINANCE = new LinkedHashMap<>();
    static {
        STARTERS_FINANCE.put("Approvals", List.of("What is waiting for my approval?", "What are the largest pending requests?"));
        STARTERS_FINANCE.put("Spend", List.of("What is the budget status?", "Show spend by provider"));
        STARTERS_FINANCE.put("Checks", List.of("Are there any cost anomalies?", "Compare spend with last year"));
        STARTERS_EMPLOYEE.put("Deadlines", List.of("What is my next deadline?", "Do I have certifications expiring soon?"));
        STARTERS_EMPLOYEE.put("My training", List.of("Which mandatory trainings am I missing?", "What is my compliance status?"));
        STARTERS_EMPLOYEE.put("Learn more", List.of("What courses are recommended for me?", "How far am I in my learning path?"));
        STARTERS_MANAGER.put("My team", List.of("How is my team doing overall?", "Who in my team is non-compliant?"));
        STARTERS_MANAGER.put("Deadlines", List.of("Which upcoming deadlines does my team have?", "Who in my team is at risk?"));
        STARTERS_MANAGER.put("Requests", List.of("How many training requests are there?"));
        STARTERS_TRAINING.put("Compliance", List.of("What is the overall compliance rate?", "Which business units have the lowest compliance?"));
        STARTERS_TRAINING.put("Operations", List.of("Which obligations are overdue?", "What did the latest IFCAM sync change?"));
        STARTERS_TRAINING.put("Administration", List.of("How many training requests are pending?", "What are the import diagnostics?"));
    }

    public static Map<String, List<String>> starters(String role) { return switch (role) { case "MANAGER" -> STARTERS_MANAGER; case "TRAINING" -> STARTERS_TRAINING; case "FINANCE" -> STARTERS_FINANCE; default -> STARTERS_EMPLOYEE; }; }

    /** Two in-scope questions shown after a refusal. */
    public static List<String> refusalSuggestions(String role) {
        return switch (role) { case "FINANCE" -> List.of("What is waiting for my approval?", "What is the budget status?"); case "MANAGER" -> List.of("Who in my team is non-compliant?", "How is my team doing overall?"); case "TRAINING" -> List.of("What is the overall compliance rate?", "Which obligations are overdue?");
            default -> List.of("What is my next deadline?", "Which mandatory trainings am I missing?"); };
    }

    public static Map<String, Object> capabilities(String role) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("canDo", switch (role) {
            case "MANAGER" -> List.of("Answer questions about you and your direct reports", "Summarise team compliance with the trend, needs, availability and deadlines", "Prepare approvals and rejections, assignments, reminders and delegations for you to confirm", "Look up one team member by name or @name");
            case "TRAINING" -> List.of("Rank and break down company compliance, and show what a date change would alter", "Prepare approvals, reminders by business unit and new courses for you to confirm", "Answer questions about the catalogue, imports, IFCAM and audit history", "Look up one person by name or @name");
            case "FINANCE" -> List.of("Show paid requests waiting for you and prepare decisions for you to confirm", "Show spend by provider, history, comparisons and unusual costs", "Say when no budget is defined instead of estimating one");
            default -> List.of("Answer questions about your own deadlines, trainings, certifications, recommendations and paths", "Prepare course requests, withdrawals, renewals and reminders for you to confirm", "Plan courses for a learning goal and compare courses");
        });
        m.put("cannotDo", switch (role) {
            case "MANAGER" -> List.of("Show people outside your team", "Change anything without your explicit confirmation", "Answer questions unrelated to training and compliance");
            case "TRAINING" -> List.of("Change anything without your explicit confirmation", "Show anything beyond what your screens show", "Answer questions unrelated to training and compliance");
            default -> List.of("Show information about other people", "Change anything without your explicit confirmation", "Answer questions unrelated to your training");
        });
        m.put("starters", starters(role));
        List<Map<String, String>> sl = new ArrayList<>();
        if (!role.equals("FINANCE")) {
            sl.add(Map.of("command", "/deadline", "question", slash(role, "/deadline")));
            sl.add(Map.of("command", "/missing", "question", slash(role, "/missing")));
        }
        if (!role.equals("EMPLOYEE") && !role.equals("FINANCE")) sl.add(Map.of("command", "/team", "question", slash(role, "/team")));
        m.put("slashCommands", sl);
        m.put("mentions", role.equals("MANAGER") || role.equals("TRAINING"));
        return m;
    }

    public static String slash(String role, String cmd) {
        return switch (cmd) {
            case "/deadline" -> role.equals("EMPLOYEE") ? "What is my next deadline?" : role.equals("MANAGER") ? "Which upcoming deadlines does my team have?" : "Which obligations are overdue?";
            case "/missing" -> role.equals("EMPLOYEE") ? "Which mandatory trainings am I missing?" : role.equals("MANAGER") ? "Who in my team is non-compliant?" : "Which obligations are overdue?";
            case "/team" -> role.equals("MANAGER") ? "How is my team doing overall?" : role.equals("TRAINING") ? "Which business units have the lowest compliance?" : null;
            default -> null;
        };
    }

    static Map<String, Object> col(String key, String label, String kind) { return Map.of("key", key, "label", label, "kind", kind); }
    static Map<String, Object> tile(String label, Object value, String tone) { Map<String, Object> m = new LinkedHashMap<>(); m.put("label", label); m.put("value", value); if (tone != null) m.put("tone", tone); return m; }
    static Map<String, Object> stats(Map<String, Object>... tiles) { Map<String, Object> m = new LinkedHashMap<>(); m.put("type", "stats"); m.put("tiles", List.of(tiles)); return m; }
    static Map<String, Object> table(String title, List<Map<String, Object>> cols, List<Map<String, Object>> rows, long total, String route, String linkLabel) {
        Map<String, Object> m = new LinkedHashMap<>(); m.put("type", "table"); m.put("title", title); m.put("columns", cols); m.put("rows", rows.size() > MAX_ROWS ? new ArrayList<>(rows.subList(0, MAX_ROWS)) : rows); m.put("total", total);
        if (route != null) m.put("link", Map.of("route", route, "label", linkLabel));
        return m;
    }
    static Map<String, Object> src(String label, String route) { return Map.of("label", label, "route", route); }
    static Map<String, Object> ask(String q) { return Map.of("kind", "ask", "label", q); }
    static Map<String, Object> open(String label, String route) { return Map.of("kind", "open", "label", label, "route", route); }
    static Map<String, Object> row(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void add(String role, String tool, ToolResult t, Built b) {
        if (t == null || !"AVAILABLE".equals(t.availability()) || t.data() == null) return;
        String base = "/" + role.toLowerCase(Locale.ROOT);
        Object d = t.data();
        if (d instanceof Map<?, ?> dm && dm.get("_present") instanceof Map<?, ?> pr) {   // the newer tools describe their own presentation
            b.blocks.addAll((List<Map<String, Object>>) pr.get("blocks")); b.sources.addAll((List<Map<String, Object>>) pr.get("sources")); b.followUps.addAll((List<Map<String, Object>>) pr.get("followUps"));
            return;
        }
        switch (tool) {
            case "get_my_learning_profile" -> {
                Map<String, Object> m = (Map<String, Object>) d;
                b.blocks.add(stats(tile("Status", Text.label((String) m.get("status")), (String) m.get("status")), tile("Compliant", m.get("compliant"), null), tile("At risk", m.get("atRisk"), null), tile("Non-compliant", m.get("nonCompliant"), null)));
                b.sources.add(src("Dashboard", base + "/dashboard"));
            }
            case "get_my_pending_training" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                List<Map<String, Object>> rows = new ArrayList<>(); for (var o : l) rows.add(row("title", o.get("title"), "deadline", o.get("deadline"), "status", o.get("compliance")));
                if (!rows.isEmpty()) b.blocks.add(table("Pending mandatory training", List.of(col("title", "Training", "text"), col("deadline", "Due", "date"), col("status", "Status", "status")), rows, l.size(), base + "/training", "Open My training"));
                b.sources.add(src("My training", base + "/training"));
                b.followUps.add(open("Open My training", base + "/training")); b.followUps.add(ask("What is my next deadline?"));
            }
            case "get_my_next_deadline" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                if (!l.isEmpty()) b.blocks.add(Map.of("type", "pills", "items", List.of(row("label", l.get(0).get("title"), "date", l.get(0).get("deadline"), "status", l.get(0).get("compliance")))));
                b.sources.add(src("Calendar", base + "/calendar")); b.sources.add(src("My training", base + "/training"));
                b.followUps.add(ask("Which mandatory trainings am I missing?")); b.followUps.add(open("Open my calendar", base + "/calendar"));
            }
            case "get_my_recommendations" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                if (!l.isEmpty()) b.blocks.add(Map.of("type", "chips", "title", "Recommended for you", "items", l.stream().map(m -> m.get("title")).toList()));
                b.sources.add(src("Recommendations", base + "/recommendations"));
                b.followUps.add(open("Open recommendations", base + "/recommendations")); b.followUps.add(ask("What is my next deadline?"));
            }
            case "get_my_compliance" -> {
                Map<String, Object> m = (Map<String, Object>) d; List<Map<String, Object>> l = (List<Map<String, Object>>) m.get("obligations");
                b.blocks.add(stats(tile("Status", Text.label((String) m.get("status")), (String) m.get("status")), tile("Compliant", m.get("compliant"), "COMPLIANT"), tile("At risk", m.get("atRisk"), "AT_RISK"), tile("Non-compliant", m.get("nonCompliant"), "NON_COMPLIANT")));
                List<Map<String, Object>> rows = new ArrayList<>(); for (var o : l) rows.add(row("title", o.get("title"), "deadline", o.get("deadline"), "status", o.get("compliance")));
                if (!rows.isEmpty()) b.blocks.add(table("Your obligations", List.of(col("title", "Obligation", "text"), col("deadline", "Due", "date"), col("status", "Status", "status")), rows, ((Number) m.get("totalObligations")).intValue(), base + "/dashboard", "Open dashboard"));
                b.sources.add(src("Dashboard", base + "/dashboard")); b.followUps.add(ask("Which mandatory trainings am I missing?"));
            }
            case "get_my_certifications" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                List<Map<String, Object>> rows = new ArrayList<>(); for (var c : l) rows.add(row("name", c.get("name"), "expires", c.get("expirationDate"), "status", c.get("validity")));
                if (!rows.isEmpty()) b.blocks.add(table("Certifications", List.of(col("name", "Certification", "text"), col("expires", "Expires", "date"), col("status", "Validity", "status")), rows, l.size(), base + "/certifications", "Open certifications"));
                b.sources.add(src("Certifications", base + "/certifications")); b.followUps.add(ask("What is my next deadline?"));
            }
            case "get_my_learning_path_progress" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                List<Map<String, Object>> rows = new ArrayList<>(); for (var p : l) rows.add(row("path", p.get("pathId"), "done", p.get("completedMandatoryModules") + "/" + p.get("mandatoryModules"), "progress", p.get("progress") == null ? "n/a" : p.get("progress") + "%"));
                if (!rows.isEmpty()) b.blocks.add(table("Learning paths", List.of(col("path", "Path", "text"), col("done", "Mandatory modules", "text"), col("progress", "Progress", "text")), rows, l.size(), base + "/paths", "Open paths"));
                b.sources.add(src("Learning paths", base + "/paths"));
            }
            case "get_team_compliance" -> {
                Map<String, Object> m = (Map<String, Object>) d;
                List<Map<String, Object>> tiles = new ArrayList<>(); for (var e : ((Map<String, Object>) m).entrySet()) tiles.add(tile(Text.label(e.getKey()), e.getValue(), e.getKey()));
                b.blocks.add(Map.of("type", "stats", "tiles", tiles));
                b.sources.add(src("Compliance", base + "/compliance")); b.sources.add(src("Team heatmap", base + "/heatmap"));
                b.followUps.add(ask("Who in my team is non-compliant?")); b.followUps.add(open("Open team heatmap", base + "/heatmap"));
            }
            case "get_team_non_compliant_employees", "get_team_at_risk_employees" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d; boolean nc = tool.contains("non_compliant");
                List<Map<String, Object>> rows = new ArrayList<>();
                for (var p : l) { List<Map<String, Object>> o = (List<Map<String, Object>>) p.get("obligations"); rows.add(row("name", p.get("name"), "items", o.size(), "earliest", o.isEmpty() ? null : o.get(0).get("title"), "deadline", o.isEmpty() ? null : o.get(0).get("deadline"), "status", p.get("complianceStatus"))); }
                if (!rows.isEmpty()) b.blocks.add(table(nc ? "Non-compliant people" : "At-risk people", List.of(col("name", "Person", "text"), col("items", "Open items", "number"), col("earliest", "Earliest item", "text"), col("deadline", "Due", "date"), col("status", "Status", "status")), rows, l.size(), base + "/compliance?status=" + (nc ? "NON_COMPLIANT" : "AT_RISK"), "Open Compliance"));
                b.sources.add(src("Compliance", base + "/compliance?status=" + (nc ? "NON_COMPLIANT" : "AT_RISK"))); b.sources.add(src("Team heatmap", base + "/heatmap"));
                b.followUps.add(ask(nc ? "Who in my team is at risk?" : "Who in my team is non-compliant?")); b.followUps.add(open("Open the filtered view", base + "/compliance?status=" + (nc ? "NON_COMPLIANT" : "AT_RISK")));
            }
            case "get_team_upcoming_deadlines" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                List<Map<String, Object>> rows = new ArrayList<>(); for (var o : l) rows.add(row("person", o.get("employeeName"), "title", o.get("title"), "deadline", o.get("deadline"), "status", o.get("compliance")));
                if (!rows.isEmpty()) b.blocks.add(table("Upcoming team deadlines", List.of(col("person", "Person", "text"), col("title", "Obligation", "text"), col("deadline", "Due", "date"), col("status", "Status", "status")), rows, l.size(), base + "/heatmap", "Open heatmap"));
                b.sources.add(src("Team heatmap", base + "/heatmap")); b.followUps.add(ask("Who in my team is non-compliant?"));
            }
            case "get_person_compliance" -> {
                Map<String, Object> m = (Map<String, Object>) d; List<Map<String, Object>> l = (List<Map<String, Object>>) m.get("obligations");
                b.blocks.add(stats(tile("Status", Text.label((String) m.get("status")), (String) m.get("status")), tile("Compliant", m.get("compliant"), null), tile("At risk", m.get("atRisk"), null), tile("Non-compliant", m.get("nonCompliant"), null)));
                List<Map<String, Object>> rows = new ArrayList<>(); for (var o : l) rows.add(row("title", o.get("title"), "deadline", o.get("deadline"), "status", o.get("compliance")));
                if (!rows.isEmpty()) b.blocks.add(table("Open obligations of " + m.get("name"), List.of(col("title", "Obligation", "text"), col("deadline", "Due", "date"), col("status", "Status", "status")), rows, l.size(), base + (role.equals("MANAGER") ? "/reports/" : "/employees/") + m.get("employeeId"), "Open profile"));
                b.sources.add(src("Person profile", base + (role.equals("MANAGER") ? "/reports/" : "/employees/") + m.get("employeeId")));
            }
            case "get_status_reasons" -> {
                Map<String, Object> m = (Map<String, Object>) d; List<Map<String, Object>> rows = (List<Map<String, Object>>) m.get("items");
                if (!rows.isEmpty()) b.blocks.add(table("Why this status", List.of(col("title", "Obligation", "text"), col("status", "Status", "status"), col("deadline", "Due", "date"), col("rule", "Rule", "text"), col("source", "Required by", "text"), col("record", "Record", "text")),
                        rows, ((Number) m.get("total")).longValue(), role.equals("EMPLOYEE") ? base + "/dashboard" : base + (role.equals("MANAGER") ? "/reports/" : "/employees/") + m.get("employeeId"), role.equals("EMPLOYEE") ? "Open dashboard" : "Open profile"));
            }
            case "get_company_compliance" -> {
                Map<String, Object> m = (Map<String, Object>) d;
                b.blocks.add(stats(tile("Employee rate", ((Map<?, ?>) m.get("employeeRate")).get("display") + "%", null), tile("Obligation rate", ((Map<?, ?>) m.get("obligationRate")).get("display") + "%", null)));
                b.sources.add(src("Executive dashboard", base + "/executive")); b.sources.add(src("Compliance", base + "/compliance"));
                b.followUps.add(ask("Which business units have the lowest compliance?")); b.followUps.add(ask("Which obligations are overdue?"));
            }
            case "get_compliance_by_business_unit" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                List<Map<String, Object>> rows = new ArrayList<>(); for (var u : l) rows.add(row("bu", u.get("businessUnit"), "people", u.get("activeEmployees"), "rate", ((Map<?, ?>) u.get("employeeRate")).get("display") + "%"));
                if (!rows.isEmpty()) b.blocks.add(table("Compliance by business unit", List.of(col("bu", "Business unit", "text"), col("people", "Active people", "number"), col("rate", "Employee rate", "text")), rows, l.size(), base + "/executive", "Open executive dashboard"));
                b.sources.add(src("Executive dashboard", base + "/executive")); b.followUps.add(ask("What is the overall compliance rate?"));
            }
            case "get_overdue_obligations" -> {
                Map<String, Object> m = (Map<String, Object>) d; List<Map<String, Object>> l = (List<Map<String, Object>>) m.get("items");
                b.blocks.add(stats(tile("Overdue obligations", m.get("total"), "NON_COMPLIANT")));
                List<Map<String, Object>> rows = new ArrayList<>(); for (var o : l) rows.add(row("person", o.get("employeeName"), "title", o.get("title"), "deadline", o.get("deadline"), "status", o.get("compliance")));
                if (!rows.isEmpty()) b.blocks.add(table("Earliest overdue obligations", List.of(col("person", "Person", "text"), col("title", "Obligation", "text"), col("deadline", "Due", "date"), col("status", "Status", "status")), rows, ((Number) m.get("total")).longValue(), base + "/compliance?status=NON_COMPLIANT", "Open Compliance"));
                b.sources.add(src("Compliance", base + "/compliance?status=NON_COMPLIANT"));
                b.followUps.add(open("Open the filtered view", base + "/compliance?status=NON_COMPLIANT")); b.followUps.add(ask("What is the overall compliance rate?"));
            }
            case "get_training_kpis", "get_training_hours", "get_training_request_statistics" -> {
                Map<String, Object> m = (Map<String, Object>) d; List<Map<String, Object>> tiles = new ArrayList<>();
                for (var e : m.entrySet()) { Object v = e.getValue(); if (v instanceof Map<?, ?> mm && mm.get("display") != null) v = mm.get("display") + "%"; if (v instanceof Number || v instanceof String) tiles.add(tile(Text.label(camel(e.getKey())), v, null)); if (tiles.size() >= 6) break; }
                if (!tiles.isEmpty()) b.blocks.add(Map.of("type", "stats", "tiles", tiles));
                b.sources.add(src("Analytics", base + (role.equals("TRAINING") ? "/executive" : "/analytics")));
            }
            case "search_training_catalogue" -> {
                List<Map<String, Object>> l = (List<Map<String, Object>>) d;
                List<Map<String, Object>> rows = new ArrayList<>(); for (var c : l) rows.add(row("title", c.get("title"), "category", c.get("category"), "hours", c.get("durationHours"), "cost", c.get("costEur")));
                if (!rows.isEmpty()) b.blocks.add(table("Matching courses", List.of(col("title", "Course", "text"), col("category", "Category", "text"), col("hours", "Hours", "number"), col("cost", "Cost (€)", "number")), rows, l.size(), base + "/catalogue", "Open catalogue"));
                b.sources.add(src("Catalogue", base + "/catalogue"));
            }
            case "get_ifcam_change_summary", "get_ifcam_change_report" -> b.sources.add(src("IFCAM", base + "/ifcam"));
            case "get_import_diagnostics" -> b.sources.add(src("Imports", base + "/imports"));
            case "get_authorized_audit_events" -> b.sources.add(src("Audit", base + "/audit"));
            case "get_business_configuration" -> b.sources.add(src("Configuration", base + "/configuration"));
            default -> {}
        }
    }

    private static String camel(String k) { return k.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT); }

    private static final Set<String> CELL_WORDS = Set.of("Available", "Has deadlines", "Free", "Completed", "Requested", "Not requested", "No budget");

    /** Titles, headers, tile labels and fixed words in the question's language; figures, names and course titles stay as they are. */
    public static void localize(Built b, String lang) {
        if (!"fr".equals(lang) && !"pt".equals(lang)) return;
        b.blocks().replaceAll(bl -> {
            Map<String, Object> m = new LinkedHashMap<>(bl);
            translate(m, "title", lang);
            each(m, "columns", c -> translate(c, "label", lang));
            each(m, "tiles", t -> { translate(t, "label", lang); translate(t, "value", lang); });
            each(m, "rows", row -> row.replaceAll((k, v) -> v instanceof String s && CELL_WORDS.contains(s) ? Msg.f(lang, s) : v));
            if (m.get("link") instanceof Map<?, ?> link) { Map<String, Object> copy = copy(link); translate(copy, "label", lang); m.put("link", copy); }
            return m;
        });
        b.sources().replaceAll(s -> { Map<String, Object> m = new LinkedHashMap<>(s); translate(m, "label", lang); return m; });
    }
    private static Map<String, Object> copy(Map<?, ?> in) { Map<String, Object> m = new LinkedHashMap<>(); in.forEach((k, v) -> m.put(String.valueOf(k), v)); return m; }
    private static void translate(Map<String, Object> m, String key, String lang) { if (m.get(key) instanceof String s) m.put(key, Msg.f(lang, s)); }
    private static void each(Map<String, Object> m, String key, java.util.function.Consumer<Map<String, Object>> fn) {
        if (!(m.get(key) instanceof List<?> l)) return;
        List<Object> out = new ArrayList<>();
        for (Object o : l) { if (o instanceof Map<?, ?> in) { Map<String, Object> c = copy(in); fn.accept(c); out.add(c); } else out.add(o); }
        m.put(key, out);
    }

    /** Side by side table for "compare A and B", built from the course details that were found. */
    public static Map<String, Object> comparison(List<Map<String, Object>> courses, String base, boolean withStatus) {
        List<Map<String, Object>> cols = new ArrayList<>(List.of(col("title", "Course", "text"), col("provider", "Provider", "text"), col("hours", "Hours", "hours"), col("cost", "Cost", "eur"), col("approval", "Approval path", "text")));
        if (withStatus) cols.add(col("mine", "Your status", "text"));
        List<Map<String, Object>> rows = courses.stream().map(c -> row("title", c.get("title"), "provider", c.get("provider"), "hours", c.get("durationHours"), "cost", c.get("costEur"), "approval", c.get("approvalPath"),
                "mine", Boolean.TRUE.equals(c.get("completedByMe")) ? "Completed" : c.get("myRequestId") != null ? "Requested" : "Not requested")).toList();
        return table("Course comparison", cols, rows, rows.size(), base + "/catalogue", "Open catalogue");
    }

    /** De-duplicate sources and follow-ups, drop a follow-up that repeats the question just asked, and keep at most three. */
    public static void finish(Built b, String question) {
        LinkedHashMap<String, Map<String, Object>> s = new LinkedHashMap<>(); for (var x : b.sources) s.putIfAbsent(String.valueOf(x.get("route")), x);
        b.sources.clear(); b.sources.addAll(s.values());
        LinkedHashMap<String, Map<String, Object>> f = new LinkedHashMap<>();
        String q = question == null ? "" : question.strip().toLowerCase(Locale.ROOT);
        for (var x : b.followUps) if (!String.valueOf(x.get("label")).toLowerCase(Locale.ROOT).equals(q)) f.putIfAbsent(x.get("kind") + ":" + x.get("label"), x);
        b.followUps.clear(); b.followUps.addAll(f.values().stream().limit(3).toList());
    }
}
