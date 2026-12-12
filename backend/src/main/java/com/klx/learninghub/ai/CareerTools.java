package com.klx.learninghub.ai;

import com.klx.learninghub.career.CareerService;
import org.springframework.stereotype.Component;

import java.util.*;

/** Assistant tools over the shared skills map: career plans, onboarding, the workforce view and skills the catalogue does not cover. */
@Component
public class CareerTools {
    private final CareerService career;
    public CareerTools(CareerService career) { this.career = career; }

    private static Map<String, Object> map(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }
    private static Map<String, Object> col(String key, String label, String kind) { return Map.of("key", key, "label", label, "kind", kind); }
    private static Map<String, Object> tile(String label, Object value, String tone) { Map<String, Object> t = map("label", label, "value", value); if (tone != null) t.put("tone", tone); return t; }
    private static Map<String, Object> table(String title, List<Map<String, Object>> cols, List<Map<String, Object>> rows, String route, String label) {
        Map<String, Object> t = map("type", "table", "title", title, "columns", cols, "rows", rows.size() > AssistantBlocks.MAX_ROWS ? new ArrayList<>(rows.subList(0, AssistantBlocks.MAX_ROWS)) : rows, "total", rows.size());
        if (route != null) t.put("link", Map.of("route", route, "label", label));
        return t;
    }
    private static Map<String, Object> present(List<Map<String, Object>> blocks, List<Map<String, Object>> sources, List<Map<String, Object>> follow) { return map("blocks", blocks, "sources", sources, "followUps", follow); }
    private static Map<String, Object> src(String label, String route) { return Map.of("label", label, "route", route); }
    private static Map<String, Object> ask(String q) { return Map.of("kind", "ask", "label", q); }
    private static String lang(ToolGateway.Ctx x) { String l = x.str("lang"); return l == null ? "en" : l; }

