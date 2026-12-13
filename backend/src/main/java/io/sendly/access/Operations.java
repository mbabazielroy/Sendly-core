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
            @NotNull @Pattern(regexp = "OPEN|REVIEW|APPROVE|REJECT|CLOSE|NOTE|WITHDRAW|REASSIGN")
                    String action,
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
    UUID policy(
            @AuthenticationPrincipal Actor a,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Budget p) {
        return work.run(
                "POLICY",
                () ->
                        db.queryForObject(
                                "select propose(?,?,?,'BUDGET',?,null,?,ARRAY[?,?,?,?]::bigint[])",
                                UUID.class,
                                a.id(),
                                a.revision(),
                                requestId,
                                p.note(),
                                p.currency(),
                                Long.valueOf(p.gross()),
                                Long.valueOf(p.daily()),
                                Long.valueOf(p.customer()),
                                Long.valueOf(p.issuer())));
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
                                "select propose(?,?,?,?,?,?,null,null)",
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

    record Decision(
            @NotNull UUID reference,
            @NotNull
                    @Pattern(
                            regexp =
                                    "APPROVE|WITHDRAW|CLAIM|NOTE|RELEASE|CONSUME|CONFIRMED|FALSE_POSITIVE")
                    String action,
            @NotBlank @Size(max = 500) String note) {}

    @GetMapping("/queue")
    Map<String, Object> queue(
            @AuthenticationPrincipal Actor actor, @RequestParam(required = false) UUID before) {
        requireScope(actor, "RISK");
        return Map.of(
                "alerts",
                db.queryForList(
                        """
select id,actor,kind,source,destination,currency,amount::text,evaluated,expires,policy,features::text,
array_to_string(rules,', ') reasons,outcome,investigator,state,journal_id from risk_status
where outcome<>'ALLOW' and (?::uuid is null or (evaluated,id)<(select evaluated,id from risk_status where id=? and outcome<>'ALLOW'))
order by evaluated desc,id desc limit 100
""",
                        before,
                        before),
                "events",
                db.queryForList("select * from risk_event order by id desc limit 300"));
    }

    private void requireScope(Actor actor, String scope) {
        if (!Boolean.TRUE.equals(
                db.queryForObject(
                        "select exists(select from member where id=? and revision=? and"
                                + " ?=any(scopes) and status='ACTIVE' and role='ADMIN')",
                        Boolean.class,
                        actor.id(),
                        actor.revision(),
                        scope))) throw new Problems.Failure(403, "FORBIDDEN");
    }

    @GetMapping("/proposals")
    List<Map<String, Object>> proposals(@AuthenticationPrincipal Actor actor) {
        requireScope(actor, "CONTROL");
        return db.queryForList(
                """
select id,maker,desired,currency,array_to_string(limits,' / ') bounds,reason,expires
from proposal where expires>clock_timestamp() and not exists(select from proposal_result where proposal_id=id)
order by opened desc limit 100
""");
    }

    @PostMapping("/proposals")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void decide(
            @AuthenticationPrincipal Actor a,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Decision d) {
        work.run(
                "CONTROL",
                () ->
                        db.queryForList(
                                "select decide_proposal(?,?,?,?,?,?)",
                                a.id(),
                                a.revision(),
                                requestId,
                                d.reference(),
                                d.action(),
                                d.note()));
    }

    @PostMapping("/queue")
    Outcome review(
            @AuthenticationPrincipal Actor a,
            @RequestAttribute UUID requestId,
            @Valid @RequestBody Decision d) {
        java.util.function.Supplier<UUID> apply =
                () ->
                        db.queryForObject(
                                "select review_risk(?,?,?,?,?,?)",
                                UUID.class,
                                a.id(),
                                a.revision(),
                                requestId,
                                d.reference(),
                                d.action(),
                                d.note());
        UUID result =
                d.action().equals("CONSUME")
                        ? work.post("CONSUME", requestId, apply)
                        : work.run("REVIEW", apply);
        return new Outcome(result, d.action());
    }
}
