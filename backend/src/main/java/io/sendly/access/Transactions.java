package io.sendly.access;

import io.sendly.ledger.Money;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import tools.jackson.databind.JsonNode;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "sendly.ledger.enabled", havingValue = "true")
class Transactions {
    private final Ledger ledger;

    Transactions(Ledger ledger) {
        this.ledger = ledger;
    }

    record Command(
            UUID source,
            @NotNull UUID destination,
            @NotNull @Pattern(regexp = "EUR|USD|KWD|JPY") String currency,
            @NotNull JsonNode amountMinor) {
        Money amount() {
            if (!amountMinor.isString() || !amountMinor.asString().matches("[1-9][0-9]{0,9}"))
                throw new Problems.Failure(400, "INVALID_AMOUNT");
            return new Money(Money.Unit.valueOf(currency), Long.parseLong(amountMinor.asString()));
        }
    }

    @PostMapping("/admin/funding")
    Ledger.Receipt fund(
            @AuthenticationPrincipal Actor actor,
            @RequestHeader("Idempotency-Key") UUID key,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Command command) {
        return submit(actor, Ledger.Operation.FUND, key, requestId, command);
    }

    @PostMapping("/transfers")
    Ledger.Receipt transfer(
            @AuthenticationPrincipal Actor actor,
            @RequestHeader("Idempotency-Key") UUID key,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Command command) {
        return submit(actor, Ledger.Operation.TRANSFER, key, requestId, command);
    }

    private Ledger.Receipt submit(
            Actor actor, Ledger.Operation kind, UUID key, UUID request, Command command) {
        UUID id =
                ledger.post(
                        actor,
                        kind,
                        key,
                        request,
                        command.source(),
                        command.destination(),
                        command.amount());
        return ledger.detail(actor, id);
    }

    @GetMapping("/transactions")
    List<Ledger.Receipt> history(
            @AuthenticationPrincipal Actor actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ledger.history(actor, null, page, size);
    }

    @GetMapping("/transactions/{id}")
    Ledger.Receipt detail(@AuthenticationPrincipal Actor actor, @PathVariable UUID id) {
        return ledger.detail(actor, id);
    }

    @GetMapping("/instructions")
    List<Map<String, Object>> instructions(
            @AuthenticationPrincipal Actor a,
            @RequestParam(required = false) UUID before,
            @RequestParam(defaultValue = "false") boolean pending) {
        return ledger.instructions(a, before, pending);
    }
}
