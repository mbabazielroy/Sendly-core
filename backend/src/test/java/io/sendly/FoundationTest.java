package io.sendly;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@SpringBootTest
@org.springframework.test.context.ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class FoundationTest {
    @Autowired MockMvc http;
    @Autowired JdbcTemplate db;

    private static final String INSERT =
            "INSERT INTO wallet(owner_id, currency_code) VALUES (?, ?)";

    private UUID owner() {
        return db.queryForObject(
                "INSERT INTO member(email,password_hash) VALUES (?,?) RETURNING id",
                UUID.class,
                UUID.randomUUID() + "@example.test",
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(12)
                        .encode(UUID.randomUUID().toString()));
    }

    @Test
    void catalogReportsOrderedCurrencyPrecision() throws Exception {
        http.perform(get("/api/v1/currencies"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[*].code")
                                .value(org.hamcrest.Matchers.contains("EUR", "JPY", "KWD", "USD")))
                .andExpect(
                        jsonPath("$[*].minorDigits")
                                .value(org.hamcrest.Matchers.contains(2, 0, 3, 2)));
    }

    @Test
    void walletIsUniquePerOwnerAndCurrency() {
        UUID owner = owner();
        db.update(INSERT, owner, "EUR");
        db.update(INSERT, owner, "JPY");
        assertThrows(DuplicateKeyException.class, () -> db.update(INSERT, owner, "EUR"));
    }

    @Test
    void unsupportedCurrencyIsRejected() {
        var error =
                assertThrows(
                        DataIntegrityViolationException.class,
                        () -> db.update(INSERT, owner(), "XYZ"));
        org.assertj.core.api.Assertions.assertThat(error.getMostSpecificCause().getMessage())
                .contains("wallet_currency_code_fkey");
    }
}
