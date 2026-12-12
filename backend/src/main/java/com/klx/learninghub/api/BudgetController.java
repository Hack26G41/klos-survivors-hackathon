package com.klx.learninghub.api;

import com.klx.learninghub.common.*;
import com.klx.learninghub.domain.*;
import com.klx.learninghub.domain.Model.*;
import com.klx.learninghub.security.Caller;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Budget vs spend by business unit and cost centre. Spend = approved requests; forecast = pending requests (committed if all approvals land). */
@RestController
@RequestMapping("/api/v1")
public class BudgetController {
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final DataService data; private final AuditService audit;
    public BudgetController(JdbcTemplate jdbc, TransactionTemplate tx, DataService data, AuditService audit) { this.jdbc = jdbc; this.tx = tx; this.data = data; this.audit = audit; }

    public record Item(String businessUnit, String costCenter, BigDecimal amount) {}
    public record BudgetBody(Integer year, List<Item> items) {}

    private int year(Integer y) { return y == null ? data.get().config.referenceDate().getYear() : y; }

    @GetMapping("/budgets")
    public Map<String, Object> budgets(Caller c, @RequestParam(required = false) Integer year) {
        c.require("TRAINING", "FINANCE");
        int y = year(year);
        List<Map<String, Object>> items = new ArrayList<>();
        for (var r : jdbc.queryForList("select business_unit, cost_center, amount from budget where year = ? order by business_unit, cost_center", y))
            items.add(Map.of("businessUnit", r.get("business_unit"), "costCenter", r.get("cost_center"), "amount", r.get("amount")));
        return Map.of("year", y, "items", items);
    }

