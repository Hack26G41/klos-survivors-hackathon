package com.klx.learninghub.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Immutable read model records loaded into a Snapshot. */
public final class Model {
    private Model() {}

    public record Config(int revision, LocalDate referenceDate, LocalDate intervalStart, LocalDate intervalEnd, BigDecimal shortHours,
                         int warnShort, int warnLong, int warnCert, int initialDeadlineDays, boolean atRiskCompliant, int reminderDays,
                         String trainingApprover, String financeApprover) {}

    public record Emp(UUID id, String name, String type, String internalCode, String externalCode, String bu, String otherBu, String team, String role,
                      String jobTitle, String email, String emailKlx, String managerEmail, String managerName, LocalDate entry, LocalDate intern, LocalDate leave,
                      boolean activeFlag, String ifcamId, String gender, LocalDate birth, UUID managerId) {
        public boolean active(LocalDate ref) {
            return activeFlag && (entry == null || !entry.isAfter(ref)) && (leave == null || leave.isAfter(ref));
        }
        public String category() { return "Internal".equalsIgnoreCase(type) ? "KLx_Int" : "KLx_Ext"; }
        public String display() { return email != null ? email : emailKlx; }
        public Emp withManager(UUID m) {
            return new Emp(id, name, type, internalCode, externalCode, bu, otherBu, team, role, jobTitle, email, emailKlx, managerEmail, managerName, entry, intern, leave, activeFlag, ifcamId, gender, birth, m);
        }
    }

    public record Course(String courseId, String provider, String contentId, String title, String category, BigDecimal hours, BigDecimal cost, boolean active, String url, int version) {
        public static final String SUSPENDED_PREFIX = "[Offre suspendue]";
        /** Suspended offers are imported as supplied (active) but can never be enrolled in, requested, assigned or recommended. */
        public boolean suspended() { return title != null && title.strip().regionMatches(true, 0, SUSPENDED_PREFIX, 0, SUSPENDED_PREFIX.length()); }
        public boolean orderable() { return active && !suspended(); }
    }

    public record Activity(UUID id, String provider, UUID employeeId, String courseId, String contentId, String contentName, BigDecimal progress, boolean completed,
                           LocalDate completionDate, LocalDate activityDate, LocalDate registrationEnd, BigDecimal hours, String requestId, String sourceFile, int sourceRow) {}

    public record Assignment(UUID id, String sourceId, UUID employeeId, String courseId, String type, LocalDate assigned, LocalDate target, String state, String actor) {}

    public record Decision(String requestId, int sequence, String role, String decision, LocalDate date, UUID actor) {}

    public record Request(UUID id, String requestId, UUID employeeId, String courseId, String certificationId, LocalDate date, BigDecimal cost, BigDecimal hours,
                          String justification, String costCenter, String state, String stage, boolean paid, int version, List<Decision> decisions) {}

    public record Cert(UUID id, String certId, UUID employeeId, String name, String issuer, LocalDate obtained, LocalDate expires, boolean relevant, String state,
                       String evidence, LocalDate validatedAt, String renews) {}

    public record PathModule(String pathId, String moduleId, String courseId, boolean mandatory, int sequence) {}
    public record PathAssign(String id, UUID employeeId, String pathId, LocalDate assigned, LocalDate target) {}
    public record Access(String id, UUID employeeId, String provider, String state, LocalDate renewal) {}
    public record PiforRule(int priority, String category, String bu, String roleRegex, String group) {}

    // ---- compliance outputs
    public record Obligation(UUID employeeId, String key, String kind, String refId, String title, LocalDate deadline, LocalDate completion, String trainingStatus,
                             String compliance, boolean late, List<String> sources, String evidence, BigDecimal progress) {}

    public record EmpStatus(UUID employeeId, String status, boolean eligibilityUnresolved, int compliant, int atRisk, int nonCompliant) {}

    public record ComplianceResult(Config config, List<Obligation> obligations, Map<UUID, EmpStatus> byEmployee, Map<UUID, List<Obligation>> byEmployeeObl, List<String> diagnostics) {}
}
