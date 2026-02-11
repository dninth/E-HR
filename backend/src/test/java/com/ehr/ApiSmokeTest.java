package com.ehr;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.ehr.common.exception.ApiException;
import com.ehr.domain.SysRefreshToken;
import com.ehr.mapper.SysRefreshTokenMapper;
import com.ehr.security.BruteforceProtectionService;
import com.ehr.security.RefreshTokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiSmokeTest {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    SysRefreshTokenMapper refreshTokenMapper;

    @Autowired
    RefreshTokenService refreshTokenService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    BruteforceProtectionService bruteforceProtectionService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void login_and_fetch_user_info_works() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // unauthorized before login
        ResponseEntity<String> unauthorized = restTemplate.getForEntity(base + "/user/info", String.class);
        assertThat(unauthorized.getStatusCode().value()).isEqualTo(401);
        JsonNode unauthorizedJson = objectMapper.readTree(unauthorized.getBody());
        assertThat(unauthorizedJson.get("code").asInt()).isEqualTo(401);
        assertThat(unauthorizedJson.get("message").asText()).isEqualTo("Unauthorized");

        // login
        Map<String, Object> loginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode().value()).isEqualTo(200);

        JsonNode loginJson = objectMapper.readTree(loginResp.getBody());
        assertThat(loginJson.get("code").asInt()).isEqualTo(0);
        String token = loginJson.get("data").get("accessToken").asText();
        assertThat(token).isNotBlank();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        // user info
        ResponseEntity<String> infoResp = restTemplate.exchange(base + "/user/info", HttpMethod.GET, entity, String.class);
        assertThat(infoResp.getStatusCode().value()).isEqualTo(200);
        JsonNode infoJson = objectMapper.readTree(infoResp.getBody());
        assertThat(infoJson.get("code").asInt()).isEqualTo(0);
        assertThat(infoJson.get("data").get("username").asText()).isEqualTo("admin");

        // auth codes
        ResponseEntity<String> codesResp = restTemplate.exchange(base + "/auth/codes", HttpMethod.GET, entity, String.class);
        assertThat(codesResp.getStatusCode().value()).isEqualTo(200);
        JsonNode codesJson = objectMapper.readTree(codesResp.getBody());
        assertThat(codesJson.get("code").asInt()).isEqualTo(0);
        List<String> codes = objectMapper.convertValue(codesJson.get("data"), List.class);
        assertThat(codes).contains("system:user:create");

        // list users
        ResponseEntity<String> usersResp = restTemplate.exchange(base + "/system/user/list?page=1&pageSize=10", HttpMethod.GET, entity, String.class);
        assertThat(usersResp.getStatusCode().value()).isEqualTo(200);
        JsonNode usersJson = objectMapper.readTree(usersResp.getBody());
        assertThat(usersJson.get("code").asInt()).isEqualTo(0);
        assertThat(usersJson.get("data").get("items").isArray()).isTrue();
        assertThat(usersJson.get("data").get("total").asLong()).isGreaterThan(0);

        // role options (used by user form select)
        ResponseEntity<String> roleOptionsResp = restTemplate.exchange(
                base + "/system/user/role/options",
                HttpMethod.GET,
                entity,
                String.class
        );
        assertThat(roleOptionsResp.getStatusCode().value()).isEqualTo(200);
        JsonNode roleOptionsJson = objectMapper.readTree(roleOptionsResp.getBody());
        assertThat(roleOptionsJson.get("code").asInt()).isEqualTo(0);
        List<Map<String, Object>> roleOptions = objectMapper.convertValue(roleOptionsJson.get("data"), List.class);
        List<String> roleNames = roleOptions.stream()
                .map(m -> m == null ? null : m.get("name"))
                .map(v -> v == null ? null : String.valueOf(v))
                .toList();
        assertThat(roleNames).contains("super", "admin", "user");

        // role status partial update (front-end will PUT {status} only)
        Map<String, Object> statusUpdate = Map.of("status", 0);
        ResponseEntity<String> roleUpdateResp = restTemplate.exchange(
                base + "/system/role/2",
                HttpMethod.PUT,
                new HttpEntity<>(statusUpdate, headers),
                String.class
        );
        assertThat(roleUpdateResp.getStatusCode().value()).isEqualTo(200);
        JsonNode roleUpdateJson = objectMapper.readTree(roleUpdateResp.getBody());
        assertThat(roleUpdateJson.get("code").asInt()).isEqualTo(0);

        ResponseEntity<String> rolesResp = restTemplate.exchange(base + "/system/role/list?page=1&pageSize=20", HttpMethod.GET, entity, String.class);
        assertThat(rolesResp.getStatusCode().value()).isEqualTo(200);
        JsonNode rolesJson = objectMapper.readTree(rolesResp.getBody());
        assertThat(rolesJson.get("code").asInt()).isEqualTo(0);
        JsonNode roleItems = rolesJson.get("data").get("items");
        boolean found = false;
        for (JsonNode item : roleItems) {
            if (item.get("id").asLong() == 2L) {
                found = true;
                assertThat(item.get("status").asInt()).isEqualTo(0);
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void disabled_role_does_not_grant_authorities() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // admin login -> token
        Map<String, Object> adminLoginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> adminLoginResp = restTemplate.postForEntity(base + "/auth/login", adminLoginBody, String.class);
        assertThat(adminLoginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode adminLoginJson = objectMapper.readTree(adminLoginResp.getBody());
        assertThat(adminLoginJson.get("code").asInt()).isEqualTo(0);
        String adminToken = adminLoginJson.get("data").get("accessToken").asText();

        HttpHeaders adminHeaders = new HttpHeaders();
        adminHeaders.set("Authorization", "Bearer " + adminToken);
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);

        // create a disabled role that would otherwise grant a known auth_code
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String roleCode = "disabled" + suffix;

        Map<String, Object> roleBody = Map.of(
                "code", roleCode,
                "name", roleCode,
                "remark", "disabled role test",
                "status", 0,
                "permissions", List.of(5)
        );
        ResponseEntity<String> createRoleResp = restTemplate.exchange(
                base + "/system/role",
                HttpMethod.POST,
                new HttpEntity<>(roleBody, adminHeaders),
                String.class
        );
        assertThat(createRoleResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode createRoleJson = objectMapper.readTree(createRoleResp.getBody());
        assertThat(createRoleJson.get("code").asInt()).isEqualTo(0);
        long roleId = createRoleJson.get("data").asLong();

        // create user with that disabled role
        String username = "duser" + suffix;
        Map<String, Object> userBody = Map.of(
                "username", username,
                "realName", "Disabled " + suffix,
                "email", username + "@example.com",
                "homePath", "/workspace",
                "remark", "disabled role user",
                "status", 1,
                "roleIds", List.of(roleId)
        );
        ResponseEntity<String> createUserResp = restTemplate.exchange(
                base + "/system/user",
                HttpMethod.POST,
                new HttpEntity<>(userBody, adminHeaders),
                String.class
        );
        assertThat(createUserResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode createUserJson = objectMapper.readTree(createUserResp.getBody());
        assertThat(createUserJson.get("code").asInt()).isEqualTo(0);
        long userId = createUserJson.get("data").asLong();

        // login as new user (default password: 123456)
        Map<String, Object> userLoginBody = Map.of("username", username, "password", "123456");
        ResponseEntity<String> userLoginResp = restTemplate.postForEntity(base + "/auth/login", userLoginBody, String.class);
        assertThat(userLoginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode userLoginJson = objectMapper.readTree(userLoginResp.getBody());
        assertThat(userLoginJson.get("code").asInt()).isEqualTo(0);
        String token = userLoginJson.get("data").get("accessToken").asText();

        // should NOT receive any button auth codes from a disabled role
        HttpHeaders userHeaders = new HttpHeaders();
        userHeaders.set("Authorization", "Bearer " + token);
        HttpEntity<Void> entity = new HttpEntity<>(userHeaders);
        ResponseEntity<String> codesResp = restTemplate.exchange(base + "/auth/codes", HttpMethod.GET, entity, String.class);
        assertThat(codesResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode codesJson = objectMapper.readTree(codesResp.getBody());
        assertThat(codesJson.get("code").asInt()).isEqualTo(0);
        List<String> codes = objectMapper.convertValue(codesJson.get("data"), List.class);
        assertThat(codes).doesNotContain("system:user:create");

        // cleanup
        restTemplate.exchange(
                base + "/system/user/" + userId,
                HttpMethod.DELETE,
                new HttpEntity<>(adminHeaders),
                String.class
        );
        restTemplate.exchange(
                base + "/system/role/" + roleId,
                HttpMethod.DELETE,
                new HttpEntity<>(adminHeaders),
                String.class
        );
    }

    @Test
    void menu_pid_validation_rejects_invalid_parent() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // admin login -> token
        Map<String, Object> adminLoginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> adminLoginResp = restTemplate.postForEntity(base + "/auth/login", adminLoginBody, String.class);
        assertThat(adminLoginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode adminLoginJson = objectMapper.readTree(adminLoginResp.getBody());
        assertThat(adminLoginJson.get("code").asInt()).isEqualTo(0);
        String adminToken = adminLoginJson.get("data").get("accessToken").asText();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + adminToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        // self pid should be rejected
        ResponseEntity<String> selfResp = restTemplate.exchange(
                base + "/system/menu/1",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("pid", 1), headers),
                String.class
        );
        assertThat(selfResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode selfJson = objectMapper.readTree(selfResp.getBody());
        assertThat(selfJson.get("code").asInt()).isEqualTo(400);

        // move a parent under its own descendant should be rejected (System id=1, child SystemRole id=2)
        ResponseEntity<String> cycleResp = restTemplate.exchange(
                base + "/system/menu/1",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("pid", 2), headers),
                String.class
        );
        assertThat(cycleResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode cycleJson = objectMapper.readTree(cycleResp.getBody());
        assertThat(cycleJson.get("code").asInt()).isEqualTo(400);

        // create with non-existing pid should be rejected
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        Map<String, Object> createBody = Map.of(
                "name", "Bad" + suffix,
                "type", "menu",
                "path", "/bad" + suffix,
                "pid", 999999,
                "component", "/system/user/list",
                "status", 1,
                "meta", Map.of("title", "Bad" + suffix)
        );
        ResponseEntity<String> createResp = restTemplate.exchange(
                base + "/system/menu",
                HttpMethod.POST,
                new HttpEntity<>(createBody, headers),
                String.class
        );
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode createJson = objectMapper.readTree(createResp.getBody());
        assertThat(createJson.get("code").asInt()).isEqualTo(400);
    }

    @Test
    void menu_delete_nonexistent_returns_404() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // admin login -> token
        Map<String, Object> adminLoginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> adminLoginResp = restTemplate.postForEntity(base + "/auth/login", adminLoginBody, String.class);
        assertThat(adminLoginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode adminLoginJson = objectMapper.readTree(adminLoginResp.getBody());
        assertThat(adminLoginJson.get("code").asInt()).isEqualTo(0);
        String adminToken = adminLoginJson.get("data").get("accessToken").asText();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + adminToken);

        ResponseEntity<String> resp = restTemplate.exchange(
                base + "/system/menu/999999",
                HttpMethod.DELETE,
                new HttpEntity<>(headers),
                String.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode json = objectMapper.readTree(resp.getBody());
        assertThat(json.get("code").asInt()).isEqualTo(404);
    }

    @Test
    void login_is_locked_after_too_many_failed_attempts() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // Avoid JDK HttpURLConnection POST+401 retry issue by using java.net.http.HttpClient.
        HttpClient client = HttpClient.newHttpClient();

        String badBody = "{\"username\":\"admin\",\"password\":\"wrong-password\"}";
        HttpRequest badReq = HttpRequest.newBuilder()
                .uri(URI.create(base + "/auth/login"))
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .POST(HttpRequest.BodyPublishers.ofString(badBody))
                .build();

        try {
            HttpResponse<String> r1 = client.send(badReq, HttpResponse.BodyHandlers.ofString());
            assertThat(r1.statusCode()).isEqualTo(401);

            HttpResponse<String> r2 = client.send(badReq, HttpResponse.BodyHandlers.ofString());
            assertThat(r2.statusCode()).isEqualTo(401);

            // application-test.yml sets max-failures=2, so the third attempt should be locked (429)
            HttpResponse<String> r3 = client.send(badReq, HttpResponse.BodyHandlers.ofString());
            assertThat(r3.statusCode()).isEqualTo(429);
            JsonNode lockedJson = objectMapper.readTree(r3.body());
            assertThat(lockedJson.get("code").asInt()).isEqualTo(429);

            String goodBody = "{\"username\":\"admin\",\"password\":\"admin123\"}";
            HttpRequest goodReq = HttpRequest.newBuilder()
                    .uri(URI.create(base + "/auth/login"))
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .POST(HttpRequest.BodyPublishers.ofString(goodBody))
                    .build();

            HttpResponse<String> r4 = client.send(goodReq, HttpResponse.BodyHandlers.ofString());
            assertThat(r4.statusCode()).isEqualTo(429);
        } finally {
            // Avoid impacting other tests (lock state is in-memory singleton in test context)
            bruteforceProtectionService.onLoginSuccess("admin");
        }
    }

    @Test
    void audit_log_is_written_on_system_write_operation() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // login -> token
        Map<String, Object> loginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode loginJson = objectMapper.readTree(loginResp.getBody());
        assertThat(loginJson.get("code").asInt()).isEqualTo(0);
        String token = loginJson.get("data").get("accessToken").asText();

        long before = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_audit_log", Long.class);

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String code = "audit" + suffix;

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> roleBody = Map.of(
                "code", code,
                "name", code,
                "remark", "audit test",
                "status", 1,
                "permissions", List.of(14, 15, 16)
        );

        ResponseEntity<String> createResp = restTemplate.exchange(
                base + "/system/role",
                HttpMethod.POST,
                new HttpEntity<>(roleBody, headers),
                String.class
        );
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode createJson = objectMapper.readTree(createResp.getBody());
        assertThat(createJson.get("code").asInt()).isEqualTo(0);
        long roleId = createJson.get("data").asLong();
        assertThat(roleId).isGreaterThan(0);

        long after = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_audit_log", Long.class);
        assertThat(after).isEqualTo(before + 1);

        // cleanup (also writes another audit log, doesn't affect assertion above)
        restTemplate.exchange(
                base + "/system/role/" + roleId,
                HttpMethod.DELETE,
                new HttpEntity<>(headers),
                String.class
        );
    }

    @Test
    void refresh_token_rotation_works() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // login -> get refresh cookie
        Map<String, Object> loginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String setCookie = loginResp.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotBlank();
        assertThat(setCookie).contains("ehr_refresh_token=");

        // only keep the cookie pair: name=value
        String cookiePair = setCookie.split(";", 2)[0];

        HttpHeaders refreshHeaders = new HttpHeaders();
        refreshHeaders.add(HttpHeaders.COOKIE, cookiePair);
        ResponseEntity<String> refreshResp = restTemplate.exchange(
                base + "/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(refreshHeaders),
                String.class
        );
        assertThat(refreshResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String newAccessToken = refreshResp.getBody();
        assertThat(newAccessToken).isNotBlank();
        String rotatedSetCookie = refreshResp.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(rotatedSetCookie).isNotBlank();
        String rotatedCookiePair = rotatedSetCookie.split(";", 2)[0];
        assertThat(rotatedCookiePair).contains("ehr_refresh_token=");
        assertThat(rotatedCookiePair).isNotEqualTo(cookiePair);

        // new access token should work
        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.set("Authorization", "Bearer " + newAccessToken);
        ResponseEntity<String> infoResp = restTemplate.exchange(
                base + "/user/info",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                String.class
        );
        assertThat(infoResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        // rotation 已发生（cookiePair != rotatedCookiePair），不再用旧 cookie 去触发 401（JDK HttpURLConnection 在 POST+401 下会抛 HttpRetryException）
    }

    @Test
    void refresh_token_rotate_is_transactional_under_concurrency() throws Exception {
        long before = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_refresh_token", Long.class);

        RefreshTokenService.IssuedRefreshToken issued = refreshTokenService.issue(1L);
        long afterIssue = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_refresh_token", Long.class);
        assertThat(afterIssue).isEqualTo(before + 1);

        String cookieValue = issued.cookieValue();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Object> task = () -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) {
                    return new RuntimeException("timeout waiting start");
                }
                try {
                    return refreshTokenService.rotate(cookieValue);
                } catch (Exception ex) {
                    return ex;
                }
            };

            Future<Object> f1 = executor.submit(task);
            Future<Object> f2 = executor.submit(task);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            Object r1 = f1.get(10, TimeUnit.SECONDS);
            Object r2 = f2.get(10, TimeUnit.SECONDS);

            int ok = 0;
            int unauthorized = 0;
            RefreshTokenService.RotatedRefreshToken success = null;
            for (Object r : List.of(r1, r2)) {
                if (r instanceof RefreshTokenService.RotatedRefreshToken rt) {
                    ok++;
                    success = rt;
                    continue;
                }
                if (r instanceof ApiException ae && ae.getHttpStatus() == 401) {
                    unauthorized++;
                    continue;
                }
                if (r instanceof RuntimeException re && re.getMessage() != null && re.getMessage().contains("timeout")) {
                    throw re;
                }
                throw new RuntimeException("unexpected result: " + r);
            }

            assertThat(ok).isEqualTo(1);
            assertThat(unauthorized).isEqualTo(1);
            assertThat(success).isNotNull();

            // Winning rotate inserts exactly one new token row; losing rotate rolls back its insert.
            long afterRotate = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sys_refresh_token", Long.class);
            assertThat(afterRotate).isEqualTo(afterIssue + 1);

            // cleanup rows created by this test
            refreshTokenMapper.deleteByTokenId(issued.tokenId());
            refreshTokenMapper.deleteByTokenId(success.issued().tokenId());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void rbac_blocks_normal_user_from_system_endpoints() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // login as normal user
        Map<String, Object> loginBody = Map.of("username", "user", "password", "123456");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode loginJson = objectMapper.readTree(loginResp.getBody());
        assertThat(loginJson.get("code").asInt()).isEqualTo(0);
        String token = loginJson.get("data").get("accessToken").asText();
        assertThat(token).isNotBlank();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> usersResp = restTemplate.exchange(
                base + "/system/user/list?page=1&pageSize=10",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
        assertThat(usersResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void menu_auth_code_is_immutable() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // login as admin
        Map<String, Object> loginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode loginJson = objectMapper.readTree(loginResp.getBody());
        assertThat(loginJson.get("code").asInt()).isEqualTo(0);
        String token = loginJson.get("data").get("accessToken").asText();
        assertThat(token).isNotBlank();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        headers.setContentType(MediaType.APPLICATION_JSON);

        // find one menu node that has authCode
        ResponseEntity<String> listResp = restTemplate.exchange(
                base + "/system/menu/list",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
        assertThat(listResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode listJson = objectMapper.readTree(listResp.getBody());
        assertThat(listJson.get("code").asInt()).isEqualTo(0);

        JsonNode data = listJson.get("data");
        assertThat(data != null && data.isArray()).isTrue();

        JsonNode target = findFirstMenuWithAuthCode(data);
        assertThat(target).isNotNull();
        long menuId = target.get("id").asLong();
        String original = target.get("authCode").asText();
        assertThat(original).isNotBlank();

        // attempt to change authCode -> should be rejected
        Map<String, Object> updateBody = Map.of("authCode", original + ":hacked");
        ResponseEntity<String> updateResp = restTemplate.exchange(
                base + "/system/menu/" + menuId,
                HttpMethod.PUT,
                new HttpEntity<>(updateBody, headers),
                String.class
        );
        assertThat(updateResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode updateJson = objectMapper.readTree(updateResp.getBody());
        assertThat(updateJson.get("message").asText()).contains("immutable");

        // verify DB value not changed
        ResponseEntity<String> listAgainResp = restTemplate.exchange(
                base + "/system/menu/list",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
        assertThat(listAgainResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode listAgainJson = objectMapper.readTree(listAgainResp.getBody());
        assertThat(listAgainJson.get("code").asInt()).isEqualTo(0);
        JsonNode foundAgain = findMenuById(listAgainJson.get("data"), menuId);
        assertThat(foundAgain).isNotNull();
        assertThat(foundAgain.get("authCode").asText()).isEqualTo(original);
    }

    @Test
    void menu_create_rejects_auth_code() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // login as admin
        Map<String, Object> loginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode loginJson = objectMapper.readTree(loginResp.getBody());
        assertThat(loginJson.get("code").asInt()).isEqualTo(0);
        String token = loginJson.get("data").get("accessToken").asText();
        assertThat(token).isNotBlank();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> body = Map.of(
                "pid", 14,
                "name", "AuthCodeShouldNotBeEditable",
                "type", "menu",
                "path", "/auth-code-should-not-be-editable",
                "component", "/dashboard/workspace/index",
                "status", 1,
                "authCode", "system:menu:hacked"
        );
        ResponseEntity<String> createResp = restTemplate.exchange(
                base + "/system/menu",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                String.class
        );
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode createJson = objectMapper.readTree(createResp.getBody());
        assertThat(createJson.get("message").asText()).contains("immutable");
    }

    @Test
    void role_update_rejects_invalid_status() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // login as admin
        Map<String, Object> loginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode loginJson = objectMapper.readTree(loginResp.getBody());
        assertThat(loginJson.get("code").asInt()).isEqualTo(0);
        String token = loginJson.get("data").get("accessToken").asText();
        assertThat(token).isNotBlank();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> invalidUpdate = Map.of("status", 2);
        ResponseEntity<String> updateResp = restTemplate.exchange(
                base + "/system/role/2",
                HttpMethod.PUT,
                new HttpEntity<>(invalidUpdate, headers),
                String.class
        );
        assertThat(updateResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode updateJson = objectMapper.readTree(updateResp.getBody());
        assertThat(updateJson.get("message").asText()).contains("Validation failed");
    }

    @Test
    void refresh_token_cleanup_deletes_expired_rows() {
        LocalDateTime now = LocalDateTime.now();

        String expiredTokenId = "expired_" + UUID.randomUUID().toString().replace("-", "");
        SysRefreshToken expired = new SysRefreshToken();
        expired.setTokenId(expiredTokenId);
        expired.setUserId(1L);
        expired.setSecretHash("hash");
        expired.setExpiresAt(now.minusDays(30));
        expired.setRevokedAt(null);
        expired.setReplacedBy(null);
        expired.setCreateTime(now);
        expired.setUpdateTime(now);
        refreshTokenMapper.insert(expired);

        String validTokenId = "valid_" + UUID.randomUUID().toString().replace("-", "");
        SysRefreshToken valid = new SysRefreshToken();
        valid.setTokenId(validTokenId);
        valid.setUserId(1L);
        valid.setSecretHash("hash");
        valid.setExpiresAt(now.plusDays(30));
        valid.setRevokedAt(null);
        valid.setReplacedBy(null);
        valid.setCreateTime(now);
        valid.setUpdateTime(now);
        refreshTokenMapper.insert(valid);

        int deleted = refreshTokenService.cleanupExpiredTokens();
        assertThat(deleted).isGreaterThanOrEqualTo(1);
        assertThat(refreshTokenMapper.selectByTokenId(expiredTokenId)).isNull();
        assertThat(refreshTokenMapper.selectByTokenId(validTokenId)).isNotNull();
    }

    @Test
    void data_integrity_violation_is_mapped_to_400() throws Exception {
        String base = "http://localhost:" + port + "/api";

        // login as admin
        Map<String, Object> loginBody = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> loginResp = restTemplate.postForEntity(base + "/auth/login", loginBody, String.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode loginJson = objectMapper.readTree(loginResp.getBody());
        assertThat(loginJson.get("code").asInt()).isEqualTo(0);
        String token = loginJson.get("data").get("accessToken").asText();
        assertThat(token).isNotBlank();

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        headers.setContentType(MediaType.APPLICATION_JSON);

        // 指定不存在的 role_id，触发 DB 层外键约束 -> DataIntegrityViolationException
        String username = "u_fk_" + UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> createBody = Map.of(
                "username", username,
                "realName", "Long Username",
                "email", "long_username@example.com",
                "roleIds", List.of(999999),
                "status", 1
        );
        ResponseEntity<String> resp = restTemplate.exchange(
                base + "/system/user",
                HttpMethod.POST,
                new HttpEntity<>(createBody, headers),
                String.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode json = objectMapper.readTree(resp.getBody());
        assertThat(json.get("code").asInt()).isEqualTo(400);
        assertThat(json.get("message").asText()).isEqualTo("Invalid data");
    }

    private JsonNode findFirstMenuWithAuthCode(JsonNode nodes) {
        if (nodes == null || !nodes.isArray()) {
            return null;
        }
        for (JsonNode n : nodes) {
            JsonNode authCode = n.get("authCode");
            if (authCode != null && !authCode.isNull() && !authCode.asText("").isBlank()) {
                return n;
            }
            JsonNode children = n.get("children");
            JsonNode found = findFirstMenuWithAuthCode(children);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private JsonNode findMenuById(JsonNode nodes, long id) {
        if (nodes == null || !nodes.isArray()) {
            return null;
        }
        for (JsonNode n : nodes) {
            JsonNode nid = n.get("id");
            if (nid != null && nid.asLong() == id) {
                return n;
            }
            JsonNode children = n.get("children");
            JsonNode found = findMenuById(children, id);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
