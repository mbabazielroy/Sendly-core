package io.sendly;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FoundationTest {
    @Autowired MockMvc http;
    @Autowired JdbcTemplate db;

    private static final String INSERT = "INSERT INTO wallet(owner_id, currency_code) VALUES (?, ?)";

    @Test
    void catalogReportsOrderedCurrencyPrecision() throws Exception {
        http.perform(get("/api/v1/currencies"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].code").value(org.hamcrest.Matchers.contains("EUR", "JPY", "KWD", "USD")))
            .andExpect(jsonPath("$[*].minorDigits").value(org.hamcrest.Matchers.contains(2, 0, 3, 2)));
    }

    @Test
    void walletIsUniquePerOwnerAndCurrency() {
        UUID owner = UUID.randomUUID();
        db.update(INSERT, owner, "EUR");
        db.update(INSERT, owner, "JPY");
        assertThrows(DuplicateKeyException.class, () -> db.update(INSERT, owner, "EUR"));
    }

    @Test
    void unsupportedCurrencyIsRejected() {
        var error = assertThrows(DataIntegrityViolationException.class,
            () -> db.update(INSERT, UUID.randomUUID(), "XYZ"));
        org.assertj.core.api.Assertions.assertThat(error.getMostSpecificCause().getMessage())
            .contains("wallet_currency_code_fkey");
    }
}
