package io.sendly.access;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.*;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Configuration
class SecurityConfig {
    @Bean
    BCryptPasswordEncoder encoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    HttpSessionSecurityContextRepository sessions() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain chain(
            HttpSecurity http,
            Audit audit,
            JdbcTemplate db,
            HttpSessionSecurityContextRepository sessions)
            throws Exception {
        return http.securityContext(c -> c.securityContextRepository(sessions))
                .requestCache(c -> c.disable())
                .logout(c -> c.disable())
                .headers(
                        h ->
                                h.contentSecurityPolicy(
                                        c ->
                                                c.policyDirectives(
                                                        "default-src 'self'; object-src 'none';"
                                                            + " base-uri 'none'; frame-ancestors"
                                                            + " 'none'; form-action 'self'")))
                .addFilterBefore(new Guard(audit, db), CsrfFilter.class)
                .authorizeHttpRequests(
                        a ->
                                a.requestMatchers(
                                                "/",
                                                "/index.html",
                                                "/assets/**",
                                                "/actuator/health",
                                                "/api/v1/currencies",
                                                "/api/v1/auth/csrf",
                                                "/api/v1/auth/register",
                                                "/api/v1/auth/login")
                                        .permitAll()
                                        .requestMatchers(
                                                "/api/v1/admin/**",
                                                "/actuator/metrics",
                                                "/actuator/metrics/**")
                                        .hasRole("ADMIN")
                                        .requestMatchers(
                                                "/api/v1/me",
                                                "/api/v1/instructions",
                                                "/api/v1/transfers",
                                                "/api/v1/transactions",
                                                "/api/v1/transactions/**",
                                                "/api/v1/me/password",
                                                "/api/v1/auth/logout",
                                                "/api/v1/wallets",
                                                "/api/v1/wallets/**")
                                        .hasAnyRole("USER", "ADMIN")
                                        .anyRequest()
                                        .denyAll())
                .exceptionHandling(
                        c ->
                                c.authenticationEntryPoint(
                                                (req, res, e) -> {
                                                    audit.log("UNAUTHENTICATED", null, null);
                                                    Problems.reject(req, res, 401, "AUTH_REQUIRED");
                                                })
                                        .accessDeniedHandler(
                                                (req, res, e) -> {
                                                    audit.log("FORBIDDEN", actorId(), null);
                                                    Problems.reject(req, res, 403, "FORBIDDEN");
                                                }))
                .build();
    }

    private static UUID actorId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Actor actor ? actor.id() : null;
    }

    static class Guard extends OncePerRequestFilter {
        private static final OrRequestMatcher LIMITED =
                new OrRequestMatcher(
                        PathPatternRequestMatcher.pathPattern("/api/v1/auth/login"),
                        PathPatternRequestMatcher.pathPattern("/api/v1/auth/register"),
                        PathPatternRequestMatcher.pathPattern("/api/v1/me/password"));

        private boolean fresh(HttpSession session) {
            return session != null
                    && session.getAttribute("signedAt") instanceof java.time.Instant at
                    && at.plusSeconds(8 * 3600).isAfter(java.time.Instant.now());
        }

        private final Audit audit;
        private final JdbcTemplate db;

        Guard(Audit audit, JdbcTemplate db) {
            this.audit = audit;
            this.db = db;
        }

        @Override
        protected void doFilterInternal(
                HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                throws IOException, ServletException {
            UUID id = UUID.randomUUID();
            req.setAttribute("requestId", id);
            res.setHeader("X-Request-Id", id.toString());
            if (java.util.Set.of("POST", "PUT", "PATCH").contains(req.getMethod())
                    && (req.getContentLengthLong() > 8192
                            || req.getHeader("Transfer-Encoding") != null)) {
                Problems.reject(req, res, 413, "REQUEST_TOO_LARGE");
                return;
            }
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null
                    && auth.getPrincipal() instanceof Actor actor
                    && (!fresh(req.getSession(false))
                            || !db.queryForObject(
                                    """
select exists(select from member where id=? and role=? and revision=? and status='ACTIVE')
""",
                                    Boolean.class,
                                    actor.id(),
                                    actor.role(),
                                    actor.revision()))) {
                req.getSession().invalidate();
                SecurityContextHolder.clearContext();
                audit.log("SESSION_REVOKED", actor.id(), null);
                Problems.reject(req, res, 401, "AUTH_REQUIRED");
                return;
            }
            if ("POST".equals(req.getMethod()) && LIMITED.matches(req)) {
                int attempts =
                        db.queryForObject(
                                """
                                insert into auth_window values (?::inet, now(), 1)
                                on conflict(source) do update set
                                attempts=case when auth_window.started <= now()-interval '1 minute'
                                    then 1 else auth_window.attempts+1 end,
                                started=case when auth_window.started <= now()-interval '1 minute'
                                    then now() else auth_window.started end returning attempts
                                """,
                                Integer.class,
                                req.getRemoteAddr());
                if (attempts > 20) {
                    audit.log("THROTTLED", actorId(), null);
                    res.setHeader("Retry-After", "60");
                    Problems.reject(req, res, 429, "RATE_LIMITED");
                    return;
                }
            }
            chain.doFilter(req, res);
        }
    }
}
