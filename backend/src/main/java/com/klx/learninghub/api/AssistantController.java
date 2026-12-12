package com.klx.learninghub.api;

import com.klx.learninghub.ai.AssistantService;
import com.klx.learninghub.security.Caller;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;

/**
 * Assistant history and streaming (Phase 4). A person only ever reads and changes their own conversations for the role they are signed in with.
 * Stream events (text/event-stream, JSON data): meta, phase, tool_start, tool_end, token, done, error (schemas in docs/architecture/openapi.json).
 */
@RestController
@RequestMapping("/api/v1/assistant")
public class AssistantController {
    private final AssistantService svc;
    public AssistantController(AssistantService svc) { this.svc = svc; }

    private static Caller who(Caller c) { return c.require("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE"); }

    @GetMapping("/briefing")
    public Map<String, Object> briefing(Caller c, @RequestParam(required = false) String lang) { return svc.briefing(who(c), lang); }

    @GetMapping("/capabilities")
    public Map<String, Object> capabilities(Caller c) { return svc.capabilities(who(c)); }

    @GetMapping("/conversations")
    public List<Map<String, Object>> list(Caller c, @RequestParam(required = false) String q) { return svc.list(who(c), q); }

    @PostMapping("/conversations")
    public Map<String, Object> create(Caller c) { return svc.create(who(c)); }

    @DeleteMapping("/conversations")
    public Map<String, Object> clear(Caller c) { return Map.of("deleted", svc.clearAll(who(c))); }

    @GetMapping("/conversations/{id}")
    public Map<String, Object> get(Caller c, @PathVariable String id) { return svc.get(who(c), id); }

    @PatchMapping("/conversations/{id}")
    public Map<String, Object> patch(Caller c, @PathVariable String id, @RequestBody AssistantService.PatchBody b) { return svc.patch(who(c), id, b); }

    @DeleteMapping("/conversations/{id}")
    public Map<String, Object> delete(Caller c, @PathVariable String id) { svc.delete(who(c), id); return Map.of("deleted", true, "undoSeconds", 45); }

    @PostMapping("/conversations/{id}/restore")
    public Map<String, Object> restore(Caller c, @PathVariable String id) { return svc.restore(who(c), id); }

    @PostMapping(value = "/conversations/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(Caller c, @PathVariable String id, @RequestBody AssistantService.StreamBody b) { return svc.stream(who(c), id, b); }

    @PostMapping("/messages/{id}/cancel")
    public Map<String, Object> cancel(Caller c, @PathVariable String id) { svc.stop(who(c), id); return Map.of("stopped", true); }

    @PostMapping("/messages/{id}/feedback")
    public Map<String, Object> feedback(Caller c, @PathVariable String id, @RequestBody AssistantService.FeedbackBody b) { svc.feedback(who(c), id, b); return Map.of("saved", true); }

    @GetMapping("/actions/{id}")
    public Map<String, Object> preview(Caller c, @PathVariable String id) { return svc.preview(who(c), id); }

    @PostMapping("/actions/{id}/confirm")
    public Map<String, Object> confirm(Caller c, @PathVariable String id, @RequestBody(required = false) AssistantService.ConfirmBody b) { return svc.confirm(who(c), id, b); }

    @PostMapping("/actions/{id}/dismiss")
    public Map<String, Object> dismiss(Caller c, @PathVariable String id) { return svc.dismiss(who(c), id); }

    public record RetentionBody(Integer days) {}

    @GetMapping("/retention")
    public Map<String, Object> retention(Caller c) { c.require("TRAINING"); return Map.of("days", svc.retentionDays()); }

    @PutMapping("/retention")
    public Map<String, Object> setRetention(Caller c, @RequestBody RetentionBody b) { c.require("TRAINING"); return Map.of("days", svc.setRetention(c, b == null ? null : b.days())); }
}
