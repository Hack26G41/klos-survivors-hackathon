package com.klx.learninghub.importer;

import com.klx.learninghub.common.Props;
import com.klx.learninghub.domain.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Paths;

/** First load initializes the baseline without retrospective notifications; a restart replays idempotently. */
@Component
public class StartupRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(StartupRunner.class);
    private final ImportService imports; private final Props props; private final PasswordEncoder enc; private final NotificationService notifications;

    public StartupRunner(ImportService imports, Props props, PasswordEncoder enc, NotificationService notifications) {
        this.imports = imports; this.props = props; this.enc = enc; this.notifications = notifications;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (props.autoload && Files.isDirectory(Paths.get(props.dataDir))) {
            var res = imports.runAll(null);
            res.forEach(r -> log.info("import {}", r));
        } else log.info("Autoload disabled or data dir missing ({}); use POST /api/v1/imports", props.dataDir);
        imports.seedDemoUsers(enc);
        notifications.initializeBaseline();
    }
}
