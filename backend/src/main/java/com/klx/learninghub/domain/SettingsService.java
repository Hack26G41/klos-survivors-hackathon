package com.klx.learninghub.domain;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

/** Small key/value settings (SLA days, IFCAM schedule). Configuration revisions stay in business_configuration. */
@Service
public class SettingsService {
    private final JdbcTemplate jdbc;
    public SettingsService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public String get(String key, String dflt) {
        List<String> v = jdbc.queryForList("select value from app_setting where key = ?", String.class, key);
        return v.isEmpty() ? dflt : v.get(0);
    }
    public int getInt(String key, int dflt) {
        try { return Integer.parseInt(get(key, String.valueOf(dflt)).strip()); } catch (NumberFormatException e) { return dflt; }
    }
    public void put(String key, String value, String by) {
        jdbc.update("insert into app_setting(key, value, updated_by) values (?,?,?) on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = excluded.updated_by", key, value, by);
    }
    public void delete(String key) { jdbc.update("delete from app_setting where key = ?", key); }
}
