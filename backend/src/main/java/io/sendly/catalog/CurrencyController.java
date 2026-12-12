package io.sendly.catalog;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CurrencyController {
    private final CurrencyCatalog catalog;

    CurrencyController(CurrencyCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/v1/currencies")
    List<CurrencyCatalog.Currency> currencies() {
        return catalog.list();
    }
}
