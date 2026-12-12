package com.klx.learninghub.api;

import com.klx.learninghub.ai.*;
import com.klx.learninghub.common.*;
import com.klx.learninghub.security.Caller;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class AiController {
    private final ChatService chat; private final ToolGateway tools;
    public AiController(ChatService chat, ToolGateway tools) { this.chat = chat; this.tools = tools; }

    @PostMapping("/ai/chat")
    public Map<String, Object> ask(Caller c, @RequestBody ChatService.ChatRequest r) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); return chat.submit(c, r); }

    @GetMapping("/ai/conversations")
    public List<Map<String, Object>> conversations(Caller c) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); return chat.conversations(c); }

    @GetMapping("/ai/conversations/{id}/messages")
    public List<Map<String, Object>> messages(Caller c, @PathVariable String id) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); return chat.messages(c, id); }

    @DeleteMapping("/ai/conversations/{id}")
    public Map<String, Object> delete(Caller c, @PathVariable String id) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); chat.delete(c, id); return Map.of("deleted", true); }

    @GetMapping("/ai/executions/{id}")
    public Map<String, Object> execution(Caller c, @PathVariable String id) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); return chat.execution(c, id); }

    @GetMapping("/ai/executions/{id}/answer")
    public Map<String, Object> answer(Caller c, @PathVariable String id) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        var e = chat.execution(c, id);
        if (!"COMPLETE".equals(e.get("status"))) throw ApiException.conflict("NOT_READY", "Execution is " + e.get("status"));
        return e;
    }

    @PostMapping("/ai/executions/{id}/cancel")
    public Map<String, Object> cancel(Caller c, @PathVariable String id) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); return chat.cancel(c, id); }

    @PostMapping("/ai/executions/{id}/retry")
    public Map<String, Object> retry(Caller c, @PathVariable String id) { c.require("EMPLOYEE", "MANAGER", "TRAINING"); return chat.retry(c, id); }

    /**
     * Minimal MCP-compatible JSON-RPC 2.0 endpoint (initialize, tools/list, tools/call). Implemented in-process rather than as a separate
     * gateway; tool scope derives from the verified caller exactly like REST, and tool schemas are mirrored from docs/architecture/mcp-tools.json.
     */
    @PostMapping("/mcp")
    @SuppressWarnings("unchecked")
    public Map<String, Object> mcp(Caller c, @RequestBody Map<String, Object> req) {
        c.require("EMPLOYEE", "MANAGER", "TRAINING");
        Object id = req.get("id"); String method = String.valueOf(req.get("method"));
        Map<String, Object> res = new LinkedHashMap<>(); res.put("jsonrpc", "2.0"); res.put("id", id);
        try {
            switch (method) {
                case "initialize" -> res.put("result", Map.of("protocolVersion", "2025-03-26", "serverInfo", Map.of("name", "klx-learning-hub-tools", "version", "0.1.0"), "capabilities", Map.of("tools", Map.of())));
                case "tools/list" -> res.put("result", Map.of("tools", tools.list(c)));
                case "tools/call" -> {
                    Map<String, Object> params = (Map<String, Object>) req.getOrDefault("params", Map.of());
                    var r = tools.call(c, String.valueOf(params.get("name")), (Map<String, Object>) params.getOrDefault("arguments", Map.of()));
                    Map<String, Object> structured = new LinkedHashMap<>(); structured.put("referenceDate", r.referenceDate()); structured.put("availability", r.availability()); structured.put("evidenceIds", r.evidenceIds()); structured.put("data", withoutLayout(r.data()));
                    res.put("result", Map.of("content", List.of(Map.of("type", "text", "text", Json.write(structured))), "structuredContent", structured, "isError", false));
                }
                default -> res.put("error", Map.of("code", -32601, "message", "Method not found"));
            }
        } catch (ApiException e) { res.put("error", Map.of("code", e.status.value(), "message", e.code)); }
        return res;
    }

    /** Tools carry their screen layout in "_present" for the chat; it is not part of the tool contract. */
    private static Object withoutLayout(Object data) {
        if (!(data instanceof Map<?, ?> m) || !m.containsKey("_present")) return data;
        Map<Object, Object> copy = new LinkedHashMap<>(m); copy.remove("_present"); return copy;
    }
}
