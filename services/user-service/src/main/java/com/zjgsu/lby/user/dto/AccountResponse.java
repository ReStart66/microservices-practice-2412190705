package com.zjgsu.lby.user.dto;

import com.zjgsu.lby.user.model.Account;
import java.time.Instant;

public record AccountResponse(Long id, String username, String displayName,
                              Account.Role role, boolean enabled,
                              Instant createdAt, Instant disabledAt) {
    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getUsername(), account.getDisplayName(),
            account.getRole(), account.isEnabled(), account.getCreatedAt(), account.getDisabledAt());
    }
}
