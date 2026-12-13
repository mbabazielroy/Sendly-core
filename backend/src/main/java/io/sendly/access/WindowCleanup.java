package io.sendly.access;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
class WindowCleanup {
    private final JdbcTemplate db;

    WindowCleanup(JdbcTemplate db) {
        this.db = db;
    }

    @Scheduled(fixedDelayString = "PT10M")
    void purge() {
        db.update("delete from auth_window where started < now() - interval '1 hour'");
    }
}
