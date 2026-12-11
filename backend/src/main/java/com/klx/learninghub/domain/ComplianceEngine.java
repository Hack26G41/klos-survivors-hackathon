package com.klx.learninghub.domain;

import com.klx.learninghub.domain.Model.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Deterministic compliance rules (FD 369-371, 367, 128). Pure functions over a Snapshot and the active
 * configuration so dashboards, exports, notifications and the assistant always share one calculation.
 */
@Service
public class ComplianceEngine {
    public static final String COMPLIANT = "COMPLIANT", AT_RISK = "AT_RISK", NON_COMPLIANT = "NON_COMPLIANT", UNRESOLVED = "UNRESOLVED", NOT_APPLICABLE = "NOT_APPLICABLE";

    static final List<PiforRule> RULES = List.of(
            new PiforRule(10, "KLx_Int", "Corporate Services", "head of|codir", "CS - Risk (HeadOf)"),
            new PiforRule(20, "KLx_Int", "Corporate Services", "risk.*assistant", "CS - Risk (Assistant)"),
            new PiforRule(25, "KLx_Int", "CACIB", "prm", "PRM CACIB"),
            new PiforRule(30, "KLx_Int", "*", "head of|prm|sourcing|facilities|procurement", "HeadOf+PRM+Sourcing+Facilities+Procurement"),
            new PiforRule(40, "KLx_Int", "Corporate Services", ".*", "CS-All"),
            new PiforRule(50, "KLx_Int", "CACIB", ".*", "Operational CACIB"),
            new PiforRule(60, "KLx_Int", "*", ".*", "Operational (w/o CACIB)"),
            new PiforRule(70, "KLx_Ext", "CACIB", ".*", "KLx-ext CACIB"),
            new PiforRule(80, "KLx_Ext", "*", ".*", "KLx-ext (W/o CACIB)"));

    /** First matching rule by ascending priority (FD 382). Returns null when none matches. */
    public static String piforGroup(String category, String bu, String role) {
        String r = role == null ? "" : role;
        for (PiforRule p : RULES) {
            if (!p.category().equals(category)) continue;
            if (!p.bu().equals("*") && !p.bu().equals(bu)) continue;
            if (Pattern.compile(p.roleRegex(), Pattern.CASE_INSENSITIVE).matcher(r).find()) return p.group();
        }
        return null;
    }

    public static boolean supportedBu(Snapshot s, String bu) { return bu != null && s.structure.containsKey(bu); }

    public ComplianceResult compute(Snapshot s) { return compute(s, s.config.referenceDate()); }

    public ComplianceResult compute(Snapshot s, LocalDate ref) {
        return s.compliance.computeIfAbsent(s.key(ref), k -> doCompute(s, ref));
    }

    /** Statuses for one obligation (FD 369). Due today is At Risk, not overdue. */
    public static String[] statusOf(LocalDate deadline, LocalDate completion, BigDecimal progress, LocalDate ref, int windowDays) {
        String ts; String comp;
        if (completion != null && !completion.isAfter(ref)) { ts = "COMPLETED"; comp = COMPLIANT; }
        else {
            if (deadline != null && deadline.isBefore(ref)) { ts = "NOT_COMPLETED"; comp = NON_COMPLIANT; }
            else {
                ts = progress != null && progress.signum() > 0 ? "IN_PROGRESS" : "NOT_STARTED";
                comp = deadline != null && !ref.isBefore(deadline.minusDays(windowDays)) ? AT_RISK : COMPLIANT;
            }
        }
        return new String[]{ts, comp};
    }

