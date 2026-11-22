package com.zjgsu.lby.gateway;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class AuthenticationFilter implements GlobalFilter, Ordered {
    private static final Set<String> VALID_ROLES = Set.of("ADMIN", "SERVICE_ADVISOR");
    private static final Set<String> IDENTITY_HEADERS = Set.of(
        "X-User-Id", "X-Username", "X-User-Role", "X-Display-Name");

    private final SecretKey key;

    public AuthenticationFilter(@Value("${JWT_SECRET:}") String secret) {
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(secret);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("JWT_SECRET must be valid Base64", ex);
        }
        if (bytes.length < 64) {
            throw new IllegalArgumentException("JWT_SECRET must decode to at least 64 bytes");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();
        String method = request.getMethod().name();

        ServerHttpRequest cleanRequest = request.mutate()
            .headers(headers -> IDENTITY_HEADERS.forEach(headers::remove))
            .build();
        ServerWebExchange cleanExchange = exchange.mutate().request(cleanRequest).build();

        if (isPublic(method, path)) {
            return chain.filter(cleanExchange);
        }

        String authorization = request.getHeaders().getFirst("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "missing_token", "请先登录");
        }

        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(authorization.substring(7)).getPayload();
            String username = claims.get("username", String.class);
            String role = claims.get("role", String.class);
            String displayName = claims.get("displayName", String.class);
            if (claims.getSubject() == null || claims.getExpiration() == null
                    || username == null || role == null || !VALID_ROLES.contains(role)) {
                return reject(exchange, HttpStatus.UNAUTHORIZED, "invalid_token", "令牌缺少必要信息");
            }

            if (isAdminOnly(method, path) && !"ADMIN".equals(role)) {
                return reject(exchange, HttpStatus.FORBIDDEN, "forbidden", "当前角色无权执行此操作");
            }

            ServerHttpRequest authenticated = cleanRequest.mutate()
                .header("X-User-Id", claims.getSubject())
                .header("X-Username", username)
                .header("X-User-Role", role)
                .header("X-Display-Name", displayName == null ? username : displayName)
                .build();
            return chain.filter(exchange.mutate().request(authenticated).build());
        } catch (JwtException | IllegalArgumentException ex) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "invalid_token", "令牌无效或已过期");
        }
    }

    private boolean isPublic(String method, String path) {
        return "OPTIONS".equals(method)
            || ("GET".equals(method) && ("/api/health".equals(path) || "/actuator/health".equals(path)))
            || ("POST".equals(method) && "/api/auth/login".equals(path));
    }

    private boolean isAdminOnly(String method, String path) {
        if ("POST".equals(method)
                && ("/api/vehicles".equals(path) || "/api/parts".equals(path))) {
            return true;
        }
        if ("DELETE".equals(method)
                && (path.startsWith("/api/vehicles/") || path.startsWith("/api/parts/"))) {
            return true;
        }
        if ("GET".equals(method) && "/api/users".equals(path)) {
            return true;
        }
        return "PATCH".equals(method) && path.matches("^/api/users/[^/]+/disable/?$");
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status,
            String error, String message) {
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set("Cache-Control", "no-store");
        String json = "{\"status\":" + status.value()
            + ",\"error\":\"" + error + "\",\"message\":\"" + message + "\"}";
        DataBuffer buffer = response.bufferFactory()
            .wrap(json.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
