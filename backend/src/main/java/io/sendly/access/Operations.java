package io.sendly.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/operations")
@ConditionalOnProperty(name = "sendly.ledger.enabled", havingValue = "true")
class Operations {
    private final JdbcTemplate db;
    private final Reconciler scans;
    private final FinancialWork work;

    Operations(JdbcTemplate db, Reconciler scans, FinancialWork work) {
        this.db = db;
        this.scans = scans;
        this.work = work;
    }

    record Step(
            @NotNull UUID reference,
            @NotNull @Pattern(regexp = "OPEN|REVIEW|APPROVE|REJECT|CLOSE|NOTE") String action,
            @Pattern(regexp = "DUPLICATE|WRONG_RECIPIENT|ISSUANCE_ERROR|OTHER") String reason,
            @NotBlank @Size(max = 500) String note) {}

    record Control(
            @NotNull @Pattern(regexp = "NORMAL|RESTRICTED|READ_ONLY|INVESTIGATE") String mode,
            UUID finding,
            @NotBlank @Size(max = 500) String note) {}

    record Budget(
            @NotNull @Pattern(regexp = "EUR|USD|JPY|KWD") String currency,
            @NotNull @Pattern(regexp = "[1-9][0-9]{0,17}") String gross,
            @NotNull @Pattern(regexp = "[1-9][0-9]{0,17}") String daily,
            @NotNull @Pattern(regexp = "[1-9][0-9]{0,17}") String customer,
            @NotNull @Pattern(regexp = "[1-9][0-9]{0,17}") String issuer,
            @NotBlank @Size(max = 500) String note) {}

    record Outcome(UUID resolution, String state) {}

    @GetMapping
    Map<String, Object> overview() {
        return Map.of(
                "mode",
                db.queryForObject("select mode from financial_gate", String.class),
                "policies",
                db.queryForList(
                        "select"
                            + " currency,version,gross::text,daily::text,customer::text,issuer::text,used,today"
                            + " from usage_report order by currency"),
                "cases",
                db.queryForList("select * from recovery_case order by created_at desc limit 100"),
                "events",
                db.queryForList("select * from case_event order by id desc limit 300"),
                "runs",
                db.queryForList(
                        "select *,extract(epoch from (finished-started))*1000 as duration_ms from"
                            + " reconciliation_run order by started desc limit 50"),
                "findings",
                db.queryForList(
                        "select f.* from finding f join reconciliation_run r on r.id=f.run_id order"
                            + " by r.started desc limit 100"),
                "notes",
                db.queryForList("select * from investigation order by created_at desc limit 100"),
                "controls",
                db.queryForList("select * from control_event order by id desc limit 50"),
                "activity",
                db.queryForList(
                        "select category,count(*) as total from receipt group by category"));
    }

    @PostMapping("/cases")
    UUID step(
            @AuthenticationPrincipal Actor a,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Step s) {
        if ("OPEN".equals(s.action()) && s.reason() == null)
            throw new Problems.Failure(400, "INVALID_REQUEST");
        return work.run(
                "CASE",
                () ->
                        db.queryForObject(
                                "select case_step(?,?,?,?,?,?,?)",
                                UUID.class,
                                a.id(),
                                a.revision(),
                                requestId,
                                s.reference(),
                                s.action(),
                                s.reason(),
                                s.note()));
    }

    @PostMapping("/cases/{id}/execute")
    Outcome execute(
            @AuthenticationPrincipal Actor a,
            @RequestAttribute UUID requestId,
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID key) {
        UUID result =
                work.post(
                        "REVERSAL",
                        requestId,
                        () ->
                                db.queryForObject(
                                        "select execute_recovery(?,?,?,?,?)",
                                        UUID.class,
                                        a.id(),
                                        a.revision(),
                                        requestId,
                                        id,
                                        key));
        return new Outcome(result, result == null ? "BLOCKED" : "EXECUTED");
    }

    @PostMapping("/policy")
    Long policy(
            @AuthenticationPrincipal Actor a,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Budget p) {
        return work.run(
                "POLICY",
                () ->
                        db.queryForObject(
                                "select set_budget(?,?,?,?,?,?,?,?,?)",
                                Long.class,
                                a.id(),
                                a.revision(),
                                requestId,
                                p.currency(),
                                Long.valueOf(p.gross()),
                                Long.valueOf(p.daily()),
                                Long.valueOf(p.customer()),
                                Long.valueOf(p.issuer()),
                                p.note()));
    }

    @PostMapping("/mode")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void mode(
            @AuthenticationPrincipal Actor a,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Control c) {
        if ("INVESTIGATE".equals(c.mode()) && c.finding() == null)
            throw new Problems.Failure(400, "INVALID_REQUEST");
        work.run(
                "CONTROL",
                () ->
                        db.queryForList(
                                "select operational_control(?,?,?,?,?,?)",
                                a.id(),
                                a.revision(),
                                requestId,
                                c.mode(),
                                c.note(),
                                c.finding()));
    }

    @PostMapping("/scan")
    UUID scan(@AuthenticationPrincipal Actor a) {
        return scans.scan(a);
    }
}
