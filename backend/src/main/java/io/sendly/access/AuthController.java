package io.sendly.access;

import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
class AuthController {
    private final Identity identity;
    private final Audit audit;
    private final HttpSessionSecurityContextRepository sessions;

    AuthController(Identity identity, Audit audit, HttpSessionSecurityContextRepository sessions) {
        this.identity = identity;
        this.audit = audit;
        this.sessions = sessions;
    }

    record Credentials(
            @NotBlank @Email @Size(max = 254) @Pattern(regexp = "[!-~]+@[!-~]+\\.[!-~]+")
                    String email,
            @NotNull @Size(max = 72) String password) {
        @Override
        public String toString() {
            return "Credentials[redacted]";
        }

        Credentials {
            if (email != null) email = email.strip().toLowerCase(Locale.ROOT);
        }
    }

    record Change(
            @NotNull @Size(max = 72) String currentPassword,
            @NotNull @Size(max = 72) String newPassword) {
        @Override
        public String toString() {
            return "Change[redacted]";
        }
    }

    record Status(@NotNull @Pattern(regexp = "ACTIVE|DISABLED") String status) {}

    record Profile(UUID id, String email, String role) {}

    @GetMapping("/auth/csrf")
    Map<String, String> csrf(CsrfToken csrf) {
        return Map.of("token", csrf.getToken());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void register(@Valid @RequestBody Credentials body) {
        identity.register(body.email(), body.password());
    }

    @PostMapping("/auth/login")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void login(
            @Valid @RequestBody Credentials body, HttpServletRequest req, HttpServletResponse res) {
        Actor actor = identity.authenticate(body.email(), body.password());
        audit.log("LOGIN_SUCCESS", actor.id(), null);
        req.getSession().invalidate();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        actor, null, List.of(new SimpleGrantedAuthority("ROLE_" + actor.role()))));
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context, req, res);
        req.getSession().setAttribute("signedAt", java.time.Instant.now());
    }

    @GetMapping("/me")
    Profile me(@AuthenticationPrincipal Actor actor) {
        return new Profile(actor.id(), actor.email(), actor.role());
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Actor actor, HttpServletRequest req) {
        revoke(req);
        audit.log("LOGOUT", actor.id(), null);
    }

    @PostMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(
            @AuthenticationPrincipal Actor actor,
            @Valid @RequestBody Change body,
            HttpServletRequest req) {
        identity.change(actor, body.currentPassword(), body.newPassword());
        revoke(req);
    }

    private void revoke(HttpServletRequest req) {
        SecurityContextHolder.clearContext();
        req.getSession().invalidate();
    }

    @PutMapping("/admin/accounts/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID id,
            @Valid @RequestBody Status body) {
        identity.status(actor, id, body.status());
    }
}
