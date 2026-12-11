package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1/certifications")
public class CertificationController {
    private final DataService data; private final ScopeService scope; private final JdbcTemplate jdbc; private final TransactionTemplate tx;
    private final AuditService audit; private final NotificationService notes; private final WorkflowController workflow; private final Idempotency idem;

    public CertificationController(DataService data, ScopeService scope, JdbcTemplate jdbc, TransactionTemplate tx, AuditService audit, NotificationService notes, WorkflowController workflow, Idempotency idem) {
        this.data = data; this.scope = scope; this.jdbc = jdbc; this.tx = tx; this.audit = audit; this.notes = notes; this.workflow = workflow; this.idem = idem;
    }

    @GetMapping
    public Page<Map<String, Object>> list(Caller c, @RequestParam(required = false) String state, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Snapshot s = data.get(); Set<UUID> vis = scope.visible(c);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Cert x : s.certs) {
            if (!vis.contains(x.employeeId())) continue;
            if (state != null && !state.equalsIgnoreCase(x.state())) continue;
            rows.add(Views.cert(x, s));
        }
        rows.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("expirationDate"))).thenComparing(m -> String.valueOf(m.get("id"))));
        return Page.of(rows, page, size);
    }

    public record RegisterBody(String name, String issuer, LocalDate obtainedDate, LocalDate expirationDate, Boolean roleRelevant, String evidenceReference, BigDecimal costEur, String renewsCertificationId, BigDecimal durationHours, String justification) {}

    @PostMapping
    public Map<String, Object> register(Caller c, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody RegisterBody b) {
        c.require("EMPLOYEE");
        return idem.run(c, "certify", key, b, () -> doRegister(c, b));
    }

    private Map<String, Object> doRegister(Caller c, RegisterBody b) {
        Map<String, String> f = new LinkedHashMap<>();
        if (b.name() == null || b.name().isBlank()) f.put("name", "required");
        if (b.issuer() == null || b.issuer().isBlank()) f.put("issuer", "required");
        if (b.obtainedDate() == null) f.put("obtainedDate", "required");
        if (b.expirationDate() == null) f.put("expirationDate", "required");
        if (b.evidenceReference() == null || b.evidenceReference().isBlank()) f.put("evidenceReference", "required");
        if (b.obtainedDate() != null && b.expirationDate() != null && b.expirationDate().isBefore(b.obtainedDate())) f.put("expirationDate", "must not be before obtained date");
        if (b.costEur() != null && b.costEur().signum() < 0) f.put("costEur", "must be >= 0");
        if (!f.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Certification is invalid", f);
        Snapshot s = data.get();
        if (b.renewsCertificationId() != null) {
            Cert parent = s.certs.stream().filter(x -> x.certId().equals(b.renewsCertificationId())).findFirst().orElse(null);
            if (parent == null || !parent.employeeId().equals(c.employeeId())) throw ApiException.invalid("RENEWAL_PARENT_INVALID", "Renewal must replace one of your own certifications");
            if (s.certs.stream().anyMatch(x -> b.renewsCertificationId().equals(x.renews()))) throw ApiException.invalid("RENEWAL_ALREADY_LINKED", "That certification already has a renewal");
        }
        String id; synchronized (this) { Integer n = jdbc.queryForObject("select coalesce(max(substr(cert_id,5)::int),0)+1 from certification where cert_id ~ '^CERT[0-9]+$'", Integer.class); id = String.format("CERT%03d", n); }
        BigDecimal cost = b.costEur() == null ? BigDecimal.ZERO : b.costEur();
        final String certId = id;
        tx.executeWithoutResult(st -> {
            jdbc.update("insert into certification(cert_id, employee_id, name, issuer, obtained_date, expiration_date, role_relevant, validation_state, evidence_reference, cost_eur, renews_cert_id, source) values (?,?,?,?,?,?,?, 'PENDING', ?,?,?, 'APP')",
                    certId, c.employeeId(), b.name().strip(), b.issuer().strip(), b.obtainedDate(), b.expirationDate(), Boolean.TRUE.equals(b.roleRelevant()), b.evidenceReference().strip(), cost, b.renewsCertificationId());
            audit.record(c, "CERTIFICATION_REGISTERED", "certification", certId, null, Map.of("name", b.name(), "renews", String.valueOf(b.renewsCertificationId()), "cost", cost));
            for (UUID u : jdbc.queryForList("select distinct ua.employee_id from user_account ua join user_role ur on ur.user_id = ua.id where ur.role = 'TRAINING'", UUID.class))
                notes.notify(u, "TRAINING", "VALIDATION_NEEDED", "Certification awaiting validation: " + b.name(), certId, "certification", certId, "CERT:" + certId);
        });
        data.invalidate();
        Map<String, Object> out = new LinkedHashMap<>(Views.cert(data.get().certs.stream().filter(x -> x.certId().equals(certId)).findFirst().orElseThrow(), data.get()));
        if (cost.signum() > 0) {   // paid certifications follow the standard sequential approval workflow
            var req = workflow.createRequest(c, new WorkflowController.TrainingRequestBody(null, certId, cost, b.durationHours() == null ? BigDecimal.ZERO : b.durationHours(),
                    b.justification() == null || b.justification().isBlank() ? "Certification " + b.name() : b.justification(), null), certId);
            out.put("trainingRequestId", req.get("id"));
        }
        return out;
    }

    public record ValidationBody(String decision, String comment) {}

    @PostMapping("/{id}/validation")
    public Map<String, Object> validate(Caller c, @PathVariable String id, @RequestBody ValidationBody b) {
        c.require("TRAINING");
        if (b.decision() == null || !(b.decision().equals("VALIDATED") || b.decision().equals("REJECTED"))) throw ApiException.invalid("BAD_DECISION", "decision must be VALIDATED or REJECTED");
        Snapshot s = data.get();
        Cert x = s.certs.stream().filter(k -> k.certId().equals(id)).findFirst().orElseThrow(ApiException::notFound);
        if (!"PENDING".equals(x.state())) throw ApiException.conflict("ALREADY_DECIDED", "Certification already " + x.state());
        tx.executeWithoutResult(st -> {
            jdbc.update("update certification set validation_state = ?, validated_at = ?, validated_by = ? where cert_id = ?", b.decision(), s.config.referenceDate(), c.id(), id);
            audit.record(c, "CERTIFICATION_" + b.decision(), "certification", id, Map.of("state", "PENDING"), Map.of("state", b.decision(), "comment", String.valueOf(b.comment())));
            notes.notify(x.employeeId(), "EMPLOYEE", "CERTIFICATION_" + b.decision(), "Certification " + x.name() + " " + b.decision().toLowerCase(), null, "certification", id, "CERTV:" + id + ":" + b.decision());
        });
        data.invalidate();
        notes.projectTransitions();
        return Views.cert(data.get().certs.stream().filter(k -> k.certId().equals(id)).findFirst().orElseThrow(), data.get());
    }
}
