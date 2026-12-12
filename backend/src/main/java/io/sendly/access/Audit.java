package io.sendly.access;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
record Audit(JdbcTemplate db, HttpServletRequest request) {
    void log(String action, UUID actor, UUID target) {
        db.update("insert into security_event(request_id,action,actor,target) values (?,?,?,?)",
            request.getAttribute("requestId"), action, actor, target);
    }
}
