package io.sendly.access;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthorityTest {
    @Autowired JdbcTemplate db;
    @Autowired Wallets wallets;
    @Autowired Identity identity;

    @Test
    void staleAdministratorCannotActAfterFilterCheck() {
        var email = UUID.randomUUID() + "@example.test";
        var id =
                db.queryForObject(
                        "insert into member(email,password_hash,role,revision) values"
                            + " (?,?,'ADMIN',1) returning id",
                        UUID.class,
                        email,
                        new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(12)
                                .encode(UUID.randomUUID().toString()));
        var stale = new Actor(id, email, "ADMIN", 0);
        assertThatThrownBy(() -> wallets.status(stale, UUID.randomUUID(), "SUSPENDED"))
                .hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> identity.status(stale, UUID.randomUUID(), "DISABLED"))
                .hasMessage("FORBIDDEN");
    }
}
