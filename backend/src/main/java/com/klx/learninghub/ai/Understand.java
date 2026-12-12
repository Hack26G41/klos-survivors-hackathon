package com.klx.learninghub.ai;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Role-aware understanding of a question: EN, FR and PT, typo tolerant, with a little conversation memory.
 * Pure (no database, no model) so every utterance can be unit-tested. It only decides WHAT is asked and WITH WHICH
 * entities; the typed tools and the permission checks decide what is returned.
 */
public final class Understand {
    private Understand() {}

    /** What the previous answers in this conversation were about ("that one", "the second", "same for Python", "and for LCL?"). */
    public record Memory(List<String> requestIds, List<String> courseTitles, String intent, String topic, String bu, String pending) {
        public static final Memory EMPTY = new Memory(List.of(), List.of(), null, null, null, null);
    }

    public record Parsed(String intent, List<String[]> plan, Map<String, Object> args, String lang) {
        public String arg(String k) { Object o = args.get(k); return o == null ? null : o.toString(); }
    }

    private static Parsed p(String intent, String lang, Map<String, Object> args, String... tools) {
        List<String[]> plan = new ArrayList<>();
        for (String t : tools) { String[] kv = t.split("=", 2); plan.add(new String[]{kv[0], kv.length > 1 ? kv[1] : null}); }
        return new Parsed(intent, plan, args, lang);
    }
    private static Map<String, Object> a(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1]); return m; }

    // ------------------------------------------------------------------ topic
    private static final Set<String> FILLER = new HashSet<>(Arrays.asList((
        // EN
        "i im id ive me my mine we us our you your a an the some any one ones something anything want wanna would like need needs looking look interested wish please pls can could should will may might do does did take get attend follow join start begin find search show give suggest tell list see know is are am was were been there have has had be it its not dont yet still else just now very really this that these those what which where how who whom whose "
        + "for in on about to of with and or related regarding around into at by so also more other new good best available all request requests requested requesting enrol enroll enrolled register sign up book put pls kindly thanks thank "
        + "training trainings course courses study class classes workshop workshops formation formations catalog catalogue learn learning "
        + "mandatory required pending overdue missing next deadline deadlines due status path paths approve approved approval cancel withdraw tell details detail information info describe compare comparison versus vs difference between "
        // FR
        + "je j mon ma mes moi veux voudrais souhaite aimerais besoin pour une un des les le la l du de au aux et ou sur avec dans suivre prendre inscris inscrire inscrivez demande demander demandes annuler annule peux puis svp s il vous plait formation formations cours quelle quel quels quelles parle parlez moi "
        // PT
        + "eu meu minha meus minhas quero queria gostava gostaria preciso para pelo pela uma uns umas os as do da dos das ao em por com fazer seguir inscrever pedir pedido pedidos cancelar cancela posso pode favor formacao formacoes curso cursos qual quais fale fala sobre mim").split(" ")));

    /** The topic words of a request: "Please request Docker for Developers for me" -> "docker developers". */
    public static String topicOf(String question) {
        List<String> keep = new ArrayList<>();
        for (String w : Lang.tokens(Lang.norm(question).replace("'", " "))) {
            if (FILLER.contains(w) || w.length() == 1 && !w.equals("c") || w.matches("r\\d{2,6}")) continue;
            if (!keep.contains(w)) keep.add(w);
        }
        return String.join(" ", keep);
    }

    // ------------------------------------------------------------------ dates
    private static final Map<String, DayOfWeek> DAYS = new HashMap<>();
    static {
        String[][] d = {{"monday", "lundi", "segunda", "segunda-feira"}, {"tuesday", "mardi", "terca", "terca-feira"}, {"wednesday", "mercredi", "quarta", "quarta-feira"}, {"thursday", "jeudi", "quinta", "quinta-feira"}, {"friday", "vendredi", "sexta", "sexta-feira"}, {"saturday", "samedi", "sabado"}, {"sunday", "dimanche", "domingo"}};
        for (int i = 0; i < d.length; i++) for (String w : d[i]) DAYS.put(w, DayOfWeek.of(i + 1));
    }
    private static final Map<String, Integer> MONTHS = new HashMap<>();
    static {
        String[][] mo = {{"january", "janvier", "janeiro", "jan"}, {"february", "fevrier", "fevereiro", "feb"}, {"march", "mars", "marco", "mar"}, {"april", "avril", "abril", "apr"}, {"may", "mai", "maio"}, {"june", "juin", "junho", "jun"}, {"july", "juillet", "julho", "jul"}, {"august", "aout", "agosto", "aug"}, {"september", "septembre", "setembro", "sep"}, {"october", "octobre", "outubro", "oct"}, {"november", "novembre", "novembro", "nov"}, {"december", "decembre", "dezembro", "dec"}};
        for (int i = 0; i < mo.length; i++) for (String w : mo[i]) MONTHS.put(w, i + 1);
    }
    private static final Pattern ISO = Pattern.compile("\\b(20\\d{2})-(\\d{2})-(\\d{2})\\b");

    /** An explicit date ("2027-01-15"), a weekday ("until Friday") or "in N days/weeks"; null when none. */
    public static LocalDate dateOf(String m, LocalDate ref) {
        Matcher x = ISO.matcher(m); if (x.find()) { try { return LocalDate.of(Integer.parseInt(x.group(1)), Integer.parseInt(x.group(2)), Integer.parseInt(x.group(3))); } catch (Exception e) { return null; } }
        for (String t : Lang.tokens(m)) if (DAYS.containsKey(t)) return ref.with(TemporalAdjusters.next(DAYS.get(t)));
        Matcher n = Pattern.compile("\\b(?:for|in|pendant|durante|por|pour|dans|em)\\s+(\\d{1,2})\\s+(day|days|jour|jours|dia|dias|week|weeks|semaine|semaines|semana|semanas)\\b").matcher(m);
        if (n.find()) { int k = Integer.parseInt(n.group(1)); return ref.plusDays(n.group(2).startsWith("w") || n.group(2).startsWith("sem") ? 7L * k : k); }
        if (m.matches(".*\\b(next week|semaine prochaine|proxima semana)\\b.*")) return ref.plusDays(7);
        return null;
    }
    /** A month named in the text (1..12) or 0. */
    public static int monthOf(String m) { for (String t : Lang.tokens(m)) if (MONTHS.containsKey(t) && (t.length() > 3 || t.equals("may") || t.equals("mai") || t.equals("mars"))) return MONTHS.get(t); return 0; }

    /** Days before the deadline in "a week before", "2 days before", "3 jours avant". Defaults to 7 when a deadline reminder is asked without a number. */
    static int daysBefore(String m) {
        Matcher x = Pattern.compile("\\b(\\d{1,2})\\s*(day|days|jour|jours|dia|dias|week|weeks|semaine|semaines|semana|semanas)\\b").matcher(m);
        if (x.find()) { int k = Integer.parseInt(x.group(1)); return x.group(2).startsWith("w") || x.group(2).startsWith("sem") ? 7 * k : k; }
        if (m.matches(".*\\b(a week|one week|1 week|une semaine|uma semana)\\b.*")) return 7;
        if (m.matches(".*\\b(two weeks|2 weeks|deux semaines|duas semanas)\\b.*")) return 14;
        if (m.matches(".*\\b(a day|one day|un jour|um dia|the day before|la veille|na vespera)\\b.*")) return 1;
        if (m.matches(".*\\b(a month|one month|un mois|um mes)\\b.*")) return 30;
        return 7;
    }

    // ------------------------------------------------------------------ reasons and fields
    private static final Pattern REASON = Pattern.compile("(?:because|reason(?: is|:)?|since|as|parce que|parce qu'|car|pois|porque|porquê|motif(?: :|:)?|motivo(?: :|:)?|:)\\s+(.{3,300})$", Pattern.CASE_INSENSITIVE);
    public static String reasonOf(String question) { Matcher x = REASON.matcher(question == null ? "" : question.strip()); return x.find() ? x.group(1).strip().replaceAll("[.!]+$", "") : null; }

    private static final Pattern HOURS = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:h\\b|hours?|hrs?|heures?|horas?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COST = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:eur\\b|euros?|€)|€\\s*(\\d+(?:[.,]\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);

    // ------------------------------------------------------------------ main entry
    private static final Pattern COURSE_LENGTH = Pattern.compile("\\b(how many hours|how long (does|is|will)|what is the duration of|duration of|combien d[' ]?heures|combien de temps|quelle est la duree (de|du)|quantas horas|quanto tempo|qual e a duracao (de|do|da))\\b(?!.*\\b(i|my|we|team|spent|j'ai|mes|eu|minhas)\\b)");

    /** Set by CareerTools: the position or skill id named in a question, or null. */
    public static volatile java.util.function.Function<String, String> positionIn = t -> null, skillIn = t -> null;
    private static final Pattern CAREER = Pattern.compile("\\b(career path|my career|career plan|next step in my career|plano de carreira|plan de carri[eè]re|ma carri[eè]re|minha carreira)\\b");
    private static final Pattern CAREER_MOVE = Pattern.compile("\\b(become|becoming|move (in)?to|moving (in)?to|grow into|get promoted|promotion|promoted to|next step|path to|plan my path|reach|evolve|devenir|tornar|evoluir|passer)\\b");
    private static final Pattern ONBOARDING = Pattern.compile("\\b(onboard\\w*|new joiners?|newcomers?|new hires?|new starters?|nouveaux arrivants|nouvel arrivant|int[eé]gration|acolhimento|rec[eé]m[- ]chegados|novos colaboradores)\\b");
    private static final Pattern WORKFORCE = Pattern.compile("\\b(senior\\w*|juniors?|seniority|hire|hiring|recruit\\w*|workforce|skills? gaps?|skills? coverage|skills? matrix|skills? map|talent|succession|promot\\w*|embauch\\w*|recrut\\w*|contratar|s[eé]niors?|compet[eê]nc\\w*)\\b");
    private static final Pattern DRAFT = Pattern.compile("\\b(draft|design|write|build|create|prepare|r[eé]diger|cr[eé]er|criar|preparar)\\b.*\\b(course|training|module|formation|curso|forma[cç][aã]o)\\b");
    private static final Pattern UNCOVERED = Pattern.compile("\\b(uncovered|no course|without (a )?course|not covered|missing courses?|sans cours|aucun cours|pas de cours|non couvertes?|sem curso|nenhum curso|sem cursos|n[aã]o cobert[ao]s?)\\b");

    public static Parsed parse(String role, String question, Memory mem, LocalDate ref, Set<String> buNames) {
        String q = question == null ? "" : question.strip(); String m = Lang.norm(q); String lang = Lang.detect(q);
        if (m.isBlank()) return null;
        if (mem == null) mem = Memory.EMPTY;

        // a pending question from the assistant ("What is the reason?") is answered by the next message
        if (mem.pending() != null && mem.pending().startsWith("REJECT:") && Lang.requestIds(q).isEmpty() && !Lang.any(m, "APPROVE") && m.length() >= 3) {
            String reason = reasonOf(q) != null ? reasonOf(q) : q.replaceAll("[.!]+$", "");
            return p("REJECT", lang, a("requestIds", List.of(mem.pending().substring(7)), "reason", reason), "get_pending_approvals=");
        }
        if (Lang.has(m, "GREETING") && Lang.tokens(m).size() <= 4) return p("GREETING", lang, a());

        if (m.matches("^(show (me )?|give me |montre(-moi| moi)? |mostra(-me| me)? )?(my week|my weekly briefing|ma semaine|(a )?minha semana)\\b.*"))
            return p("WEEK", lang, a(), switch (role) {
                case "MANAGER" -> new String[]{"get_team_upcoming_deadlines=", "get_pending_approvals=", "get_team_non_compliant_employees="};
                case "TRAINING" -> new String[]{"get_pending_approvals=", "get_overdue_obligations=", "get_company_compliance="};
                case "FINANCE" -> new String[]{"get_pending_approvals=", "get_budget_status="};
                default -> new String[]{"get_my_next_deadline=", "get_my_pending_training=", "get_my_requests="};
            });

        // several rejections are picked on one card, each with the reason
        if (!role.equals("EMPLOYEE") && Lang.has(m, "REJECT") && Lang.has(m, "ALL") && Lang.requestIds(q).isEmpty()) return p("APPROVALS", lang, a(), "get_pending_approvals=");

        // "and the first one?" after a list of requests: the same thing for that row
        if (!role.equals("EMPLOYEE") && Lang.ordinal(m) != 0 && !mem.requestIds().isEmpty() && Lang.requestIds(q).isEmpty() && !Lang.any(m, "APPROVE", "REJECT")
                && m.length() <= 40 && m.matches("^(and|what about|how about|et|e)\\b.*")) {
            String again = "APPROVE".equals(mem.intent()) || "REJECT".equals(mem.intent()) ? mem.intent() : "APPROVALS";
            return p(again, lang, a("requestIds", pick(mem.requestIds(), Lang.ordinal(m))), "get_pending_approvals=");
        }

        if ((role.equals("EMPLOYEE") || role.equals("MANAGER")) && Lang.has(m, "BUDGET") && Lang.requestIds(q).isEmpty() && !Lang.any(m, "APPROVE", "REJECT")) return p("SWITCH_ROLE", lang, a("targetRole", "FINANCE"));
        // one's own learning belongs to the Employee role
        if (!role.equals("EMPLOYEE") && m.matches(".*\\b(my|mes|meus|minhas) (own )?(trainings?|courses?|certifications?|learning path|formations?|certificats?|formacoes|formacao|cursos|certificacoes)\\b.*") && !Lang.has(m, "TEAM"))
            return p("SWITCH_ROLE", lang, a("targetRole", "EMPLOYEE"));
        // "how many hours does X take?" is about that course, whatever words its title contains
        if (!role.equals("FINANCE") && COURSE_LENGTH.matcher(m).find() && !Lang.has(m, "DEADLINE")) {
            String topic = topicOf(COURSE_LENGTH.matcher(m).replaceAll(" ").replaceAll("\\b(does|do|is|are|will|take|takes|last|lasts|dure|dura|demora|long)\\b", " "));
            if (!topic.isEmpty()) return p("COURSE_INFO", lang, a("topic", topic), "get_course_details=" + topic);
        }
        if (role.equals("EMPLOYEE")) return employee(q, m, lang, mem, ref);
        Parsed found = role.equals("MANAGER") ? manager(q, m, lang, mem, ref) : role.equals("TRAINING") ? training(q, m, lang, mem, ref, buNames) : role.equals("FINANCE") ? finance(q, m, lang, mem, ref, buNames) : null;
        List<String> ids = Lang.requestIds(q);   // a request number on its own means "show me that request"
        return found == null && !ids.isEmpty() ? p("REQUEST_DETAILS", lang, a("requestIds", ids), "get_request_details=") : found;
    }

    /** Roles named in the text ("switch to Manager", "as training"): the target of a role switch. */
    static String roleNamed(String m) {
        if (Lang.has(m, "TEAM") && !m.contains("training") || m.contains("manager") || m.contains("gestionnaire") || m.contains("gestor") || m.contains("responsavel")) return "MANAGER";
        if (m.contains("finance") || m.contains("financ")) return "FINANCE";
        if (m.contains("training team") || m.matches(".*\\b(as|to|en|como|para) training\\b.*") || m.contains("formation team")) return "TRAINING";
        if (m.contains("employee") || m.contains("employe") || m.contains("colaborador")) return "EMPLOYEE";
        return null;
    }

    private static Parsed switchRole(String role, String m, String lang) {
        boolean show = m.matches(".*\\b(show me my team|my team's|montre mon equipe|montre-moi mon equipe|mostra a minha equipa|mostra-me a minha equipa|mostra a equipa|show my team)\\b.*");
        if (!(Lang.has(m, "SWITCH") || show)) return null;
        String target = show ? "MANAGER" : roleNamed(m);
        if (target == null || target.equals(role)) return null;
        return p("SWITCH_ROLE", lang, a("targetRole", target));
    }

    // ------------------------------------------------------------------ EMPLOYEE
    private static Parsed employee(String q, String m, String lang, Memory mem, LocalDate ref) {
        Parsed sw = switchRole("EMPLOYEE", m, lang); if (sw != null) return sw;
        // "3 days instead" right after a reminder answer is a new number of days for the same reminder
        if ("SET_REMINDER".equals(mem.intent()) && m.matches(".*\\b\\d{1,2}\\s*(day|days|jour|jours|dia|dias|week|weeks|semaine|semaines|semana|semanas)\\b.*") && m.length() <= 60)
            return p("SET_REMINDER", lang, a("daysBefore", daysBefore(m)), "get_my_next_deadline=");
        List<String> ids = Lang.requestIds(q); String topic = topicOf(q);
        boolean mentionsRequest = Lang.has(m, "MYREQ") || !ids.isEmpty();

        if (Lang.has(m, "CANCEL") && (mentionsRequest || !topic.isEmpty() || Lang.refersBack(m)))
            {
            String about = withoutOrdinals(topic);
            return p("WITHDRAW", lang, a("requestIds", ids.isEmpty() && Lang.refersBack(m) ? mem.requestIds() : ids, "topic", about, "ordinal", Lang.ordinal(m)), "get_my_requests=" + about);
        }
        if (Lang.has(m, "COMPARE") && !topic.isEmpty()) {
            String[] two = twoTopics(q);
            return p("COMPARE", lang, a("topic", two[0], "topic2", two[1]), "get_course_details=" + two[0], "get_course_details=" + two[1]);
        }
        String goal = topicOf(q.replaceAll("(?i)\\b(i )?(want|would like)( to)?\\b|\\b(move|moving|transition|grow|get) (into|to|in)\\b|\\b(become|becoming) an?\\b|\\bdevenir\\b|\\btornar[- ]me\\b", " "));
        String position = positionIn.apply(q);
        if (position != null && (Lang.has(m, "GOAL") || CAREER_MOVE.matcher(m).find() || CAREER.matcher(m).find())) return p("CAREER_PLAN", lang, a("target", position), "plan_career_path=" + position);
        if (CAREER.matcher(m).find()) return p("CAREER_PLAN", lang, a(), "plan_career_path=");
        if (Lang.has(m, "GOAL") && !goal.isEmpty()) return p("GOAL_PLAN", lang, a("topic", goal), "plan_learning_goal=" + goal);
        if (Lang.has(m, "DETAILS") && !topic.isEmpty()) return p("COURSE_INFO", lang, a("topic", topic), "get_course_details=" + topic);
        if (Lang.has(m, "REMIND") && m.matches(".*\\b(me|moi|mim|myself|nous)\\b.*") && (Lang.has(m, "DEADLINE") || m.contains("before") || m.contains("avant") || m.contains("antes")))
            return p("SET_REMINDER", lang, a("daysBefore", daysBefore(m)), "get_my_next_deadline=");
        if (Lang.has(m, "WHY") && (Lang.has(m, "COMPLIANCE") || Lang.has(m, "OVERDUE") || m.matches(".*\\b(at risk|en danger|em risco|status|statut|estado)\\b.*")))
            return p("WHY_STATUS", lang, a(), "get_my_compliance=", "get_status_reasons=");
        if (Lang.has(m, "WHY") && Lang.tokens(m).size() <= 4 && ("MY_STATUS".equals(mem.intent()) || "WHY_STATUS".equals(mem.intent())))
            return p("WHY_STATUS", lang, a(), "get_my_compliance=", "get_status_reasons=");
        if (ownRequests(m)) return p("MY_REQUESTS", lang, a("requestIds", ids), "get_my_requests=");
        if (mentionsRequest && !Lang.has(m, "REQUEST") || mentionsRequest && (Lang.has(m, "WAITING") || Lang.has(m, "STATUS") || Lang.has(m, "APPROVE")) || !ids.isEmpty())
            return p("MY_REQUESTS", lang, a("requestIds", ids, "topic", ids.isEmpty() ? topic : ""), "get_my_requests=" + (ids.isEmpty() ? "" : ""));
        if (Lang.has(m, "WAITING") && !Lang.has(m, "MISSING") && !m.contains("training") && !m.contains("formation") && !m.contains("deadline"))
            return p("MY_REQUESTS", lang, a(), "get_my_requests=");
        if (Lang.has(m, "RECOMMEND") && !Lang.has(m, "REQUEST")) return p("RECOMMEND", lang, a(), "get_my_recommendations=");
        if (Lang.has(m, "CERT")) return p("CERTS", lang, a(), "get_my_certifications=");
        if (Lang.has(m, "MISSING") || Lang.has(m, "OVERDUE") || m.matches(".*\\b(at risk|em risco|a risque)\\b.*") && !Lang.has(m, "WHY"))
            if (!(Lang.has(m, "DEADLINE") && !Lang.has(m, "MISSING") && !Lang.has(m, "OVERDUE")))
                return p("MISSING", lang, a(), "get_my_pending_training=");
        // asking for a course on a topic (any of the supported phrasings) -> the single request flow
        boolean wants = Lang.has(m, "REQUEST") || Intent.wantsTraining(m.replace("’", "'")) || m.matches(".*\\b(quero|queria|gostava|gostaria|je veux|je voudrais|j aimerais|je souhaite|posso|puis-je|je peux)\\b.*");
        if (!topic.isEmpty() && wants && (Lang.has(m, "LEARN") || Lang.has(m, "REQUEST")))
            return p("REQUEST_COURSE", lang, a("topic", topic), "search_training_catalogue=" + topic);
        // "same for Python", "and for X?" after a course request
        if (!topic.isEmpty() && mem.intent() != null && (mem.intent().equals("REQUEST_COURSE") || mem.intent().equals("COURSE_INFO")) && m.matches("^(same|and|et|e|idem|pareil|mesma|o mesmo|la meme)\\b.*"))
            return p(mem.intent(), lang, a("topic", topic), (mem.intent().equals("COURSE_INFO") ? "get_course_details=" : "search_training_catalogue=") + topic);
        if (Lang.has(m, "DEADLINE")) return p("NEXT_DEADLINE", lang, a(), "get_my_next_deadline=");
        if (Lang.has(m, "COMPLIANCE") || Lang.has(m, "STATUS")) return p("MY_STATUS", lang, a(), "get_my_compliance=");
        return null;
    }

    /** "my requests", "mes demandes", "os meus pedidos": the person means the list of what they already asked for. */
    static boolean ownRequests(String m) {
        List<String> t = Lang.tokens(m);
        for (int i = 1; i < t.size(); i++) {
            if (!Lang.has(t.get(i), "MYREQ") || t.get(i).equals("request") && i + 1 < t.size() && t.get(i + 1).equals("for")) continue;
            for (int j = Math.max(0, i - 2); j < i; j++) if (t.get(j).matches("my|mes|meus|minhas|meu|ma")) return true;
        }
        return false;
    }

    private static String withoutOrdinals(String topic) {
        return String.join(" ", Arrays.stream(topic.split(" ")).filter(w -> !w.matches("last|first|second|third|latest|recent|dernier|derniere|premier|premiere|ultimo|ultima|primeiro|primeira")).toList());
    }

    static String[] twoTopics(String q) {
        String[] parts = Lang.norm(q).split("\\b(?: and | vs\\.? | versus | et | e | with | avec | com | contre )\\b", 2);
        String a1 = topicOf(parts[0]), b1 = parts.length > 1 ? topicOf(parts[1]) : "";
        return new String[]{a1, b1};
    }

    // ------------------------------------------------------------------ MANAGER
    private static Parsed manager(String q, String m, String lang, Memory mem, LocalDate ref) {
        Parsed sw = switchRole("MANAGER", m, lang); if (sw != null) return sw;
        List<String> ids = Lang.requestIds(q); String topic = topicOf(q);
        boolean back = Lang.refersBack(m) || Lang.ordinal(m) != 0;

        if (ONBOARDING.matcher(m).find()) return p("ONBOARDING", lang, a(), "get_onboarding_status=");
        if (WORKFORCE.matcher(m).find() && !Lang.has(m, "APPROVE")) return p("WORKFORCE", lang, a(), "get_workforce_summary=");
        if (Lang.has(m, "DELEGATE")) { LocalDate until = dateOf(m, ref); return p("DELEGATE", lang, a("topic", topic, "until", until == null ? null : until.toString()), "get_delegation_candidates="); }
        if (Lang.has(m, "REJECT") && (!ids.isEmpty() || back)) {
            String reason = reasonOf(q);
            List<String> targets = !ids.isEmpty() ? ids : pick(mem.requestIds(), Lang.ordinal(m));
            return p("REJECT", lang, a("requestIds", targets, "reason", reason), "get_pending_approvals=");
        }
        if (Lang.has(m, "APPROVE") && (Lang.has(m, "ZERO") || Lang.has(m, "ALL") || m.matches(".*\\b(these|those|ceux|esses|estes|ces)\\b.*")) && ids.isEmpty())
            return p("BULK_APPROVE", lang, a("requestIds", mem.requestIds().isEmpty() ? null : mem.requestIds(), "zeroCostOnly", Lang.has(m, "ZERO")), "get_pending_approvals=");
        if (Lang.has(m, "APPROVE") && (!ids.isEmpty() || back)) return p("APPROVE", lang, a("requestIds", !ids.isEmpty() ? ids : pick(mem.requestIds(), Lang.ordinal(m))), "get_pending_approvals=");
        if (Lang.has(m, "WAITFORME") || (Lang.has(m, "APPROVE") || m.contains("approval") || m.contains("approbation") || m.contains("aprovac")) && (Lang.has(m, "WAITING") || m.contains("queue") || m.contains("file")))
            return p("APPROVALS", lang, a(), "get_pending_approvals=");
        String subject = topic.replaceAll("\\b(assign|assigns|assigner|affecte|affecter|atribui|atribua|atribuir|allocate|team|teams|equipe|equipa|everyone|everybody|reports|direct|people|members|them|mandatory|by|until|\\d+)\\b", " ").replaceAll("\\s+", " ").strip();
        if (Lang.has(m, "ASSIGN") && !subject.isEmpty()) return p("ASSIGN", lang, a("topic", subject), "search_training_catalogue=");
        if (Lang.has(m, "REMIND") && !m.matches(".*\\b(me|moi|mim)\\b.*")) return p("REMIND_TEAM", lang, a(), "get_team_non_compliant_employees=");
        if (Lang.has(m, "NEEDS") && (Lang.has(m, "LEARN") || Lang.has(m, "TEAM") || m.contains("course") || m.contains("cours") || m.contains("training"))) return p("TEAM_NEEDS", lang, a(), "get_team_needs=");
        if (Lang.has(m, "AVAILABLE")) { int mo = monthOf(m); return p("AVAILABILITY", lang, a("month", mo == 0 ? null : mo), "get_team_availability="); }
        if (Lang.has(m, "WHY")) return p("WHY_STATUS", lang, a(), "get_team_compliance=", "get_team_non_compliant_employees=");
        if (!topic.isEmpty() && Lang.has(m, "DETAILS")) return p("COURSE_INFO", lang, a("topic", topic), "get_course_details=" + topic);
        // names, not just a count, when the question is about who is at risk
        if (m.matches(".*\\b(at[- ]risk|en danger|a risque|em risco)\\b.*") && !Lang.has(m, "OVERDUE") && !m.matches(".*\\b(how many|combien|quantos)\\b.*"))
            return p("TEAM_AT_RISK", lang, a(), "get_team_at_risk_employees=");
        // overview with the trend since last month
        if (m.matches(".*\\b(how is|how are|comment va|comment vont|como esta|como estao|como vai|team doing|equipe va|equipa)\\b.*") && !Lang.has(m, "OVERDUE") && !Lang.has(m, "DEADLINE"))
            return p("TEAM_STATUS", lang, a(), "get_team_compliance=", "get_team_trend=");
        if (Lang.has(m, "OVERDUE") || Lang.has(m, "MISSING")) return p("TEAM_OVERDUE", lang, a(), "get_team_non_compliant_employees=");
        if (Lang.has(m, "DEADLINE")) return p("TEAM_DEADLINES", lang, a(), "get_team_upcoming_deadlines=");
        if (Lang.has(m, "TEAM") || Lang.has(m, "COMPLIANCE")) return p("TEAM_STATUS", lang, a(), "get_team_compliance=", "get_team_trend=");
        return null;
    }

    private static List<String> pick(List<String> from, int ordinal) {
        if (from == null || from.isEmpty()) return List.of();
        if (ordinal == 0) return from.size() == 1 ? from : List.of();
        int i = ordinal < 0 ? from.size() - 1 : ordinal - 1;
        return i >= 0 && i < from.size() ? List.of(from.get(i)) : List.of();
    }

    // ------------------------------------------------------------------ TRAINING
    private static Parsed training(String q, String m, String lang, Memory mem, LocalDate ref, Set<String> buNames) {
        Parsed sw = switchRole("TRAINING", m, lang); if (sw != null) return sw;
        List<String> ids = Lang.requestIds(q); String topic = topicOf(q); String bu = buIn(m, buNames, q);
        boolean back = Lang.refersBack(m) || Lang.ordinal(m) != 0;

        if (Lang.has(m, "AUDIT") && (m.contains("who") || m.contains("qui") || m.contains("quem")) && !ids.isEmpty()) return p("AUDIT_REQUEST", lang, a("requestIds", ids), "get_request_audit=");
        if (m.matches(".*\\b(what did the assistant|que fez o assistente|qu'a fait l'assistant|qu a fait l assistant|o que o assistente)\\b.*")) return p("AUDIT_ASSISTANT", lang, a("days", 7), "get_assistant_changes=");
        if (Lang.has(m, "REJECT") && (!ids.isEmpty() || back)) return p("REJECT", lang, a("requestIds", !ids.isEmpty() ? ids : pick(mem.requestIds(), Lang.ordinal(m)), "reason", reasonOf(q)), "get_pending_approvals=");
        if (Lang.has(m, "APPROVE") && (Lang.has(m, "ZERO") || m.matches(".*\\b(these|those|all|tous|todos)\\b.*")) && ids.isEmpty()) return p("BULK_APPROVE", lang, a("requestIds", mem.requestIds().isEmpty() ? null : mem.requestIds(), "zeroCostOnly", Lang.has(m, "ZERO")), "get_pending_approvals=");
        if (Lang.has(m, "APPROVE") && (!ids.isEmpty() || back)) return p("APPROVE", lang, a("requestIds", !ids.isEmpty() ? ids : pick(mem.requestIds(), Lang.ordinal(m))), "get_pending_approvals=");
        if (Lang.has(m, "WAITFORME") || (m.contains("approval") || m.contains("approbation") || m.contains("aprovac")) && (Lang.has(m, "WAITING") || m.contains("queue") || m.contains("escalat")))
            return p("APPROVALS", lang, a(), "get_pending_approvals=");
        String skill = skillIn.apply(q);
        if (skill != null && DRAFT.matcher(m).find() && !m.matches(".*(provider|https?://|fournisseur|fornecedor).*")) return p("DRAFT_COURSE", lang, a("skill", skill), "get_skill_gaps=" + skill);
        if (UNCOVERED.matcher(m).find() && (m.contains("skill") || m.contains("compet"))) return p("DRAFT_COURSE", lang, a(), "get_skill_gaps=");
        if (ONBOARDING.matcher(m).find()) return p("ONBOARDING", lang, a(), "get_onboarding_status=");
        if (WORKFORCE.matcher(m).find() && !Lang.has(m, "APPROVE")) return p("WORKFORCE", lang, a(), "get_workforce_summary=");
        if (Lang.has(m, "ADDCOURSE")) return p("CREATE_COURSE", lang, a("text", q, "hours", num(HOURS, q), "cost", cost(q), "url", first(URL, q)), "search_training_catalogue=" + topicOf(q.replaceAll("(?i)add (a )?course|create (a )?course|new course", "")));
        if (Lang.has(m, "CATALOGUE") && (m.contains("enrol") || m.contains("without") || m.contains("sans") || m.contains("sem") || m.contains("never") || m.contains("no ")) && !m.contains("suspend"))
            return p("CATALOGUE_HEALTH", lang, a("kind", "NO_ENROLMENTS"), "get_catalogue_health=NO_ENROLMENTS");
        if (m.contains("suspend") || m.contains("suspens")) return p("CATALOGUE_HEALTH", lang, a("kind", "SUSPENDED"), "get_catalogue_health=SUSPENDED");
        if (Lang.has(m, "WHATIF")) { LocalDate d = dateOf(m, ref); return p("WHATIF", lang, a("date", d == null ? null : d.toString()), "get_whatif=" + (d == null ? "" : d)); }
        if (Lang.has(m, "SYNC") && (m.contains("last") || m.contains("when") || m.contains("derni") || m.contains("quand") || m.contains("ultim") || m.contains("quando") || m.contains("sync")) && !Lang.has(m, "IMPORT"))
            return p("SYNC_INFO", lang, a(), "get_ifcam_change_summary=");
        if (Lang.has(m, "IMPORT") && (m.contains("dry") || m.contains("last") || m.contains("derni") || m.contains("ultim"))) return p("IMPORT_SUMMARY", lang, a(), "get_import_summary=");
        if (Lang.has(m, "REMIND") && !m.matches(".*\\b(me|moi|mim)\\b.*") && (bu != null || Lang.has(m, "OVERDUE") || Lang.has(m, "ALL")))
            return p("REMIND_BU", lang, a("bu", bu), "get_overdue_obligations=");
        if (Lang.has(m, "SEND_ME") && Lang.has(m, "REPORT")) return p("SEND_REPORT", lang, a("monthly", Lang.has(m, "MONTHLY")), "get_company_compliance=", "get_compliance_ranking=");
        if (Lang.has(m, "EXPORT")) return p("EXPORT", lang, a("what", Lang.has(m, "OVERDUE") ? "overdue" : "compliance"));
        boolean rank = m.matches(".*\\b(lowest|worst|highest|best|top|bottom|rank|ranking|ranked|sort|plus bas|plus faibles?|pire|meilleur|menor|menores|pior|melhor)\\b.*");
        if ((Lang.has(m, "BU") || bu == null && rank) && (rank || Lang.has(m, "COMPLIANCE")) && Lang.has(m, "BU"))
            return p("BU_RANK", lang, a("order", m.matches(".*\\b(highest|best|top|meilleur|melhor|maior|maiores)\\b.*") ? "desc" : "asc"), "get_compliance_ranking=" + (m.matches(".*\\b(highest|best|top|meilleur|melhor|maior|maiores)\\b.*") ? "desc" : "asc"));
        if (Lang.has(m, "COMPLIANCE") && (bu != null || m.matches(".*\\b(by|per|par|por|for|in|dans|em|na|no)\\b.*(course|obligation|business unit|bu|period|month|mois|mes|periodo)\\b.*") || Lang.has(m, "BU")))
            return p("COMPLIANCE_BREAKDOWN", lang, a("bu", bu, "dimension", m.contains("course") || m.contains("cours") || m.contains("curso") ? "course" : m.contains("obligation") ? "obligation" : "bu"), "get_compliance_breakdown=" + (bu == null ? "" : bu));
        if (bu != null && mem.intent() != null && m.matches("^(and|et|e)\\b.*")) return p(mem.intent(), lang, a("bu", bu), mem.intent().equals("REMIND_BU") ? "get_overdue_obligations=" : "get_compliance_breakdown=" + bu);
        if (!topic.isEmpty() && Lang.has(m, "DETAILS")) return p("COURSE_INFO", lang, a("topic", topic), "get_course_details=" + topic);
        if (Lang.has(m, "OVERDUE")) return p("OVERDUE", lang, a("bu", bu), "get_overdue_obligations=");
        if (Lang.has(m, "COMPLIANCE")) return p("COMPANY_STATUS", lang, a("bu", bu), bu == null ? "get_company_compliance=" : "get_compliance_breakdown=" + bu);
        return null;
    }

    // ------------------------------------------------------------------ FINANCE
    private static Parsed finance(String q, String m, String lang, Memory mem, LocalDate ref, Set<String> buNames) {
        Parsed sw = switchRole("FINANCE", m, lang); if (sw != null) return sw;
        List<String> ids = Lang.requestIds(q); String bu = buIn(m, buNames, q);
        boolean back = Lang.refersBack(m) || Lang.ordinal(m) != 0;
        if (Lang.has(m, "HISTORY") || m.contains("approvals from") || m.contains("approved spend")) return p("HISTORY", lang, a("monthOffset", m.matches(".*\\b(last month|previous month|mois dernier|mes passado)\\b.*") ? -1 : 0), "get_spend_history=" + (m.matches(".*\\b(last month|previous month|mois dernier|mes passado)\\b.*") ? "-1" : "0"));
        if (Lang.has(m, "REJECT") && (!ids.isEmpty() || back)) return p("REJECT", lang, a("requestIds", !ids.isEmpty() ? ids : pick(mem.requestIds(), Lang.ordinal(m)), "reason", reasonOf(q)), "get_pending_approvals=");
        if (Lang.has(m, "APPROVE") && (!ids.isEmpty() || back)) return p("APPROVE", lang, a("requestIds", !ids.isEmpty() ? ids : pick(mem.requestIds(), Lang.ordinal(m))), "get_pending_approvals=");
        if (Lang.has(m, "ANOMALY")) return p("ANOMALIES", lang, a(), "get_cost_anomalies=");
        if (Lang.has(m, "EXPORT")) return p("EXPORT", lang, a("what", "spend"));
        if (Lang.has(m, "OVERBUDGET")) return p("OVER_BUDGET", lang, a(), "get_budget_status=over");
        if (Lang.has(m, "LARGEST") && (Lang.has(m, "WAITING") || m.contains("request") || m.contains("demande") || m.contains("pedido"))) return p("LARGEST_PENDING", lang, a(), "get_largest_pending=");
        if (Lang.has(m, "SPEND") && Lang.has(m, "PROVIDER")) return p("SPEND_PROVIDER", lang, a(), "get_spend_breakdown=provider");
        if (Lang.has(m, "SPEND") && Lang.has(m, "BU") && bu == null) return p("SPEND_BU", lang, a(), "get_spend_breakdown=bu");
        if (Lang.has(m, "LASTYEAR") || (Lang.has(m, "COMPARE") && m.contains("year"))) return p("COMPARE_YEARS", lang, a(), "get_spend_breakdown=year");
        if (Lang.has(m, "FORECAST") || m.matches(".*\\bq[1-4]\\b.*")) return p("FORECAST", lang, a("bu", bu), "get_budget_status=" + (bu == null ? "" : bu));
        if (Lang.has(m, "BUDGET") || Lang.has(m, "SPEND") || m.matches(".*\\b(left|remaining|reste|restant|sobra|resta|restante)\\b.*")) return p("BUDGET", lang, a("bu", bu), "get_budget_status=" + (bu == null ? "" : bu));
        if (Lang.has(m, "WAITFORME") || Lang.has(m, "WAITING") || m.contains("approval") || m.contains("approbation") || m.contains("aprovac")) return p("APPROVALS", lang, a(), "get_pending_approvals=");
        if (bu != null) return p("BUDGET", lang, a("bu", bu), "get_budget_status=" + bu);
        return null;
    }

    // ------------------------------------------------------------------ helpers
    private static String first(Pattern p, String s) { Matcher x = p.matcher(s); return x.find() ? x.group() : null; }
    private static String num(Pattern p, String s) { Matcher x = p.matcher(s); return x.find() ? x.group(1).replace(',', '.') : null; }
    private static String cost(String s) { Matcher x = COST.matcher(s); if (!x.find()) return null; String v = x.group(1) != null ? x.group(1) : x.group(2); return v.replace(',', '.'); }

    /** A business-unit code from the data ("LCL") named in the question, or null. */
    static String buIn(String m, Set<String> buNames, String original) {
        if (buNames == null) return null;
        for (String t : Lang.tokens(m)) for (String b : buNames) if (b != null && t.equals(Lang.norm(b)) && b.length() >= 2) return b;
        return null;
    }
}
