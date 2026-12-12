package io.sendly.catalog;

import java.util.List;

interface CurrencyCatalog {
    record Currency(String code, int minorDigits) {}
    List<Currency> list();
}
