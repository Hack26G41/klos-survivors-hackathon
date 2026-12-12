package com.klx.learninghub.ai;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Language helpers for the assistant: accent-free normalisation, typo-tolerant concept matching in English, French and
 * Portuguese, language detection and small entity extractors (request numbers, dates). Pure, so it is unit-tested without a database.
 */
public final class Lang {
    private Lang() {}

    public static String norm(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\''), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return t.replaceAll("[^\\p{L}\\p{N}#+@_./:'\\-\\s]", " ").replaceAll("\\s+", " ").strip();
    }

    public static List<String> tokens(String normalized) {
        List<String> out = new ArrayList<>();
        for (String w : normalized.split("[^\\p{L}\\p{N}#+]+")) if (!w.isBlank()) out.add(w);
        return out;
    }

    /** Concept vocabularies. An entry ending in "*" is a stem; an entry with a space is a phrase; anything else is a word matched with one typo of tolerance. */
    private static final Map<String, List<String>> VOCAB = new HashMap<>();
    private static void v(String concept, String... words) { VOCAB.put(concept, List.of(words)); }
    static {
        v("REQUEST", "request*", "ask for", "sign me up", "signup", "sign up", "enrol*", "enroll*", "register*", "put me on", "book me", "inscri*", "demand*", "solicit*", "inscrev*", "quero fazer", "je veux suivre", "je voudrais suivre", "pedir", "pedido*", "souhaite suivre", "i want to take", "i'd like to take", "id like to take");
        v("LEARN", "learn*", "study*", "apprendre", "aprender", "estudar", "etudier", "formation*", "formacao", "formacoes", "course*", "cours", "curso*", "training*", "class", "classes", "workshop*", "treinamento*");
        v("CANCEL", "cancel*", "withdraw*", "retract*", "annul*", "retire*", "retirer", "cancelar", "desist*", "remove my request", "take back", "drop my request");
        v("APPROVE", "approv*", "accept*", "valid*", "aprov*", "autoris*", "okay", "sign off", "ok it");
        v("REJECT", "reject*", "declin*", "refus*", "rejet*", "rejeit*", "recus*", "deny", "denied", "turn down");
        v("MYREQ", "requests", "request", "demandes", "demande", "pedidos", "pedido", "inscriptions");
        v("WAITING", "waiting", "pending", "await*", "attente", "attend*", "espera*", "aguard*", "pendente*", "in progress", "en cours", "em curso", "em andamento");
        v("STATUS", "status", "statut", "estado", "state", "where is", "progress", "avancement", "andamento", "situation", "situacao");
        v("MISSING", "missing", "mandatory", "required", "obligatoire*", "manquant*", "manque*", "em falta", "falta*", "obrigatori*", "todo", "to do", "a faire", "por fazer", "incomplete", "outstanding", "remaining");
        v("OVERDUE", "overdue", "late", "behind", "retard*", "atras*", "vencid*", "past due", "en retard", "em atraso", "non-compliant", "non compliant", "noncompliant", "nao conforme", "non conforme");
        v("DEADLINE", "deadline*", "due", "echeance*", "prazo*", "date limite", "data limite", "next", "prochain*", "proximo*", "upcoming");
        v("CERT", "certif*", "licen*", "diplom*");
        v("EXPIRED", "expire*", "expir*", "expirou", "perime*", "caduc*", "venceu");
        v("RECOMMEND", "recommend*", "suggest*", "recommand*", "recomend*", "sugerir", "suggerer", "conseill*", "propos*", "aconselh*");
        v("TEAM", "team", "equipe", "equipa", "direct report*", "my people", "subordin*", "membres", "membros", "collaborat*", "colaborador*", "my staff");
        v("DELEGATE", "delegat*", "deleg*", "deleguer", "delegation");
        v("ASSIGN", "assign*", "atribu*", "affect*", "assigner", "enrol them", "allocate");
        v("REMIND", "remind*", "nudge*", "relanc*", "rappel*", "rappeler", "lembr*", "alert me", "notify me", "prevenez-moi", "avise-me", "avisa-me", "ping");
        v("BUDGET", "budget*", "orcament*", "enveloppe");
        v("SPEND", "spend*", "spent", "depens*", "gasto*", "despes*", "cost*", "cout*", "custo*", "expenditure");
        v("FORECAST", "forecast*", "previsi*", "prevision*", "projection*", "projecao");
        v("BU", "business unit*", "bu", "bus", "unite*", "unidade*", "departement*", "department*");
        v("COMPLIANCE", "complian*", "conform*", "conformidade", "conformite");
        v("WHY", "why", "pourquoi", "porque", "por que", "explain*", "explique*", "expliquer", "how come", "reason for");
        v("COMPARE", "compar*", "versus", "vs", "difference between", "differences between", "diferenca entre", "difference entre");
        v("DETAILS", "tell me about", "details", "detail", "info about", "information about", "information on", "more about", "what is the course", "describe", "detalhes", "detalhe", "details sur", "parle-moi de", "parlez-moi de", "fale-me sobre", "fala-me sobre", "informations sur", "informacao sobre", "infos sur");
        v("GOAL", "move into", "moving into", "move to", "become a", "become an", "career", "carriere", "carreira", "transition", "switch to a career", "devenir", "tornar-me", "tornar me", "change of career", "reconversion", "grow into", "path to becoming", "upskill", "reskill", "get into");
        v("SWITCH", "switch to", "switch role", "change role", "passer en", "passer au", "mudar para", "trocar para", "as a manager", "as manager", "as training", "as finance", "show me my team", "my team's", "montre mon equipe", "mostra a minha equipa", "mostra a equipa");
        v("ZERO", "zero-cost", "zero cost", "free", "no cost", "gratuit*", "gratis", "sans cout", "sem custo", "0 eur", "0 €");
        v("ALL", "all", "every", "tous", "toutes", "todos", "todas", "tout");
        v("AVAILABLE", "available", "availability", "disponible*", "disponivel*", "disponibilidade", "free time", "capacity");
        v("NEEDS", "need most", "needs most", "need the most", "most needed", "needs", "besoin", "precisa*", "necessit*");
        v("MONTHLY", "monthly", "mensuel*", "mensal*", "every month", "chaque mois", "todos os meses");
        v("EXPORT", "export*", "download*", "csv", "exporter", "telecharg*", "descarreg*", "exportar");
        v("SEND_ME", "send me", "email me", "mail me", "envoie-moi", "envoyez-moi", "envia-me", "envie-me");
        v("PROVIDER", "provider*", "fournisseur*", "fornecedor*", "vendor*");
        v("LARGEST", "largest", "biggest", "highest", "most expensive", "plus gros", "plus eleve*", "maior*", "mais caro*", "top");
        v("OVERBUDGET", "over budget", "over-budget", "overspend*", "exceed*", "depass*", "excede*", "ultrapass*", "above budget");
        v("ANOMALY", "anomal*", "unusual", "suspicious", "outlier*", "abnormal*", "inhabituel*", "incomum", "estranh*", "too high", "far above");
        v("HISTORY", "history", "historique", "historico", "last month", "previous month", "mois dernier", "mes passado", "past approvals", "approvals from");
        v("LASTYEAR", "last year", "previous year", "annee derniere", "ano passado", "year over year", "yoy");
        v("AUDIT", "audit*", "who approved", "who rejected", "who decided", "qui a approuve", "quem aprovou", "what did the assistant");
        v("SYNC", "sync*", "ifcam", "directory", "annuaire");
        v("IMPORT", "import*", "dry-run", "dry run", "importacao", "importation");
        v("WHATIF", "what if", "what changes if", "if the reference date", "que se passe-t-il", "e se a data", "et si la date", "move the reference date", "moves to");
        v("CATALOGUE", "catalog*", "catalogue", "catalogo", "courses without", "no enrolment*", "no enrollment*", "suspended", "suspendu*", "suspens*", "never taken");
        v("ADDCOURSE", "add a course", "add course", "create a course", "new course", "ajouter un cours", "nouveau cours", "adicionar um curso", "novo curso", "add to catalogue", "add to the catalogue");
        v("REPORT", "report*", "summary", "resume", "relatorio*", "rapport*", "sumario");
        v("GREETING", "hello", "hi", "hey", "bonjour", "salut", "ola", "bom dia", "boa tarde", "good morning", "good afternoon", "thanks", "thank you", "merci", "obrigado", "obrigada");
        v("WAITFORME", "waiting for me", "waiting for my", "for my approval", "awaiting my", "needs my approval", "need my approval", "a approuver", "para aprovar", "attend mon", "to approve", "a valider", "pour moi", "para mim");
        v("PERSON", "for", "pour", "para", "to", "a");
    }

    private static int dist(String a, String b, int max) {
        if (Math.abs(a.length() - b.length()) > max) return max + 1;
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i; int best = cur[0];
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                best = Math.min(best, cur[j]);
            }
            if (best > max) return max + 1;
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    /** True when the (normalised) text expresses the concept. Words of 5 or more letters tolerate one typo (two from 9 letters). */
    public static boolean has(String m, String concept) {
        List<String> entries = VOCAB.get(concept);
        if (entries == null) throw new IllegalArgumentException("Unknown concept " + concept);
        List<String> toks = tokens(m);
        for (String e0 : entries) {
            boolean stem = e0.endsWith("*");
            String e = norm(stem ? e0.substring(0, e0.length() - 1) : e0);
            if (e.contains(" ") || e.contains("-")) { if (m.contains(e)) return true; continue; }
            int tol = e.length() >= 9 ? 2 : e.length() >= 5 ? 1 : 0;
            for (String t : toks) {
                if (stem) { if (t.startsWith(e) || (tol > 0 && t.length() >= e.length() && dist(t.substring(0, e.length()), e, 1) <= 1)) return true; }
                else if (t.equals(e) || (tol > 0 && dist(t, e, tol) <= tol)) return true;
            }
        }
        return false;
    }

    public static boolean any(String m, String... concepts) { for (String c : concepts) if (has(m, c)) return true; return false; }

    // ---- language
    private static final Set<String> FR = Set.of("je", "mon", "ma", "mes", "est", "les", "des", "une", "un", "quels", "quelle", "quel", "qui", "pour", "avec", "dans", "sur", "pas", "veux", "voudrais", "suis", "equipe", "formation", "formations", "obligatoires", "ai", "ou", "et", "le", "la", "du", "au", "aux", "moi", "montre", "combien", "quand", "comment", "pourquoi", "peux", "puis", "svp", "merci", "bonjour", "annuler", "demande", "approuver", "refuser");
    private static final Set<String> PT = Set.of("eu", "meu", "minha", "meus", "minhas", "os", "as", "uma", "um", "quais", "qual", "quem", "para", "com", "em", "nao", "quero", "queria", "estou", "equipa", "formacao", "formacoes", "obrigatorias", "obrigatorios", "tenho", "ou", "e", "o", "a", "do", "da", "dos", "das", "mim", "mostra", "quanto", "quando", "como", "porque", "posso", "pode", "obrigado", "obrigada", "ola", "cancelar", "pedido", "aprovar", "rejeitar", "preciso", "equipe", "curso", "cursos", "estao", "esta", "tem");
    private static final Set<String> EN = Set.of("i", "my", "the", "is", "are", "what", "which", "who", "for", "with", "me", "to", "of", "and", "do", "does", "can", "please", "want", "would", "like", "show", "how", "when", "why", "have", "has", "need", "am", "request", "team", "course", "training");

    /** "en", "fr" or "pt": the language the person wrote in (English when unclear). */
    public static String detect(String question) {
        String n = norm(question); int fr = 0, pt = 0, en = 0;
        if (question != null && question.matches("(?s).*[àâçéèêëîïôùûœ].*")) fr += 1;
        if (question != null && question.matches("(?s).*[ãõáíóúâêô].*") && !question.matches("(?s).*[èëîïùûœ].*")) pt += 1;
        for (String t : tokens(n)) { if (FR.contains(t)) fr++; if (PT.contains(t)) pt++; if (EN.contains(t)) en++; }
        if (fr > pt && fr > en) return "fr";
        if (pt > fr && pt > en) return "pt";
        if (fr == pt && fr > en && fr > 0) return question != null && question.matches("(?s).*[ãõ].*") ? "pt" : "fr";
        return "en";
    }

    // ---- entities
    private static final Pattern REQ_ID = Pattern.compile("\\br\\s?-?(\\d{2,6})\\b", Pattern.CASE_INSENSITIVE);
    public static List<String> requestIds(String question) {
        List<String> out = new ArrayList<>(); if (question == null) return out;
        Matcher m = REQ_ID.matcher(question);
        while (m.find()) { String id = String.format("R%0" + Math.max(3, m.group(1).length()) + "d", Integer.parseInt(m.group(1))); if (!out.contains(id)) out.add(id); }
        return out;
    }

    private static final Map<String, Integer> ORD = new HashMap<>();
    static {
        String[][] o = {{"first", "1st", "premier", "premiere", "primeiro", "primeira", "1"}, {"second", "2nd", "deuxieme", "segundo", "segunda", "2"}, {"third", "3rd", "troisieme", "terceiro", "terceira", "3"}, {"fourth", "4th", "quatrieme", "quarto", "quarta", "4"}, {"fifth", "5th", "cinquieme", "quinto", "quinta", "5"}};
        for (int i = 0; i < o.length; i++) for (String w : o[i]) ORD.put(w, i + 1);
        ORD.put("last", -1); ORD.put("dernier", -1); ORD.put("derniere", -1); ORD.put("ultimo", -1); ORD.put("ultima", -1);
    }
    /** "the second", "le deuxième", "o terceiro", "number 2" -> 2; "the last" -> -1; 0 when none. */
    public static int ordinal(String m) {
        for (String t : tokens(m)) if (ORD.containsKey(t) && !t.matches("\\d")) return ORD.get(t);
        Matcher x = Pattern.compile("\\b(?:number|numero|n[o°]?|#|option|choix|opcao)\\s*(\\d)\\b").matcher(m);
        if (x.find()) return Integer.parseInt(x.group(1));
        return 0;
    }

    /** "that one", "this one", "celui-la", "esse", "it": a reference to the thing just discussed. */
    public static boolean refersBack(String m) {
        return m.matches(".*\\b(that one|this one|that request|this request|those|these|them|it|that|celui-la|celle-la|cette demande|celle-ci|celui-ci|esse|essa|este|esta|aquele|aquela|esse pedido|este pedido|ce truc|la meme|same)\\b.*");
    }
}
