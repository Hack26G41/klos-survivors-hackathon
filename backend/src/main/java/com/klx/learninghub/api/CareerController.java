package com.klx.learninghub.api;

import com.klx.learninghub.career.CareerService;
import com.klx.learninghub.common.ApiException;
import com.klx.learninghub.domain.ScopeService;
import com.klx.learninghub.security.Caller;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** Career paths, the workforce skills view, onboarding of newcomers and course drafts for uncovered skills. */
@RestController
@RequestMapping("/api/v1")
public class CareerController {
    private final CareerService career; private final ScopeService scope;
    public CareerController(CareerService career, ScopeService scope) { this.career = career; this.scope = scope; }

    // ---- career path
    @GetMapping("/career/positions")
    public List<Map<String, Object>> positions(Caller c) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); return career.positions(); }

    /** A plan towards a target position. An Employee plans for themselves; a Manager or Training may look at someone in their scope. */
    @GetMapping("/career/plan")
    public Map<String, Object> plan(Caller c, @RequestParam(required = false) String current, @RequestParam(required = false) String target, @RequestParam(required = false) String employeeId) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        UUID who = c.employeeId();
        if (employeeId != null && !employeeId.isBlank()) {
            who = scope.parse(employeeId);
            if (c.is("EMPLOYEE") && !who.equals(c.employeeId())) throw ApiException.notFound();
            scope.requireVisible(c, who);
        }
        return career.plan(c, who, current, target);
    }

    public record StartBody(String current, String target) {}

    @PostMapping("/career/plan/start")
    public Map<String, Object> start(Caller c, @RequestBody StartBody b) { return career.start(c, b.current(), b.target()); }

    // ---- workforce
    @GetMapping("/skills/workforce")
    public Map<String, Object> workforce(Caller c, @RequestParam(defaultValue = "60") double targetSeniorShare, @RequestParam(defaultValue = "80") double readiness,
                                         @RequestParam(defaultValue = "10") double juniorFloor) {
        return career.workforce(c, new CareerService.Assumptions(targetSeniorShare / 100, readiness / 100, juniorFloor / 100));
    }

    @GetMapping("/skills/framework")
    public Map<String, Object> framework(Caller c) { c.require("MANAGER", "TRAINING"); return career.framework(); }

    // ---- drafts
    public record DraftBody(Boolean force) {}

    @PostMapping("/skills/{skillId}/drafts")
    public Map<String, Object> draft(Caller c, @PathVariable String skillId, @RequestBody(required = false) DraftBody b) { return career.draftFor(c, skillId, b != null && Boolean.TRUE.equals(b.force())); }

    @GetMapping("/skills/drafts")
    public List<Map<String, Object>> drafts(Caller c) { return career.drafts(c); }

    @PostMapping("/skills/drafts/{courseId}/publish")
    public Map<String, Object> publish(Caller c, @PathVariable String courseId) { return career.publish(c, courseId); }

    public record RejectBody(String reason) {}

    @PostMapping("/skills/drafts/{courseId}/reject")
    public Map<String, Object> reject(Caller c, @PathVariable String courseId, @RequestBody(required = false) RejectBody b) { return career.reject(c, courseId, b == null ? null : b.reason()); }

    // ---- onboarding
    @GetMapping("/onboarding")
    public Map<String, Object> onboarding(Caller c) { return career.onboarding(c); }

    @GetMapping("/onboarding/paths")
    public List<Map<String, Object>> onboardingPaths(Caller c) { c.require("MANAGER", "TRAINING"); return career.onboardingTemplates(); }

    public record AssignBody(List<String> employeeIds) {}

    @PostMapping("/onboarding/assign")
    public Map<String, Object> assign(Caller c, @RequestBody(required = false) AssignBody b) { return career.assignOnboarding(c, b == null ? null : b.employeeIds()); }
}
