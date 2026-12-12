package com.klx.learninghub.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Rule-based intent routing. Pure and role-aware so it can be tested without a database or a model. */
public final class Intent {
    private Intent() {}

    public enum Kind { PLAN, OFF_TOPIC, OUT_OF_SCOPE }
    public record Result(Kind kind, List<String[]> plan) {}

    private static final Pattern DOMAIN = Pattern.compile(
        "(train|course|learn|\\bclass(es)?\\b|workshop|complian|deadline|\\bdue\\b|overdue|mandatory|certif|\\bpaths?\\b|recommend|risk|status|request|approv|catalog|kpi|hours|team|report|"
        + "to do|todo|incomplete|complete|upcoming|renew|cost|budget|ifcam|import|diagnos|audit|config|business unit|\\bbu\\b|missing|pending|progress|platform|access|enrol|expir|obligation|\\blate\\b|\\bnext\\b|directory|window|reference date|exception|change report|people|employees)");
    private static final Pattern OTHER_PEOPLE_EMPLOYEE = Pattern.compile(
        "(all employees|everyone|everybody|whole company|company-wide|entire company|other employees?|another employee|someone else|colleagues?|company|organi[sz]ation|all staff|business unit|direct reports?|\\S+@\\S+)");
    private static final Pattern OUTSIDE_MANAGER = Pattern.compile(
        "(outside (of )?my team|not in my team|other teams?|another team|(?<!in my team )all staff|all employees(?! in my team)|everyone(?! in my team| on my team)|everybody(?! in my team| on my team)|whole company|business unit|company-wide|entire company|other employees?|\\S+@\\S+)");

    /** Asking for training on a topic: "I want a docker training", "looking for an Excel course", "can I take a Python class?". */
    private static final Pattern WANT = Pattern.compile(
        "\\b(i want|i wanna|i'd like|i would like|i need|i'm looking|im looking|looking for|interested in|sign me up|enrol me|enroll me|"
        + "can i|could i|is there|are there|do you have|do we have|suggest|show me|give me|get me|i wish)\\b");
    private static final Pattern TRAINING_NOUN = Pattern.compile("\\b(trainings?|courses?|class(es)?|workshops?|formations?)\\b");
    private static final Pattern CATALOGUE = Pattern.compile("\\b(course|courses|catalog|catalogue|search|find|learn about)\\b");
    /** Words that carry the request rather than the topic, plus words other tools already answer (mandatory, pending, deadline...). */
    static final Set<String> FILLER = Set.of(
        "i", "im", "id", "me", "my", "mine", "we", "us", "our", "you", "your", "a", "an", "the", "some", "any", "one", "ones", "something", "anything",
        "want", "wanna", "would", "like", "need", "needs", "looking", "look", "interested", "wish", "please", "pls", "can", "could", "should", "will", "may", "might",
        "do", "does", "take", "get", "attend", "follow", "join", "start", "begin", "find", "search", "show", "give", "suggest", "recommend", "recommended", "tell", "list", "see", "know",
        "is", "are", "am", "was", "were", "been", "there", "have", "has", "had", "be", "it", "its", "not", "dont", "yet", "still", "else", "just", "now", "very", "really", "this", "that", "these", "those", "what", "which", "where", "how", "who",
        "for", "in", "on", "about", "to", "of", "with", "and", "or", "related", "regarding", "around", "into", "at", "by", "so", "also", "more", "other", "new", "good", "best", "available", "all",
        "training", "trainings", "course", "courses", "study", "class", "classes", "workshop", "workshops", "formation", "formations", "catalog", "catalogue", "learn", "sign", "up", "enrol", "enroll", "request",
        "mandatory", "required", "pending", "overdue", "missing", "next", "deadline", "deadlines", "due", "status", "path", "paths");

    /** The topic words of a training request: "I want a docker training" -> "docker". Empty when nothing but filler remains. */
    public static String topic(String question) {
        if (question == null) return "";
        String m = question.toLowerCase().replace("'", "").replace("’", "");
        List<String> keep = new ArrayList<>();
        for (String w : m.split("[^\\p{L}\\p{N}#+]+")) if (!w.isBlank() && !FILLER.contains(w) && !keep.contains(w)) keep.add(w);
        return String.join(" ", keep);
    }

    private static final Pattern LEARN = Pattern.compile("\\b(learn|study)\\b");
    static boolean wantsTraining(String m) { return WANT.matcher(m).find() && (TRAINING_NOUN.matcher(m).find() || LEARN.matcher(m).find()); }

    public static final String REFUSE_OFF_TOPIC = "I can only answer questions about your own training and compliance data.";

