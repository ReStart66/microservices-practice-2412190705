package com.zjgsu.lby.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

class AuthenticationFilterTest {
    private final byte[] bytes = "0123456789012345678901234567890101234567890123456789012345678901"
        .getBytes(StandardCharsets.UTF_8);
    private final AuthenticationFilter filter =
        new AuthenticationFilter(Base64.getEncoder().encodeToString(bytes));

    private String token(String role, Instant expiration) {
        return Jwts.builder()
            .subject("12")
            .claim("username", "advisor")
            .claim("displayName", "服务顾问")
            .claim("role", role)
            .expiration(Date.from(expiration))
            .signWith(Keys.hmacShaKeyFor(bytes), Jwts.SIG.HS512)
            .compact();
    }

    @Test
    void requiresValidTokenAndIgnoresForgedHeaders() {
        var missing = MockServerWebExchange.from(MockServerHttpRequest.get("/api/vehicles")
            .header("X-User-Role", "ADMIN"));
        filter.filter(missing, ignored -> Mono.empty()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, missing.getResponse().getStatusCode());

        var expired = MockServerWebExchange.from(MockServerHttpRequest.get("/api/vehicles")
            .header("Authorization", "Bearer " + token("ADMIN", Instant.now().minusSeconds(60))));
        filter.filter(expired, ignored -> Mono.empty()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, expired.getResponse().getStatusCode());
    }

    @Test
    void advisorCannotCreateVehicle() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest
            .method(HttpMethod.POST, "/api/vehicles")
            .header("Authorization", "Bearer " + token("SERVICE_ADVISOR", Instant.now().plusSeconds(60)))
            .header("X-User-Role", "ADMIN"));
        filter.filter(exchange, ignored -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void replacesUntrustedIdentityHeadersAfterVerification() {
        AtomicBoolean forwarded = new AtomicBoolean();
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/vehicles")
            .header("Authorization", "Bearer " + token("SERVICE_ADVISOR", Instant.now().plusSeconds(60)))
            .header("X-User-Role", "ADMIN")
            .header("X-Username", "attacker"));
        filter.filter(exchange, request -> {
            forwarded.set(true);
            assertEquals("SERVICE_ADVISOR", request.getRequest().getHeaders().getFirst("X-User-Role"));
            assertEquals("advisor", request.getRequest().getHeaders().getFirst("X-Username"));
            assertNull(request.getRequest().getHeaders().getFirst("X-Forbidden"));
            return Mono.empty();
        }).block();
        assertTrue(forwarded.get());
    }

    @Test
    void loginAndHealthArePublic() {
        var login = MockServerWebExchange.from(MockServerHttpRequest
            .method(HttpMethod.POST, "/api/auth/login"));
        filter.filter(login, ignored -> Mono.empty()).block();
        assertNull(login.getResponse().getStatusCode());

        var health = MockServerWebExchange.from(MockServerHttpRequest.get("/api/health"));
        filter.filter(health, ignored -> Mono.empty()).block();
        assertNull(health.getResponse().getStatusCode());
    }

    @Test
    void advisorCannotArchiveDataOrManageAccounts() {
        String token = token("SERVICE_ADVISOR", Instant.now().plusSeconds(60));
        var archivesVehicle = MockServerWebExchange.from(MockServerHttpRequest
            .method(HttpMethod.DELETE, "/api/vehicles/v1")
            .header("Authorization", "Bearer " + token));
        filter.filter(archivesVehicle, ignored -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, archivesVehicle.getResponse().getStatusCode());

        var archivesPart = MockServerWebExchange.from(MockServerHttpRequest
            .method(HttpMethod.DELETE, "/api/parts/p1")
            .header("Authorization", "Bearer " + token));
        filter.filter(archivesPart, ignored -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, archivesPart.getResponse().getStatusCode());

        var listsUsers = MockServerWebExchange.from(MockServerHttpRequest.get("/api/users")
            .header("Authorization", "Bearer " + token));
        filter.filter(listsUsers, ignored -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, listsUsers.getResponse().getStatusCode());

        var disablesUser = MockServerWebExchange.from(MockServerHttpRequest
            .method(HttpMethod.PATCH, "/api/users/2/disable")
            .header("Authorization", "Bearer " + token));
        filter.filter(disablesUser, ignored -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, disablesUser.getResponse().getStatusCode());

        var me = MockServerWebExchange.from(MockServerHttpRequest.get("/api/users/me")
            .header("Authorization", "Bearer " + token));
        filter.filter(me, ignored -> Mono.empty()).block();
        assertNull(me.getResponse().getStatusCode());
    }
}