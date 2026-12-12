package com.klx.learninghub.domain;

import com.klx.learninghub.domain.Model.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Coherent in-memory read view of the database, rebuilt after each committed command. */
public class Snapshot {
    public final long version;
    public Config config;
    public final Map<UUID, Emp> employees = new LinkedHashMap<>();
    public final Map<String, Set<UUID>> alias = new HashMap<>();
    public final Map<UUID, List<UUID>> reports = new HashMap<>();
    public final Map<String, Course> courses = new LinkedHashMap<>();
    public final List<Activity> activities = new ArrayList<>();
    public final List<Assignment> assignments = new ArrayList<>();
    public final Map<String, Request> requests = new LinkedHashMap<>();
    public final List<Cert> certs = new ArrayList<>();
    public final Map<String, String> structure = new LinkedHashMap<>();       // BU -> structure id
    public final Map<String, String> piforGroupCodes = new HashMap<>();        // group -> normalized codes
    public final Map<String, String> piforCourse = new LinkedHashMap<>();     // PIFOR code -> course id
    public final Map<String, Integer> piforDays = new HashMap<>();
    public final List<PathModule> pathModules = new ArrayList<>();
    public final Map<String, String> pathNames = new LinkedHashMap<>();
    public final List<PathAssign> pathAssignments = new ArrayList<>();
    public final List<Access> access = new ArrayList<>();
    public final List<String> graphDiagnostics = new ArrayList<>();
    final Map<String, ComplianceResult> compliance = new ConcurrentHashMap<>();

    Snapshot(long version) { this.version = version; }

    public Emp emp(UUID id) { return employees.get(id); }
    public Optional<UUID> resolveEmail(String e) {
        if (e == null) return Optional.empty();
        Set<UUID> s = alias.get(e.strip().toLowerCase());
        return s != null && s.size() == 1 ? Optional.of(s.iterator().next()) : Optional.empty();
    }
    public List<UUID> directReports(UUID mgr) { return reports.getOrDefault(mgr, List.of()); }

    public boolean isDirectReport(UUID mgr, UUID emp) { Emp e = employees.get(emp); return e != null && mgr.equals(e.managerId()); }

    public String key(LocalDate ref) { return config.revision() + ":" + ref; }

    /** Read-only copy that shares the loaded data but evaluates compliance with another configuration (preview / what-if). */
    public Snapshot withConfig(Config c) {
        Snapshot n = new Snapshot(version);
        n.config = c;
        n.employees.putAll(employees); n.alias.putAll(alias); n.reports.putAll(reports); n.courses.putAll(courses); n.activities.addAll(activities);
        n.assignments.addAll(assignments); n.requests.putAll(requests); n.certs.addAll(certs); n.structure.putAll(structure); n.piforGroupCodes.putAll(piforGroupCodes);
        n.piforCourse.putAll(piforCourse); n.piforDays.putAll(piforDays); n.pathModules.addAll(pathModules); n.pathNames.putAll(pathNames); n.pathAssignments.addAll(pathAssignments);
        n.access.addAll(access); n.graphDiagnostics.addAll(graphDiagnostics);
        return n;
    }
}