    public static String refusal(String role, Kind kind) {
        if (kind == Kind.OFF_TOPIC) return switch (role) {
            case "MANAGER" -> "I can only answer questions about training and compliance data for you and your direct reports.";
            case "TRAINING" -> "I can only answer questions about training, compliance and administration data you are authorized to see.";
            case "FINANCE" -> "I can only answer questions about approvals, budgets and training spend.";
            default -> REFUSE_OFF_TOPIC;
        };
        return switch (role) {
            case "MANAGER" -> "I can only answer questions about your own direct reports. I cannot show data for people outside your team.";
            default -> "I can only answer questions about your own training and compliance data. I cannot show information about other people.";
        };
    }

    public static Result classify(String role, String question) {
        String m = question == null ? "" : question.toLowerCase();
        if (role.equals("EMPLOYEE") || role.equals("MANAGER")) {
            Pattern outside = role.equals("MANAGER") ? OUTSIDE_MANAGER : OTHER_PEOPLE_EMPLOYEE;
            if (outside.matcher(m).find()) return new Result(Kind.OUT_OF_SCOPE, List.of());
        }
        if (!DOMAIN.matcher(m).find()) return new Result(Kind.OFF_TOPIC, List.of());
        return new Result(Kind.PLAN, plan(role, m));
    }

    static List<String[]> plan(String role, String m) {
        List<String[]> p = new ArrayList<>();
        // Explicit catalogue words search even without a topic ("show me the catalogue"); a plain request needs a topic, so
        // "are there trainings I am missing?" stays with the pending-training tool instead of searching for "missing".
        String topic = topic(m);
        boolean cat = CATALOGUE.matcher(m).find() || (wantsTraining(m) && !topic.isEmpty());
        String query = cat ? topic : null;
        switch (role) {
            case "EMPLOYEE" -> {
                if (m.contains("deadline") || m.contains("due") || m.contains("next")) p.add(new String[]{"get_my_next_deadline", null});
                if (m.contains("pending") || m.contains("mandatory") || m.contains("missing") || m.contains("todo") || m.contains("to do") || m.contains("overdue") || m.contains("incomplete")) p.add(new String[]{"get_my_pending_training", null});
                if (m.contains("complian") || m.contains("status") || m.contains("risk")) p.add(new String[]{"get_my_compliance", null});
                if (m.contains("recommend")) p.add(new String[]{"get_my_recommendations", null});
                if (m.contains("certif")) p.add(new String[]{"get_my_certifications", null});
                if (m.contains("path")) p.add(new String[]{"get_my_learning_path_progress", null});
                if (cat) p.add(new String[]{"search_training_catalogue", query});
                if (p.isEmpty()) { p.add(new String[]{"get_my_learning_profile", null}); p.add(new String[]{"get_my_next_deadline", null}); }
            }
            case "MANAGER" -> {
                boolean nonCompliant = m.contains("non-compliant") || m.contains("non compliant") || m.contains("noncompliant") || m.contains("overdue") || m.contains("late") || m.contains("missing");
                if (nonCompliant) p.add(new String[]{"get_team_non_compliant_employees", null});
                if (m.contains("risk")) p.add(new String[]{"get_team_at_risk_employees", null});
                if (m.contains("deadline") || m.matches(".*\\bdue\\b.*") || m.contains("upcoming")) p.add(new String[]{"get_team_upcoming_deadlines", null});
                if (m.contains("kpi") || m.contains("hours") || m.contains("request") || m.contains("implementation")) p.add(new String[]{"get_training_kpis", null});
                if (cat) p.add(new String[]{"search_training_catalogue", query});
                // The generic overview is only used when nothing more specific matched, so a specific question gets a specific answer.
                if (p.isEmpty()) p.add(new String[]{"get_team_compliance", null});
            }
            default -> {
                if (m.contains("business unit") || m.matches(".*\\bbu\\b.*")) p.add(new String[]{"get_compliance_by_business_unit", null});
                if (m.contains("overdue")) p.add(new String[]{"get_overdue_obligations", null});
                if (m.contains("ifcam") || m.contains("directory") || m.contains("change report")) p.add(new String[]{"get_ifcam_change_summary", null});
                if (m.contains("import") || m.contains("diagnos") || m.contains("exception")) p.add(new String[]{"get_import_diagnostics", null});
                if (m.contains("audit")) p.add(new String[]{"get_authorized_audit_events", null});
                if (m.contains("config") || m.contains("reference date") || m.contains("window")) p.add(new String[]{"get_business_configuration", null});
                if (m.contains("kpi") || m.contains("hours") || m.contains("request") || m.contains("implementation")) p.add(new String[]{"get_training_kpis", null});
                if (cat) p.add(new String[]{"search_training_catalogue", query});
                if (p.isEmpty() || m.contains("complian") || m.contains("company")) p.add(0, new String[]{"get_company_compliance", null});
            }
        }
        return p;
    }
}
