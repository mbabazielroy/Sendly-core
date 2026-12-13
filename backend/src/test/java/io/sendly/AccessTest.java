package io.sendly;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@SpringBootTest
@org.springframework.test.context.ActiveProfiles("test")
@AutoConfigureMockMvc(
        printOnlyOnFailure = false,
        print = org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class AccessTest {
    @Autowired MockMvc http;
    @Autowired JdbcTemplate db;
    @Autowired BCryptPasswordEncoder encoder;
    static final String API = "/api/v1", AUTH = API + "/auth/", W = API + "/wallets";
    final String email = UUID.randomUUID() + "@example.test";
    final String password = UUID.randomUUID().toString();

    @BeforeEach
    @AfterEach
    void resetTestSource() {
        db.update("delete from auth_window where source='192.0.2.10'");
    }

    String credentials(String name, String secret) {
        return "{\"email\":\"" + name + "\",\"password\":\"" + secret + "\"}";
    }

    ResultActions send(MockHttpSession session, MockHttpServletRequestBuilder req, String body)
            throws Exception {
        var result = http.perform(get(AUTH + "csrf").session(session)).andReturn();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.token");
        return http.perform(
                        req.session(session)
                                .contentType("application/json")
                                .content(body)
                                .with(
                                        r -> {
                                            r.setRemoteAddr("192.0.2.10");
                                            return r;
                                        })
                                .header("X-CSRF-TOKEN", token))
                .andExpect(header().exists("X-Request-Id"));
    }

    void register(String name) throws Exception {
        send(new MockHttpSession(), post(AUTH + "register"), credentials(name, password))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
    }

    MockHttpSession login(String name) throws Exception {
        var pre = new MockHttpSession();
        var session =
                (MockHttpSession)
                        send(pre, post(AUTH + "login"), credentials(name, password))
                                .andExpect(status().isNoContent())
                                .andReturn()
                                .getRequest()
                                .getSession(false);
        assertThat(pre.isInvalid()).isTrue();
        return session;
    }

    String create(MockHttpSession s) throws Exception {
        var response =
                send(s, post(W), "{\"currency\":\"USD\"}")
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.balanceMinor").value("0"))
                        .andReturn()
                        .getResponse();
        return JsonPath.read(response.getContentAsString(), "$.id");
    }

    @Test
    void normalizesHashesAndHidesDuplicates() throws Exception {
        register(" " + email.toUpperCase(Locale.ROOT) + " ");
        register(email);
        var hash =
                db.queryForObject(
                        "select password_hash from member where email=?", String.class, email);
        assertThat(hash).startsWith("$2a$12$");
        assertThat(encoder.matches(password, hash)).isTrue();
        http.perform(get(API + "/me").session(login(email)))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void rejectsMalformedOrOverlongCredentialsAndRoleInjection() throws Exception {
        for (String body :
                List.of(
                        credentials("bad", password),
                        credentials(email, "short"),
                        credentials(email, "é".repeat(40)),
                        credentials(email, password).replace("}", ",\"role\":\"ADMIN\"}"))) {
            send(new MockHttpSession(), post(AUTH + "register"), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.requestId").exists());
        }
    }

    @Test
    void csrfOriginAndAuthenticationRequired() throws Exception {
        http.perform(post(AUTH + "login").content("x".repeat(8193)))
                .andExpect(status().isPayloadTooLarge());
        http.perform(get(W)).andExpect(status().isUnauthorized());
        http.perform(post(AUTH + "register")).andExpect(status().isForbidden());
        http.perform(get(AUTH + "csrf").header("Origin", "https://example.test"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void rejectsBadCredentialsAndThrottles() throws Exception {
        register(email);
        for (String name : List.of(email, "unknown@example.test")) {
            send(new MockHttpSession(), post(AUTH + "login"), credentials(name, "incorrect"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        db.update("update auth_window set attempts=20 where source='192.0.2.10'");
        send(new MockHttpSession(), post(AUTH + "login"), credentials(email, password))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void passwordChangeRevokesOtherSessions() throws Exception {
        register(email);
        var s = login(email);
        var other = login(email);
        String next = UUID.randomUUID().toString();
        String request =
                "{\"currentPassword\":\"" + password + "\",\"newPassword\":\"" + next + "\"}";
        send(s, post(API + "/me/password"), request.replace(password, "wrong"))
                .andExpect(status().isForbidden());
        send(s, post(API + "/me/password"), request).andExpect(status().isNoContent());
        assertThat(s.isInvalid()).isTrue();
        http.perform(get(W).session(other)).andExpect(status().isUnauthorized());
        send(new MockHttpSession(), post(AUTH + "login"), credentials(email, password))
                .andExpect(status().isUnauthorized());
        send(new MockHttpSession(), post(AUTH + "login"), credentials(email, next))
                .andExpect(status().isNoContent());
    }

    @Test
    void expiresAndLogsOut() throws Exception {
        register(email);
        var s = login(email);
        s.setAttribute("signedAt", Instant.now().minusSeconds(28801));
        http.perform(get(W).session(s)).andExpect(status().isUnauthorized());
        var current = login(email);
        send(current, post(AUTH + "logout"), "").andExpect(status().isNoContent());
        assertThat(current.isInvalid()).isTrue();
    }

    @Test
    void ownershipPaginationAndValidation() throws Exception {
        register(email);
        var s = login(email);
        String id = create(s);
        send(s, post(W), "{\"currency\":\"JPY\"}").andExpect(status().isCreated());
        send(s, post(W), "{\"currency\":\"USD\"}").andExpect(status().isConflict());
        send(s, post(W), "{\"currency\":\"XYZ\"}").andExpect(status().isBadRequest());
        send(s, post(W), "{\"currency\":\"EUR\",\"balanceMinor\":\"999\"}")
                .andExpect(status().isBadRequest());
        http.perform(get(W + "?size=1&page=1").session(s))
                .andExpect(jsonPath("$[0].currency").value("JPY"));
        http.perform(get(W + "?size=51").session(s)).andExpect(status().isBadRequest());
        var another = "other" + email;
        register(another);
        var second = login(another);
        http.perform(get(W + "/" + id).session(second)).andExpect(status().isNotFound());
        http.perform(get(W).session(second)).andExpect(content().json("[]"));
        send(second, put(API + "/admin/wallets/" + id + "/status"), "{\"status\":\"SUSPENDED\"}")
                .andExpect(status().isForbidden());
        assertThat(
                        db.queryForObject(
                                "select count(*) from security_event where target=? and"
                                        + " action='WALLET_ACCESS_DENIED'",
                                Integer.class,
                                UUID.fromString(id)))
                .isEqualTo(1);
    }

    @Test
    void adminSuspensionAndDisableInvalidateAccess() throws Exception {
        register(email);
        var user = login(email);
        String wallet = create(user);
        var adminEmail = "admin" + email;
        register(adminEmail);
        db.update("update member set role='ADMIN', scopes='{ISSUE,CONTROL,RECOVERY,RISK}' where email=?", adminEmail);
        var admin = login(adminEmail);
        String path = API + "/admin/wallets/" + wallet + "/status";
        send(admin, put(path), "{\"status\":\"SUSPENDED\"}").andExpect(status().isNoContent());
        http.perform(get(W + "/" + wallet).session(user))
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        send(admin, put(path), "{\"status\":\"SUSPENDED\"}").andExpect(status().isConflict());
        send(admin, put(path), "{\"status\":\"ACTIVE\"}").andExpect(status().isNoContent());
        var id = db.queryForObject("select id from member where email=?", UUID.class, email);
        var account = API + "/admin/accounts/" + id + "/status";
        send(user, put(account), "{\"status\":\"DISABLED\"}").andExpect(status().isForbidden());
        send(admin, put(account), "{\"status\":\"DISABLED\"}").andExpect(status().isNoContent());
        http.perform(get(W).session(user)).andExpect(status().isUnauthorized());
        send(new MockHttpSession(), post(AUTH + "login"), credentials(email, password))
                .andExpect(status().isUnauthorized());
        send(admin, put(account), "{\"status\":\"ACTIVE\"}").andExpect(status().isNoContent());
        login(email);
    }

    @Test
    void rejectsUnknownOwnersAndInvalidStatesInPostgres() throws Exception {
        assertThatThrownBy(
                        () ->
                                db.update(
                                        "insert into wallet(owner_id,currency_code) values"
                                                + " (gen_random_uuid(), 'USD')"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasMessageContaining("wallet_owner_id_fkey");
        register(email);
        var id = UUID.fromString(create(login(email)));
        assertThatThrownBy(() -> db.update("update wallet set status='FREE' where id=?", id))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> db.update("update member set role='ROOT' where email=?", email))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void failedLoginHasCorrelatedAuditWithoutActor() throws Exception {
        var response =
                send(new MockHttpSession(), post(AUTH + "login"), credentials(email, password))
                        .andExpect(status().isUnauthorized())
                        .andReturn()
                        .getResponse();
        var requestId = response.getHeader("X-Request-Id");
        assertThat((String) JsonPath.read(response.getContentAsString(), "$.requestId"))
                .isEqualTo(requestId);
        assertThat(
                        db.queryForObject(
                                "select action from security_event where request_id=? and actor is"
                                        + " null and target is null",
                                String.class,
                                UUID.fromString(requestId)))
                .isEqualTo("LOGIN_FAILED");
    }

    @Test
    void concurrentInsertsHaveExactlyOneWinner() throws Exception {
        register(email);
        var a = login(email);
        var b = login(email);
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = new ArrayList<Future<Integer>>();
            for (var session : List.of(a, b))
                results.add(
                        pool.submit(
                                () -> {
                                    gate.await(5, TimeUnit.SECONDS);
                                    return send(session, post(W), "{\"currency\":\"USD\"}")
                                            .andReturn()
                                            .getResponse()
                                            .getStatus();
                                }));
            assertThat(List.of(results.get(0).get(), results.get(1).get()))
                    .containsExactlyInAnyOrder(201, 409);
            assertThat(
                            db.queryForObject(
                                    "select count(*) from wallet w join member m on m.id=w.owner_id"
                                            + " where email=?",
                                    Integer.class,
                                    email))
                    .isEqualTo(1);
        }
    }

    @Test
    void financialEndpointsAreScopedAndReplaySafe() throws Exception {
        register(email);
        String be = "b" + email, ce = "c" + email, ae = "admin" + email;
        register(be);
        register(ce);
        register(ae);
        db.update("update member set role='ADMIN', scopes='{ISSUE,CONTROL,RECOVERY,RISK}' where email=?", ae);
        var user = login(email);
        var second = login(be);
        var outsider = login(ce);
        var admin = login(ae);
        var x = create(user);
        var y = create(second);
        var key = UUID.randomUUID().toString();
        var header = "Idempotency-Key";
        var funding = API + "/admin/funding";
        var transfer = API + "/transfers";
        var history = API + "/transactions";
        var credit =
                "{\"destination\":\"" + x + "\",\"currency\":\"USD\",\"amountMinor\":\"1200\"}";
        send(user, post(funding).header(header, key), credit).andExpect(status().isForbidden());
        http.perform(
                        post(funding)
                                .session(admin)
                                .header(header, key)
                                .contentType("application/json")
                                .content(credit))
                .andExpect(status().isForbidden());
        send(admin, post(funding).header(header, key), credit).andExpect(status().isOk());
        var body = credit.replace(x, y).replace("{", "{\"source\":\"" + x + "\",");
        send(user, post(transfer), body).andExpect(status().isBadRequest());
        send(outsider, post(transfer).header(header, key), body).andExpect(status().isNotFound());
        for (String invalid :
                List.of(
                        body.replace("\"1200\"", "1200"),
                        body.replace("}", ",\"actor\":\"x\"}"),
                        body.replace("1200", "00")))
            send(user, post(transfer).header(header, key), invalid)
                    .andExpect(status().isBadRequest());
        String first =
                send(user, post(transfer).header(header, key), body)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.amountMinor").value("1200"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String id = JsonPath.read(first, "$.id");
        send(user, post(transfer).header(header, key), body).andExpect(content().json(first));
        send(user, post(transfer).header(header, key), body.replace("1200", "1"))
                .andExpect(status().isConflict());
        http.perform(get(history + "/" + id).session(second)).andExpect(status().isOk());
        http.perform(get(history + "/" + id).session(outsider)).andExpect(status().isNotFound());
        http.perform(get(history).session(outsider)).andExpect(content().json("[]"));
        http.perform(get(history + "?size=1").session(user))
                .andExpect(jsonPath("$.length()").value(1));
        http.perform(get(W + "/" + y).session(second))
                .andExpect(jsonPath("$.balanceMinor").value("1200"));
        http.perform(get(W + "/" + x).session(user))
                .andExpect(jsonPath("$.balanceMinor").value("0"));
    }

    @Test
    void operationsAndMetricsArePrivate() throws Exception {
        register(email);
        var user = login(email);
        String ops = API + "/admin/operations";
        http.perform(get(ops).session(user)).andExpect(status().isForbidden());
        http.perform(get("/actuator/metrics").session(user)).andExpect(status().isForbidden());
        send(user, post(ops + "/scan"), "{}").andExpect(status().isForbidden());
        send(user, post(ops + "/cases"), "{}").andExpect(status().isForbidden());
        db.update("update member set role='ADMIN', scopes='{ISSUE,CONTROL,RECOVERY,RISK}' where email=?", email);
        var admin = login(email);
        http.perform(get("/actuator/metrics").session(admin)).andExpect(status().isOk());
        http.perform(get(ops).session(admin)).andExpect(status().isOk());
        http.perform(post(ops + "/scan").session(admin)).andExpect(status().isForbidden());
    }
}
