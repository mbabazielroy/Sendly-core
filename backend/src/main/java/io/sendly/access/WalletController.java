package io.sendly.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
class WalletController {
    private final Wallets wallets;

    WalletController(Wallets wallets) {
        this.wallets = wallets;
    }

    record Create(@NotNull @Pattern(regexp = "[A-Z]{3}") String currency) {}

    record Status(@NotNull @Pattern(regexp = "ACTIVE|SUSPENDED") String status) {}

    @PostMapping("/wallets")
    @ResponseStatus(HttpStatus.CREATED)
    Wallets.Wallet create(@AuthenticationPrincipal Actor actor, @Valid @RequestBody Create body) {
        return wallets.create(actor, body.currency());
    }

    @GetMapping("/wallets")
    List<Wallets.Wallet> list(
            @AuthenticationPrincipal Actor actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return wallets.list(actor, page, size);
    }

    @GetMapping("/wallets/{id}")
    Wallets.Wallet get(@AuthenticationPrincipal Actor actor, @PathVariable UUID id) {
        return wallets.get(actor, id);
    }

    @PutMapping("/admin/wallets/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID id,
            @Valid @RequestBody Status body) {
        wallets.status(actor, id, body.status());
    }
}
