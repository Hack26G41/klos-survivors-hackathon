package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.ifcam.IfcamService;
import com.klx.learninghub.security.Caller;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1/ifcam/synchronizations")
public class IfcamController {
    private final IfcamService ifcam; private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    public IfcamController(IfcamService ifcam, org.springframework.jdbc.core.JdbcTemplate jdbc) { this.ifcam = ifcam; this.jdbc = jdbc; }

    public record SyncBody(LocalDate referenceDate) {}

    @PostMapping
    public Map<String, Object> run(Caller c, @RequestBody(required = false) SyncBody b) { c.require("TRAINING"); return ifcam.synchronize(c, b == null ? null : b.referenceDate()); }

    @GetMapping
    public List<Map<String, Object>> list(Caller c) {
        c.require("TRAINING");
        return jdbc.queryForList("select id from ifcam_run order by created_at desc limit 20", UUID.class).stream().map(id -> ifcam.summary(id, false)).toList();
    }

    private UUID id(String s) { try { return UUID.fromString(s); } catch (Exception e) { throw ApiException.notFound(); } }

    @GetMapping("/{id}")
    public Map<String, Object> get(Caller c, @PathVariable String id) { c.require("TRAINING"); return ifcam.get(id(id)); }

    @GetMapping("/{id}/changes")
    public Page<Map<String, Object>> changes(Caller c, @PathVariable String id, @RequestParam(required = false) String action, @RequestParam(required = false) String field,
                                             @RequestParam(required = false) String externalId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("TRAINING"); return ifcam.changes(id(id), action, field, externalId, page, size);
    }

    @GetMapping("/{id}/directory.csv")
    public ResponseEntity<byte[]> directory(Caller c, @PathVariable String id) {
        c.require("TRAINING");
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"IFCAM_Directory.csv\"").body(ifcam.directoryCsv(id(id)));
    }

    @GetMapping("/{id}/changes.csv")
    public ResponseEntity<byte[]> changesCsv(Caller c, @PathVariable String id) {
        c.require("TRAINING");
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"IFCAM_Change_Report.csv\"").body(ifcam.changesCsv(id(id)));
    }
}