    @PutMapping("/budgets")
    public Map<String, Object> save(Caller c, @RequestBody BudgetBody b) {
        c.require("TRAINING");
        if (b == null || b.items() == null || b.items().size() > 500) throw ApiException.invalid("VALIDATION_FAILED", "items are required (max 500)");
        int y = year(b.year());
        if (y < 2000 || y > 2100) throw ApiException.invalid("VALIDATION_FAILED", "year is out of range");
        Map<String, String> f = new LinkedHashMap<>(); Set<String> seen = new HashSet<>(); int i = 0;
        for (Item it : b.items()) {
            String bu = it.businessUnit() == null ? "" : it.businessUnit().strip(), cc = it.costCenter() == null ? "" : it.costCenter().strip();
            if (bu.isEmpty() || bu.length() > 80) f.put("items[" + i + "].businessUnit", "required");
            if (cc.length() > 80) f.put("items[" + i + "].costCenter", "too_long");
            if (it.amount() == null || it.amount().signum() < 0) f.put("items[" + i + "].amount", "must be >= 0");
            if (!seen.add(bu.toLowerCase() + "|" + cc.toLowerCase())) f.put("items[" + i + "]", "duplicate");
            i++;
        }
        if (!f.isEmpty()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Check the budget lines", f);
        Map<String, Object> before = budgets(c, y);
        tx.executeWithoutResult(st -> {
            jdbc.update("delete from budget where year = ?", y);
            for (Item it : b.items()) jdbc.update("insert into budget(year, business_unit, cost_center, amount, updated_by) values (?,?,?,?,?)", y, it.businessUnit().strip(), it.costCenter() == null ? "" : it.costCenter().strip(), it.amount(), c.id());
        });
        Map<String, Object> after = budgets(c, y);
        audit.record(c, "BUDGET_CHANGED", "budget", String.valueOf(y), before, after);
        return after;
    }

    record Acc(BigDecimal budget, BigDecimal spent, BigDecimal forecast) {
        Acc plus(BigDecimal b, BigDecimal s, BigDecimal f) { return new Acc(budget.add(b), spent.add(s), forecast.add(f)); }
    }

    private Map<String, Object> row(String bu, String cc, Acc a) {
        Map<String, Object> m = new LinkedHashMap<>();
        BigDecimal remaining = a.budget.subtract(a.spent).subtract(a.forecast);
        m.put("businessUnit", bu); m.put("costCenter", cc); m.put("budget", a.budget); m.put("spent", a.spent); m.put("forecast", a.forecast); m.put("remaining", a.budget.signum() == 0 ? null : remaining);   // no budget, nothing remains
        m.put("usedPct", a.budget.signum() == 0 ? null : a.spent.add(a.forecast).multiply(BigDecimal.valueOf(100)).divide(a.budget, 1, java.math.RoundingMode.HALF_UP));
        m.put("overBudget", a.budget.signum() > 0 && remaining.signum() < 0);
        m.put("noBudget", a.budget.signum() == 0 && a.spent.add(a.forecast).signum() > 0);
        return m;
    }

    @GetMapping("/finance/budget")
    public Map<String, Object> report(Caller c, @RequestParam(required = false) Integer year) {
        c.require("TRAINING", "FINANCE");
        int y = year(year); Snapshot s = data.get();
        Map<String, Acc> byKey = new TreeMap<>(); Acc zero = new Acc(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        for (var r : jdbc.queryForList("select business_unit, cost_center, amount from budget where year = ?", y))
            byKey.merge(r.get("business_unit") + "\u0000" + r.get("cost_center"), new Acc((BigDecimal) r.get("amount"), BigDecimal.ZERO, BigDecimal.ZERO), (a, n) -> a.plus(n.budget, BigDecimal.ZERO, BigDecimal.ZERO));
        for (Request r : s.requests.values()) {
            if (r.date() == null || r.date().getYear() != y || r.cost() == null || r.cost().signum() == 0) continue;
            boolean approved = "APPROVED".equals(r.state()), pending = "PENDING".equals(r.state());
            if (!approved && !pending) continue;
            Emp e = s.emp(r.employeeId());
            String key = (e == null || e.bu() == null ? "(unknown)" : e.bu()) + "\u0000" + (r.costCenter() == null ? "" : r.costCenter());
            byKey.merge(key, new Acc(BigDecimal.ZERO, approved ? r.cost() : BigDecimal.ZERO, pending ? r.cost() : BigDecimal.ZERO), (a, n) -> a.plus(BigDecimal.ZERO, n.spent, n.forecast));
        }
        List<Map<String, Object>> rows = new ArrayList<>(); Map<String, Acc> perBu = new TreeMap<>(); Acc total = zero;
        for (var en : byKey.entrySet()) {
            String[] k = en.getKey().split("\u0000", -1); Acc a = en.getValue();
            rows.add(row(k[0], k[1], a));
            perBu.merge(k[0], a, (x, y2) -> x.plus(y2.budget, y2.spent, y2.forecast)); total = total.plus(a.budget, a.spent, a.forecast);
        }
        List<Map<String, Object>> bus = new ArrayList<>();
        for (var en : perBu.entrySet()) bus.add(row(en.getKey(), "", en.getValue()));
        return Map.of("year", y, "rows", rows, "businessUnits", bus, "total", row("Total", "", total),
                "definition", "Spent = approved requests of the year; Forecast = requests still pending approval; Remaining = Budget - Spent - Forecast.");
    }

    @GetMapping("/finance/budget/export")
    public ResponseEntity<byte[]> export(Caller c, @RequestParam(required = false) Integer year) {
        c.require("TRAINING", "FINANCE");
        @SuppressWarnings("unchecked") Map<String, Object> r = report(c, year);
        StringBuilder sb = new StringBuilder("﻿Year,BusinessUnit,CostCenter,Budget,Spent,Forecast,Remaining,UsedPct,Status\r\n");
        for (Object o : (List<?>) r.get("rows")) {
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
            String status = Boolean.TRUE.equals(m.get("overBudget")) ? "OVER_BUDGET" : Boolean.TRUE.equals(m.get("noBudget")) ? "NO_BUDGET" : "OK";
            sb.append(String.join(",", AnalyticsController.cell(r.get("year")), AnalyticsController.cell(m.get("businessUnit")), AnalyticsController.cell(m.get("costCenter")), AnalyticsController.cell(m.get("budget")),
                    AnalyticsController.cell(m.get("spent")), AnalyticsController.cell(m.get("forecast")), AnalyticsController.cell(m.get("remaining")), AnalyticsController.cell(m.get("usedPct")), status)).append("\r\n");
        }
        audit.record(c, "EXPORT", "finance_budget", String.valueOf(r.get("year")), null, Map.of("rows", ((List<?>) r.get("rows")).size()));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"budget-" + r.get("year") + ".csv\"").contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }
}