    void register(ToolGateway g) {
        // the parser recognises positions and skills named in a question
        Understand.positionIn = t -> { var p = career.findPosition(t); return p == null ? null : p.id(); };
        Understand.skillIn = t -> { var k = career.findSkill(t); return k == null ? null : k.id(); };

        g.add("plan_career_path", "Skills and courses between the caller's current position and a target position.", List.of("EMPLOYEE"), x -> {
            String L = lang(x); String q = x.str("query");
            CareerService.Position target = q == null || q.isBlank() ? null : career.position(q) != null ? career.position(q) : career.findPosition(q);
            Map<String, Object> plan = career.plan(x.c(), x.c().employeeId(), null, target == null ? null : target.id());
            @SuppressWarnings("unchecked") Map<String, Object> cur = (Map<String, Object>) plan.get("current");
            @SuppressWarnings("unchecked") List<String> next = (List<String>) plan.get("suggestedTargets");
            List<Map<String, Object>> blocks = new ArrayList<>(); List<Map<String, Object>> follow = new ArrayList<>();
            String summary;
            if (target == null) {
                List<String> names = next.stream().map(id -> career.position(id).title()).toList();
                summary = cur == null ? Msg.f(L, "Your job title is not in the skills map yet. Pick a current and a target position on the Career path page.")
                        : Msg.f(L, "You are mapped as {0} ({1}). Usual next steps: {2}. Tell me which one, or open the Career path page.", cur.get("title"), plan.get("seniority"), names.isEmpty() ? "—" : String.join(", ", names));
                if (!names.isEmpty()) blocks.add(map("type", "chips", "title", "Next steps", "items", names));
                for (String n : names.stream().limit(3).toList()) follow.add(ask(Msg.f(L, "Plan my path to {0}", n.toLowerCase(Locale.ROOT))));
            } else {
                @SuppressWarnings("unchecked") List<Map<String, Object>> skills = (List<Map<String, Object>>) plan.get("skills");
                @SuppressWarnings("unchecked") List<Map<String, Object>> courses = (List<Map<String, Object>>) plan.get("courses");
                @SuppressWarnings("unchecked") List<Map<String, Object>> uncovered = (List<Map<String, Object>>) plan.get("uncoveredSkills");
                List<String> missing = skills.stream().filter(k -> CareerService.MISSING.equals(k.get("state"))).map(k -> String.valueOf(k.get("name"))).toList();
                summary = Msg.f(L, "From {0} to {1}: you already have {2} of {3} skills ({4}%).", cur == null ? Msg.f(L, "your current role") : cur.get("title"), target.title(),
                        skills.size() - missing.size(), skills.size(), plan.get("readiness"))
                        + (missing.isEmpty() ? " " + Msg.f(L, "Nothing is missing: talk to your manager about a review.")
                        : " " + Msg.f(L, "Missing: {0}. I picked {1} course(s) for them ({2} h where the duration is known).", String.join(", ", missing), courses.size(), plan.get("totalHours")))
                        + (uncovered.isEmpty() ? "" : " " + Msg.f(L, "No catalogue course teaches {0} yet; the Training team sees this gap.", uncovered.stream().map(k -> String.valueOf(k.get("name"))).reduce((a, b) -> a + ", " + b).orElse("")));
                blocks.add(map("type", "stats", "tiles", List.of(tile("Ready", plan.get("readiness") + "%", null), tile("Missing skills", missing.size(), missing.isEmpty() ? "success" : "warning"), tile("Courses", courses.size(), null))));
                if (!courses.isEmpty()) blocks.add(table("Your path to " + target.title(), List.of(col("title", "Course", "text"), col("skills", "Skill", "text"), col("hours", "Hours", "hours"), col("url", "Link", "url")),
                        courses.stream().map(co -> map("title", co.get("title"), "skills", String.join(", ", castList(co.get("skills"))), "hours", co.get("durationHours"), "url", co.get("url"))).toList(), "/employee/career?target=" + target.id(), "Open my career path"));
                follow.add(ask("What is my next deadline?"));
            }
            plan.put("_present", present(blocks, List.of(src("Career path", "/employee/career")), follow));
            return ToolGateway.ok(x, plan, summary, List.of("position:" + (target == null ? "none" : target.id())));
        });

        g.add("get_onboarding_status", "Newcomers in scope and whether they have their onboarding path.", List.of("MANAGER", "TRAINING"), x -> {
            String L = lang(x); Map<String, Object> o = career.onboarding(x.c());
            @SuppressWarnings("unchecked") List<Map<String, Object>> rows = (List<Map<String, Object>>) o.get("newcomers");
            long open = ((Number) o.get("notAssigned")).longValue();
            String summary = rows.isEmpty() ? Msg.f(L, "Nobody in your scope joined in the last {0} days.", o.get("windowDays"))
                    : Msg.f(L, "{0} people joined in the last {1} days; {2} do not have an onboarding path yet.", rows.size(), o.get("windowDays"), open)
                      + (open > 0 ? " " + Msg.f(L, "Each gets the company basics plus starter courses for their position.") : "");
            String base = "/" + x.c().role().toLowerCase(Locale.ROOT);
            List<Map<String, Object>> blocks = new ArrayList<>();
            blocks.add(map("type", "stats", "tiles", List.of(tile("Newcomers", rows.size(), null), tile("Without onboarding", open, open > 0 ? "warning" : "success"))));
            if (!rows.isEmpty()) blocks.add(table("Newcomers", List.of(col("name", "Person", "text"), col("position", "Position", "text"), col("start", "Started", "date"), col("state", "Onboarding", "text")),
                    rows.stream().map(r -> map("name", r.get("name"), "position", r.get("position") == null ? r.get("jobTitle") : r.get("position"), "start", String.valueOf(r.get("startDate")),
                            "state", Boolean.TRUE.equals(r.get("assigned")) ? (r.get("progress") == null ? "Assigned" : r.get("progress") + "%") : "Not assigned")).toList(), base + "/onboarding", "Open onboarding"));
            o.put("_present", present(blocks, List.of(src("Onboarding", base + "/onboarding")), List.of()));
            return ToolGateway.ok(x, o, summary, List.of("onboarding:" + rows.size()));
        });

        g.add("get_workforce_summary", "Seniority mix, people ready for review and train-or-hire signals per job family, with the assumptions used.", List.of("MANAGER", "TRAINING"), x -> {
            String L = lang(x); Map<String, Object> w = career.workforce(x.c(), new CareerService.Assumptions(0.6, 0.8, 0.1));
            @SuppressWarnings("unchecked") Map<String, Object> t = (Map<String, Object>) w.get("total");
            @SuppressWarnings("unchecked") List<Map<String, Object>> fams = (List<Map<String, Object>>) w.get("families");
            @SuppressWarnings("unchecked") List<Map<String, Object>> skills = (List<Map<String, Object>>) w.get("skills");
            List<Map<String, Object>> uncovered = skills.stream().filter(k -> Boolean.TRUE.equals(k.get("noCourse"))).toList();
            String base = "/" + x.c().role().toLowerCase(Locale.ROOT);
            String summary = Msg.f(L, "{0} of {1} people are mapped to a position: {2}% senior, {3} experienced, {4} junior. Ready for a senior review: {5}.",
                    w.get("mapped"), w.get("people"), t.get("seniorShare"), t.get("experienced"), t.get("junior"), t.get("readyForReview")) + " " + t.get("why")
                    + (uncovered.isEmpty() ? "" : " " + Msg.f(L, "No catalogue course covers: {0}.", uncovered.stream().map(k -> k.get("name") + " (" + k.get("peopleNeeding") + ")").reduce((a, b) -> a + ", " + b).orElse("")))
                    + " " + Msg.f(L, "Assumptions: 60% senior target, 80% of a position's skills to be ready, 10% juniors minimum; you can change them on the screen.");
            List<Map<String, Object>> blocks = new ArrayList<>();
            blocks.add(map("type", "stats", "tiles", List.of(tile("Seniors", t.get("seniorShare") + "%", null), tile("Ready for review", t.get("readyForReview"), null), tile("Juniors", t.get("junior"), null))));
            blocks.add(table("By job family", List.of(col("family", "Family", "text"), col("people", "People", "number"), col("senior", "Seniors", "text"), col("ready", "Ready", "number"), col("action", "Signal", "text")),
                    fams.stream().map(f -> map("family", f.get("title"), "people", f.get("headcount"), "senior", f.get("seniorShare") + "%", "ready", f.get("readyForReview"), "action", actionLabel(String.valueOf(f.get("action"))))).toList(),
                    base + "/skills", "Open the skills view"));
            if (!uncovered.isEmpty() && x.c().is("TRAINING")) blocks.add(map("type", "chips", "title", "Skills without a course", "items", uncovered.stream().map(k -> String.valueOf(k.get("name"))).toList()));
            w.put("_present", present(blocks, List.of(src("Skills and workforce", base + "/skills")), List.of()));
            return ToolGateway.ok(x, w, summary, List.of("workforce:" + w.get("people")));
        });

        g.add("get_skill_gaps", "Skills the catalogue does not cover, or one skill with its courses and what a draft course would contain.", List.of("TRAINING"), x -> {
            String L = lang(x); String q = x.str("query");
            CareerService.Skill k = q == null || q.isBlank() ? null : career.skill(q) != null ? career.skill(q) : career.findSkill(q);
            Map<String, Object> w = career.workforce(x.c(), new CareerService.Assumptions(0.6, 0.8, 0.1));
            @SuppressWarnings("unchecked") List<Map<String, Object>> skills = (List<Map<String, Object>>) w.get("skills");
            Map<String, Object> d = new LinkedHashMap<>(); List<Map<String, Object>> blocks = new ArrayList<>(); String summary;
            if (k == null) {
                List<Map<String, Object>> uncovered = skills.stream().filter(s -> Boolean.TRUE.equals(s.get("noCourse"))).toList();
                d.put("uncovered", uncovered);
                summary = uncovered.isEmpty() ? Msg.f(L, "Every skill in the map has at least one catalogue course.")
                        : Msg.f(L, "{0} skill(s) have no catalogue course: {1}. I can draft a course for review.", uncovered.size(), uncovered.stream().map(s -> s.get("name") + " (" + s.get("peopleNeeding") + " people)").reduce((a, b) -> a + ", " + b).orElse(""));
                if (!uncovered.isEmpty()) d.put("skillId", uncovered.get(0).get("id"));
                if (!uncovered.isEmpty()) blocks.add(table("Skills without a course", List.of(col("name", "Skill", "text"), col("people", "People needing it", "number"), col("positions", "Positions", "text")),
                        uncovered.stream().map(s -> map("name", s.get("name"), "people", s.get("peopleNeeding"), "positions", String.join(", ", castList(s.get("positions"))))).toList(), "/training/skills", "Open the skills view"));
            } else {
                Map<String, Object> pv = career.draftPreview(k.id());
                d.putAll(pv);
                int existing = ((Number) pv.get("existing")).intValue();
                summary = existing > 0 ? Msg.f(L, "The catalogue already has {0} course(s) for {1}, so no draft is needed. Link one to the skill from the Skills view if it fits.", existing, k.name())
                        : Msg.f(L, "No catalogue course teaches {0}, needed by {1}. Here is a draft outline; it is saved inactive until you review and publish it.", k.name(), String.join(", ", castList(pv.get("neededBy"))));
                if (existing == 0) blocks.add(map("type", "chips", "title", "Draft outline", "items", pv.get("topics")));
            }
            d.put("_present", present(blocks, List.of(src("Skills and workforce", "/training/skills")), List.of()));
            return ToolGateway.ok(x, d, summary, List.of("skill:" + (k == null ? "all" : k.id())));
        });
    }

