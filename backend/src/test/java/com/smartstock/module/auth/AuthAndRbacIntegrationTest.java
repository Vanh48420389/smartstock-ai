package com.smartstock.module.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthAndRbacIntegrationTest {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_RESPONSE_TYPE =
            new ParameterizedTypeReference<>() {};

    private final TestRestTemplate restTemplate;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    AuthAndRbacIntegrationTest(TestRestTemplate restTemplate, JdbcTemplate jdbcTemplate) {
        this.restTemplate = restTemplate;
        this.jdbcTemplate = jdbcTemplate;
    }

    @BeforeEach
    void configurePatchSupport() {
        restTemplate.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
    }

    @AfterEach
    void cleanupTestUsers() {
        jdbcTemplate.update("DELETE FROM users WHERE username NOT IN ('admin', 'staff')");
        jdbcTemplate.update("UPDATE users SET is_active = true WHERE username IN ('admin', 'staff')");
    }

    @Test
    void login_validAdmin_returnsAccessAndRefreshTokens() {
        ResponseEntity<Map<String, Object>> response = postJson(
                "/api/v1/auth/login",
                Map.of("username", "admin", "password", "Admin@123"),
                null,
                null
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.get("success")).isEqualTo(true);
        assertThat(body.get("code")).isEqualTo("SUCCESS");
        assertThat(body.get("traceId")).asString().isNotBlank();

        Map<String, Object> data = asMap(body.get("data"));
        assertThat(data.get("accessToken")).asString().isNotBlank();
        assertThat(data.get("refreshToken")).asString().isNotBlank();
        assertThat(data.get("tokenType")).isEqualTo("Bearer");
        assertThat(((Number) data.get("expiresInSeconds")).longValue()).isEqualTo(3600L);

        Map<String, Object> user = asMap(data.get("user"));
        assertThat(user.get("id")).isNotNull();
        assertThat(user.get("username")).isEqualTo("admin");
        assertThat(user.get("fullName")).isEqualTo("Quản trị viên Kho");
        assertThat(user.get("role")).isEqualTo("ADMIN");
        assertThat(user.get("isActive")).isEqualTo(true);
        assertThat(user).doesNotContainKeys("password", "passwordHash");
    }

    @Test
    void login_invalidPassword_returns401Unauthorized() {
        ResponseEntity<Map<String, Object>> response = postJson(
                "/api/v1/auth/login",
                Map.of("username", "admin", "password", "WrongPassword@999"),
                null,
                "trace-invalid-login"
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        Map<String, Object> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.get("success")).isEqualTo(false);
        assertThat(body.get("code")).isEqualTo("UNAUTHORIZED");
        assertThat(body.get("traceId")).isEqualTo("trace-invalid-login");
    }

    @Test
    void refreshToken_usedAsBearerOnProtectedEndpoint_returns401() {
        Map<String, Object> tokens = login("admin", "Admin@123");
        String accessToken = (String) tokens.get("accessToken");
        String refreshToken = (String) tokens.get("refreshToken");

        ResponseEntity<Map<String, Object>> unauthenticated = getWithToken("/api/v1/auth/me", null, "trace-no-auth");
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthenticated.getBody()).isNotNull();
        assertThat(unauthenticated.getBody().get("code")).isEqualTo("UNAUTHORIZED");
        assertThat(unauthenticated.getBody().get("traceId")).isEqualTo("trace-no-auth");

        ResponseEntity<Map<String, Object>> rejected = getWithToken(
                "/api/v1/auth/me",
                refreshToken,
                "trace-refresh-bearer"
        );

        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        Map<String, Object> rejectedBody = rejected.getBody();
        assertThat(rejectedBody).isNotNull();
        assertThat(rejectedBody.get("success")).isEqualTo(false);
        assertThat(rejectedBody.get("code")).isEqualTo("UNAUTHORIZED");
        assertThat(rejectedBody.get("traceId")).isEqualTo("trace-refresh-bearer");

        ResponseEntity<Map<String, Object>> accepted = getWithToken(
                "/api/v1/auth/me",
                accessToken,
                null
        );
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> meData = asMap(accepted.getBody().get("data"));
        assertThat(meData.get("username")).isEqualTo("admin");
        assertThat(meData.get("role")).isEqualTo("ADMIN");
    }

    @Test
    void refreshEndpoint_validRefreshToken_returnsNewTokenPair() {
        Map<String, Object> initial = login("admin", "Admin@123");
        String oldAccessToken = (String) initial.get("accessToken");
        String oldRefreshToken = (String) initial.get("refreshToken");

        ResponseEntity<Map<String, Object>> refreshed = postJson(
                "/api/v1/auth/refresh",
                Map.of("refreshToken", oldRefreshToken),
                null,
                null
        );

        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = refreshed.getBody();
        assertThat(body).isNotNull();
        assertThat(body.get("success")).isEqualTo(true);
        assertThat(body.get("code")).isEqualTo("SUCCESS");

        Map<String, Object> data = asMap(body.get("data"));
        String newAccessToken = (String) data.get("accessToken");
        String newRefreshToken = (String) data.get("refreshToken");
        assertThat(newAccessToken).isNotBlank().isNotEqualTo(oldAccessToken);
        assertThat(newRefreshToken).isNotBlank().isNotEqualTo(oldRefreshToken);
        assertThat(data.get("tokenType")).isEqualTo("Bearer");
        assertThat(((Number) data.get("expiresInSeconds")).longValue()).isEqualTo(3600L);
        assertThat(asMap(data.get("user")).get("role")).isEqualTo("ADMIN");

        ResponseEntity<Map<String, Object>> meWithNewAccess = getWithToken("/api/v1/auth/me", newAccessToken, null);
        assertThat(meWithNewAccess.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map<String, Object>> accessUsedOnRefresh = postJson(
                "/api/v1/auth/refresh",
                Map.of("refreshToken", oldAccessToken),
                null,
                null
        );
        assertThat(accessUsedOnRefresh.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(accessUsedOnRefresh.getBody()).isNotNull();
        assertThat(accessUsedOnRefresh.getBody().get("code")).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void staff_accessingAdminUsersEndpoint_returns403Forbidden() {
        String staffToken = (String) login("staff", "Staff@123").get("accessToken");

        ResponseEntity<Map<String, Object>> listResponse = getWithToken(
                "/api/v1/users",
                staffToken,
                "trace-staff-403"
        );
        assertThat(listResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        Map<String, Object> listBody = listResponse.getBody();
        assertThat(listBody).isNotNull();
        assertThat(listBody.get("success")).isEqualTo(false);
        assertThat(listBody.get("code")).isEqualTo("FORBIDDEN");
        assertThat(listBody.get("traceId")).isEqualTo("trace-staff-403");

        ResponseEntity<Map<String, Object>> createResponse = postJson(
                "/api/v1/users",
                Map.of(
                        "username", "blocked_staff_" + shortId(),
                        "password", "Secret@123",
                        "fullName", "Blocked Staff",
                        "role", "STAFF"
                ),
                staffToken,
                null
        );
        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(createResponse.getBody()).isNotNull();
        assertThat(createResponse.getBody().get("success")).isEqualTo(false);
        assertThat(createResponse.getBody().get("code")).isEqualTo("FORBIDDEN");

        String adminToken = (String) login("admin", "Admin@123").get("accessToken");
        ResponseEntity<Map<String, Object>> adminListResponse = getWithToken(
                "/api/v1/users?page=0&size=20&sort=createdAt,desc",
                adminToken,
                null
        );
        assertThat(adminListResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> pageData = asMap(adminListResponse.getBody().get("data"));
        assertThat((List<?>) pageData.get("items")).hasSizeGreaterThanOrEqualTo(2);
        assertThat(((Number) pageData.get("page")).intValue()).isZero();
        assertThat(((Number) pageData.get("size")).intValue()).isEqualTo(20);

        ResponseEntity<Map<String, Object>> sortByActiveResponse = getWithToken(
                "/api/v1/users?page=0&size=20&sort=isActive,asc",
                adminToken,
                null
        );
        assertThat(sortByActiveResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void corsPreflight_allowedOrigin_returnsExpectedCorsHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setOrigin("http://localhost:5173");
        headers.setAccessControlRequestMethod(HttpMethod.POST);
        headers.setAccessControlRequestHeaders(List.of("Authorization", "Content-Type"));

        ResponseEntity<Void> response = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.OPTIONS,
                new HttpEntity<>(headers),
                Void.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isEqualTo("http://localhost:5173");
    }

    @Test
    void deactivatedStaff_existingAccessToken_immediatelyReturns401() {
        String adminToken = (String) login("admin", "Admin@123").get("accessToken");
        String username = "staff_deact_" + shortId();

        ResponseEntity<Map<String, Object>> created = postJson(
                "/api/v1/users",
                Map.of(
                        "username", username,
                        "password", "StaffPass@123",
                        "fullName", "Nhân viên Sắp Khóa",
                        "email", username + "@smartstock.local",
                        "role", "STAFF"
                ),
                adminToken,
                null
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long staffId = ((Number) asMap(created.getBody().get("data")).get("id")).longValue();

        Map<String, Object> staffTokens = login(username, "StaffPass@123");
        String staffAccessToken = (String) staffTokens.get("accessToken");
        String staffRefreshToken = (String) staffTokens.get("refreshToken");

        ResponseEntity<Map<String, Object>> beforeDisable = getWithToken("/api/v1/auth/me", staffAccessToken, null);
        assertThat(beforeDisable.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map<String, Object>> disableResponse = patchJson(
                "/api/v1/users/" + staffId + "/status",
                Map.of("isActive", false),
                adminToken
        );
        assertThat(disableResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asMap(disableResponse.getBody().get("data")).get("isActive")).isEqualTo(false);

        ResponseEntity<Map<String, Object>> afterDisableMe = getWithToken("/api/v1/auth/me", staffAccessToken, null);
        assertThat(afterDisableMe.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(afterDisableMe.getBody()).isNotNull();
        assertThat(afterDisableMe.getBody().get("success")).isEqualTo(false);
        assertThat(afterDisableMe.getBody().get("code")).isEqualTo("UNAUTHORIZED");

        ResponseEntity<Map<String, Object>> afterDisableRefresh = postJson(
                "/api/v1/auth/refresh",
                Map.of("refreshToken", staffRefreshToken),
                null,
                null
        );
        assertThat(afterDisableRefresh.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(afterDisableRefresh.getBody().get("code")).isEqualTo("UNAUTHORIZED");

        ResponseEntity<Map<String, Object>> afterDisableLogin = postJson(
                "/api/v1/auth/login",
                Map.of("username", username, "password", "StaffPass@123"),
                null,
                null
        );
        assertThat(afterDisableLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(afterDisableLogin.getBody().get("code")).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void admin_createStaffUser_andDuplicateUsernameReturns409() {
        Map<String, Object> adminLogin = login("admin", "Admin@123");
        String adminToken = (String) adminLogin.get("accessToken");
        long adminId = ((Number) asMap(adminLogin.get("user")).get("id")).longValue();

        String username = "staff_new_" + shortId();
        String email = username + "@smartstock.local";

        ResponseEntity<Map<String, Object>> created = postJson(
                "/api/v1/users",
                Map.of(
                        "username", username,
                        "password", "NewStaff@123",
                        "fullName", "Nhân viên Mới",
                        "email", email,
                        "role", "STAFF"
                ),
                adminToken,
                null
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Map<String, Object> createdUser = asMap(created.getBody().get("data"));
        assertThat(createdUser.get("username")).isEqualTo(username);
        assertThat(createdUser.get("role")).isEqualTo("STAFF");
        assertThat(createdUser.get("isActive")).isEqualTo(true);
        assertThat(createdUser).doesNotContainKeys("password", "passwordHash");

        ResponseEntity<Map<String, Object>> duplicateUsername = postJson(
                "/api/v1/users",
                Map.of(
                        "username", username.toUpperCase(),
                        "password", "NewStaff@123",
                        "fullName", "Trùng Username",
                        "email", "other_" + email,
                        "role", "STAFF"
                ),
                adminToken,
                null
        );
        assertThat(duplicateUsername.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateUsername.getBody()).isNotNull();
        assertThat(duplicateUsername.getBody().get("success")).isEqualTo(false);
        assertThat(duplicateUsername.getBody().get("code")).isEqualTo("DUPLICATE_RESOURCE");

        ResponseEntity<Map<String, Object>> duplicateEmail = postJson(
                "/api/v1/users",
                Map.of(
                        "username", "other_" + username,
                        "password", "NewStaff@123",
                        "fullName", "Trùng Email",
                        "email", email.toUpperCase(),
                        "role", "STAFF"
                ),
                adminToken,
                null
        );
        assertThat(duplicateEmail.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateEmail.getBody().get("code")).isEqualTo("DUPLICATE_RESOURCE");

        ResponseEntity<Map<String, Object>> selfDisable = patchJson(
                "/api/v1/users/" + adminId + "/status",
                Map.of("isActive", false),
                adminToken
        );
        assertThat(selfDisable.getStatusCode()).isIn(HttpStatus.BAD_REQUEST, HttpStatus.CONFLICT);
        assertThat(selfDisable.getBody()).isNotNull();
        assertThat(selfDisable.getBody().get("success")).isEqualTo(false);
        assertThat(selfDisable.getBody().get("code")).isIn("VALIDATION_ERROR", "INVALID_STATE_TRANSITION");
    }

    private Map<String, Object> login(String username, String password) {
        ResponseEntity<Map<String, Object>> response = postJson(
                "/api/v1/auth/login",
                Map.of("username", username, "password", password),
                null,
                null
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return asMap(response.getBody().get("data"));
    }

    private ResponseEntity<Map<String, Object>> postJson(
            String path,
            Object payload,
            String bearerToken,
            String traceId
    ) {
        HttpHeaders headers = buildHeaders(bearerToken, traceId);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(path, HttpMethod.POST, new HttpEntity<>(payload, headers), MAP_RESPONSE_TYPE);
    }

    private ResponseEntity<Map<String, Object>> patchJson(String path, Object payload, String bearerToken) {
        HttpHeaders headers = buildHeaders(bearerToken, null);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(path, HttpMethod.PATCH, new HttpEntity<>(payload, headers), MAP_RESPONSE_TYPE);
    }

    private ResponseEntity<Map<String, Object>> getWithToken(String path, String bearerToken, String traceId) {
        HttpHeaders headers = buildHeaders(bearerToken, traceId);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), MAP_RESPONSE_TYPE);
    }

    private HttpHeaders buildHeaders(String bearerToken, String traceId) {
        HttpHeaders headers = new HttpHeaders();
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        if (traceId != null) {
            headers.set("X-Trace-Id", traceId);
        }
        return headers;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<String, Object>) value;
    }

    private String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
