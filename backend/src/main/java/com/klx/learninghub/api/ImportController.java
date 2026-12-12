package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.DataService;
import com.klx.learninghub.importer.ImportService;
import com.klx.learninghub.security.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/api/v1/imports")
public class ImportController {
    private final ImportService imports; private final JdbcTemplate jdbc; private final DataService data;
    public ImportController(ImportService imports, JdbcTemplate jdbc, DataService data) { this.imports = imports; this.jdbc = jdbc; this.data = data; }

    @GetMapping("/adapters")
    public List<Map<String, Object>> adapters(Caller c) { c.require("TRAINING"); return imports.adapterNames(); }

    /** Validated upload: allow-listed adapter and file name, size limit; returns the job immediately (repeat of same bytes replays). */
    @PostMapping(consumes = "multipart/form-data")
    public Map<String, Object> upload(Caller c, @RequestParam String adapter, @RequestParam("file") MultipartFile file) throws IOException {
        c.require("TRAINING");
        return imports.importUpload(c, adapter, file.getOriginalFilename(), file.getBytes());
    }

    /** Preview only: what would load, what would be rejected, with diagnostics. Nothing is committed. */
    @PostMapping(value = "/dry-run", consumes = "multipart/form-data")
    public Map<String, Object> dryRun(Caller c, @RequestParam String adapter, @RequestParam("file") MultipartFile file) throws IOException {
        c.require("TRAINING");
        return imports.dryRun(c, adapter, file.getOriginalFilename(), file.getBytes());
    }

    /** Re-runs the whole baseline from the configured data directory (idempotent by file hash). */
    @PostMapping("/run")
    public List<Map<String, Object>> run(Caller c) { c.require("TRAINING"); return imports.runAll(c); }

    @GetMapping
    public Page<Map<String, Object>> list(Caller c, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("TRAINING");
        var rows = jdbc.queryForList("""
            select j.id, j.adapter, j.file_name as "fileName", j.status, j.rows_read as "rowsRead", j.rows_loaded as "rowsLoaded", j.rows_rejected as "rowsRejected",
                   j.started_at as "startedAt", substr(j.file_hash,1,16) as hash,
                   (select count(*) from import_diagnostic d where d.job_id = j.id) as diagnostics
            from import_job j order by j.started_at, j.adapter""");
        return Page.of(new ArrayList<>(rows.stream().map(r -> (Map<String, Object>) r).toList()), page, size);
    }

    @GetMapping("/{id}/diagnostics")
    public Page<Map<String, Object>> diagnostics(Caller c, @PathVariable String id, @RequestParam(required = false) String severity,
                                                 @RequestParam(required = false) String code, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        c.require("TRAINING");
        UUID job; try { job = UUID.fromString(id); } catch (Exception e) { throw ApiException.notFound(); }
        Integer n = jdbc.queryForObject("select count(*) from import_job where id = ?", Integer.class, job);
        if (n == null || n == 0) throw ApiException.notFound();
        var rows = jdbc.queryForList("""
            select id, severity, code, field, source_file as "sourceFile", source_row as "sourceRow", message, raw from import_diagnostic
            where job_id = ? and (?::text is null or severity = ?) and (?::text is null or code = ?) order by id""", job, severity, severity, code, code);
        return Page.of(new ArrayList<>(rows.stream().map(r -> (Map<String, Object>) r).toList()), page, size);
    }
}
