package com.zjgsu.lby.user.controller;

import com.zjgsu.lby.user.dto.AccountResponse;
import com.zjgsu.lby.user.service.AccountService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final AccountService accountService;

    public UserController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public List<AccountResponse> findAll() {
        return accountService.findAll();
    }

    @GetMapping("/me")
    public Map<String, String> me(
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-Username", required = false) String username,
            @RequestHeader(name = "X-User-Role", required = false) String role,
            @RequestHeader(name = "X-Display-Name", required = false) String displayName) {
        if (userId == null || username == null || role == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing gateway identity headers");
        }
        return Map.of(
            "id", userId,
            "username", username,
            "displayName", displayName == null ? username : displayName,
            "role", role);
    }

    @PatchMapping("/{id}/disable")
    public AccountResponse disable(@PathVariable Long id,
            @RequestHeader(name = "X-User-Id", required = false) String currentUserId) {
        if (currentUserId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing gateway identity header");
        }
        return accountService.disable(id, currentUserId);
    }
}
