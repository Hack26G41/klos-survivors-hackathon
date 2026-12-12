package com.klx.learninghub.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Props {
    @Value("${klx.data-dir}") public String dataDir;
    @Value("${klx.autoload}") public boolean autoload;
    @Value("${klx.security.jwt-secret}") public String jwtSecret;
    @Value("${klx.security.issuer}") public String issuer;
    @Value("${klx.security.audience}") public String audience;
    @Value("${klx.security.access-ttl-minutes}") public int accessTtlMinutes;
    @Value("${klx.security.refresh-ttl-hours}") public int refreshTtlHours;
    @Value("${klx.security.cookie-secure}") public boolean cookieSecure;
    @Value("${klx.security.allowed-origins}") public String allowedOrigins;
    @Value("${klx.demo.enabled}") public boolean demoEnabled;
    @Value("${klx.demo.password}") public String demoPassword;
    @Value("${klx.demo.employee}") public String demoEmployee;
    @Value("${klx.demo.manager}") public String demoManager;
    @Value("${klx.demo.training}") public String demoTraining;
    @Value("${klx.demo.finance}") public String demoFinance;
    @Value("${klx.ai.enabled}") public boolean aiEnabled;
    @Value("${klx.ai.timeout-seconds}") public int aiTimeout;
    @Value("${klx.notify.teams-webhook:}") public String teamsWebhook;
    @Value("${klx.notify.mail-from:learning-hub@example.invalid}") public String mailFrom;
    @Value("${klx.notify.mail-enabled:false}") public boolean mailEnabled;
    @Value("${klx.jobs.enabled:true}") public boolean jobsEnabled;
}