    @SuppressWarnings("unchecked")
    private static List<String> castList(Object o) { return o instanceof Collection<?> c ? c.stream().map(String::valueOf).toList() : List.of(); }

    static String actionLabel(String action) {
        return switch (action) {
            case "HIRE_SENIORS" -> "Hire seniors"; case "TRAIN_TO_SENIOR" -> "Train towards senior"; case "PROMOTE" -> "Review for promotion";
            case "GROW_JUNIORS" -> "Hire juniors"; default -> "Balanced";
        };
    }

    // ------------------------------------------------------------------ cards
    /** Card for an Employee plan: saving it as a learning path and enrolling in its free courses. */
    static Map<String, Object> startCareerCard(String lang, Map<String, Object> plan) {
        @SuppressWarnings("unchecked") Map<String, Object> target = (Map<String, Object>) plan.get("target");
        @SuppressWarnings("unchecked") Map<String, Object> cur = (Map<String, Object>) plan.get("current");
        @SuppressWarnings("unchecked") List<Map<String, Object>> courses = (List<Map<String, Object>>) plan.get("courses");
        return map("kind", "START_CAREER_PATH", "title", Msg.f(lang, "Start my path to {0}", target.get("title")),
                "payload", map("current", cur == null ? null : cur.get("id"), "target", target.get("id"), "targetTitle", target.get("title"),
                        "names", courses.stream().map(c -> String.valueOf(c.get("title"))).toList(), "free", courses.stream().filter(c -> Boolean.TRUE.equals(c.get("free"))).count()));
    }
}
