package com.zjgsu.lby.user.controller;

import com.zjgsu.lby.user.model.Account;
import com.zjgsu.lby.user.repository.AccountRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final SecretKey signingKey;

    public AuthController(AccountRepository accounts, PasswordEncoder passwordEncoder,
            @Value("${JWT_SECRET:}") String secret) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(secret);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("JWT_SECRET must be valid Base64", ex);
        }
        if (keyBytes.length < 64) {
            throw new IllegalArgumentException("JWT_SECRET must decode to at least 64 bytes");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        if (request.username() == null || request.username().isBlank()
                || request.password() == null || request.password().isBlank()) {
            return unauthorized();
        }

        Account account = accounts.findByUsername(request.username().trim())
            .filter(Account::isEnabled)
            .filter(candidate -> passwordEncoder.matches(request.password(), candidate.getPasswordHash()))
            .orElse(null);
        if (account == null) {
            return unauthorized();
        }

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusSeconds(3600);
        String token = Jwts.builder()
            .subject(account.getId().toString())
            .claim("username", account.getUsername())
            .claim("displayName", account.getDisplayName())
            .claim("role", account.getRole().name())
            .issuedAt(Date.from(issuedAt))
            .expiration(Date.from(expiresAt))
            .signWith(signingKey, Jwts.SIG.HS512)
            .compact();

        return ResponseEntity.ok(new LoginResponse(
            token, "Bearer", 3600, account.getUsername(), account.getDisplayName(),
            account.getRole().name()));
    }

    private ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
            "error", "invalid_credentials",
            "message", "用户名或密码错误"));
    }

    public record LoginRequest(String username, String password) {
    }

    public record LoginResponse(String token, String tokenType, long expiresIn,
            String username, String displayName, String role) {
    }
}
