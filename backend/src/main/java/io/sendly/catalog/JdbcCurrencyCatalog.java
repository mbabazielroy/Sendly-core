package io.sendly.catalog;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCurrencyCatalog implements CurrencyCatalog {
    private final JdbcClient db;

    JdbcCurrencyCatalog(JdbcClient db) {
        this.db = db;
    }

    public List<Currency> list() {
        return db.sql("SELECT code, minor_digits FROM currency ORDER BY code")
                .query((row, index) -> new Currency(row.getString(1), row.getInt(2)))
                .list();
    }
}