    private ComplianceResult doCompute(Snapshot s, LocalDate ref) {
        Config cfg = s.config;
        List<Obligation> all = new ArrayList<>();
        List<String> diags = new ArrayList<>();
        Map<UUID, List<Activity>> actsByEmp = new HashMap<>();
        for (Activity a : s.activities) if (a.employeeId() != null) actsByEmp.computeIfAbsent(a.employeeId(), k -> new ArrayList<>()).add(a);
        Map<UUID, List<Assignment>> asgByEmp = new HashMap<>();
        for (Assignment a : s.assignments) if ("MANDATORY".equals(a.type()) && "ACTIVE".equals(a.state())) asgByEmp.computeIfAbsent(a.employeeId(), k -> new ArrayList<>()).add(a);
        Map<UUID, List<Cert>> certsByEmp = new HashMap<>();
        for (Cert c : s.certs) certsByEmp.computeIfAbsent(c.employeeId(), k -> new ArrayList<>()).add(c);

        Map<UUID, EmpStatus> statuses = new LinkedHashMap<>();
        Map<UUID, List<Obligation>> byEmp = new HashMap<>();
        for (Emp e : s.employees.values()) {
            if (!e.active(ref)) continue;
            List<Activity> acts = actsByEmp.getOrDefault(e.id(), List.of());
            boolean supported = supportedBu(s, e.bu());
            // course -> [deadline candidates], sources
            Map<String, List<LocalDate>> deadlines = new LinkedHashMap<>(); Map<String, Set<String>> sources = new LinkedHashMap<>();
            if (supported) {
                String group = piforGroup(e.category(), e.bu(), e.role());
                String codes = group == null ? "" : s.piforGroupCodes.getOrDefault(group, "");
                if (group == null) diags.add("NO_PIFOR_RULE:" + e.display());
                for (String code : codes.isEmpty() ? new String[0] : codes.split("\\|")) {
                    String course = s.piforCourse.get(code);
                    if (course == null) continue;
                    LocalDate regEnd = acts.stream().filter(a -> course.equals(a.courseId()) && "IFCAM".equals(a.provider()) && a.registrationEnd() != null)
                            .map(Activity::registrationEnd).min(Comparator.naturalOrder()).orElse(null);
                    LocalDate base = e.intern() != null ? e.intern() : e.entry();
                    int days = s.piforDays.getOrDefault(code, cfg.initialDeadlineDays());
                    LocalDate dl = regEnd != null ? regEnd : base == null ? null : base.plusDays(days);
                    if (dl == null) diags.add("NO_PIFOR_DEADLINE:" + e.display() + ":" + course);
                    deadlines.computeIfAbsent(course, k -> new ArrayList<>()).add(dl);
                    sources.computeIfAbsent(course, k -> new LinkedHashSet<>()).add("PIFOR:" + code);
                }
            }
            for (Assignment a : asgByEmp.getOrDefault(e.id(), List.of())) {
                deadlines.computeIfAbsent(a.courseId(), k -> new ArrayList<>()).add(a.target());
                sources.computeIfAbsent(a.courseId(), k -> new LinkedHashSet<>()).add("ASSIGNMENT:" + (a.sourceId() == null ? a.id() : a.sourceId()));
            }
            List<Obligation> mine = new ArrayList<>();
            for (var d : deadlines.entrySet()) {
                String courseId = d.getKey(); Course c = s.courses.get(courseId);
                LocalDate dl = d.getValue().stream().filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
                List<Activity> ca = acts.stream().filter(a -> courseId.equals(a.courseId())).toList();
                Activity best = ca.stream().filter(a -> a.completed() && a.completionDate() != null && !a.completionDate().isAfter(ref))
                        .min(Comparator.comparing(Activity::completionDate)).orElse(null);
                if (best == null && ca.stream().anyMatch(a -> a.completed() && a.completionDate() == null)) diags.add("UNDATED_COMPLETION:" + e.display() + ":" + courseId);
                LocalDate completion = best == null ? null : best.completionDate();
                BigDecimal prog = ca.stream().map(Activity::progress).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
                BigDecimal hours = c == null ? null : c.hours();
                int window = hours != null && hours.compareTo(cfg.shortHours()) > 0 ? cfg.warnLong() : cfg.warnShort();
                String[] st = statusOf(dl, completion, prog, ref, window);
                boolean late = completion != null && dl != null && completion.isAfter(dl);
                mine.add(new Obligation(e.id(), "C:" + courseId, "TRAINING", courseId, c == null ? courseId : c.title(), dl, completion, st[0], st[1], late,
                        new ArrayList<>(sources.get(courseId)), best == null ? null : best.provider() + ":" + best.sourceFile() + "#" + best.sourceRow(), prog));
            }
            // certification obligations: validated + role relevant, latest in an explicit renewal chain only
            List<Cert> cs = certsByEmp.getOrDefault(e.id(), List.of());
            Set<String> superseded = new HashSet<>();
            for (Cert c : cs) if (validated(c, ref) && c.renews() != null) superseded.add(c.renews());
            // a replacement supersedes its parent; walk ancestors of any validated replacement
            Map<String, Cert> byId = new HashMap<>(); for (Cert c : cs) byId.put(c.certId(), c);
            for (Cert c : cs) if (validated(c, ref)) { String p = c.renews(); int guard = 0; while (p != null && guard++ < 50) { superseded.add(p); Cert pc = byId.get(p); p = pc == null ? null : pc.renews(); } }
            for (Cert c : cs) {
                if (!validated(c, ref) || superseded.contains(c.certId())) continue;
                String comp;
                if (c.expires() == null) comp = COMPLIANT;
                else if (c.expires().isBefore(ref)) comp = NON_COMPLIANT;
                else if (!ref.isBefore(c.expires().minusDays(cfg.warnCert()))) comp = AT_RISK;
                else comp = COMPLIANT;
                mine.add(new Obligation(e.id(), "K:" + c.certId(), "CERTIFICATION", c.certId(), c.name(), c.expires(), null, comp.equals(NON_COMPLIANT) ? "EXPIRED" : "VALID", comp, false,
                        List.of("CERTIFICATION:" + c.certId()), c.evidence(), null));
            }
            int comp = 0, risk = 0, non = 0;
            for (Obligation o : mine) switch (o.compliance()) { case COMPLIANT -> comp++; case AT_RISK -> risk++; default -> non++; }
            String status;
            if (non > 0) status = NON_COMPLIANT;
            else if (!supported) status = UNRESOLVED;
            else if (risk > 0) status = AT_RISK;
            else if (!mine.isEmpty()) status = COMPLIANT;
            else status = NOT_APPLICABLE;
            statuses.put(e.id(), new EmpStatus(e.id(), status, !supported, comp, risk, non));
            byEmp.put(e.id(), mine); all.addAll(mine);
        }
        return new ComplianceResult(cfg, all, statuses, byEmp, diags);
    }

    static boolean validated(Cert c, LocalDate ref) {
        return c.relevant() && "VALIDATED".equals(c.state()) && (c.validatedAt() == null || !c.validatedAt().isAfter(ref));
    }

    public static long daysUntil(LocalDate ref, LocalDate d) { return d == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(ref, d); }
}
