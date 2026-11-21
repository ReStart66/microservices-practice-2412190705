package com.zjgsu.lby.user.config;

import com.zjgsu.lby.user.model.Account;
import com.zjgsu.lby.user.model.Account.Role;
import com.zjgsu.lby.user.repository.AccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class DemoAccounts {
    private static final Logger log = LoggerFactory.getLogger(DemoAccounts.class);

    @Bean
    CommandLineRunner initializeAccounts(AccountRepository accounts, PasswordEncoder encoder,
            @Value("${DEMO_ADMIN_PASSWORD:}") String adminPassword,
            @Value("${DEMO_ADVISOR_PASSWORD:}") String advisorPassword) {
        return args -> {
            createIfConfigured(accounts, encoder, "admin", "系统管理员", Role.ADMIN, adminPassword);
            createIfConfigured(accounts, encoder, "advisor", "服务顾问", Role.SERVICE_ADVISOR, advisorPassword);
        };
    }

    private void createIfConfigured(AccountRepository accounts, PasswordEncoder encoder,
            String username, String displayName, Role role, String password) {
        if (password == null || password.isBlank()) {
            log.warn("Skip demo account '{}': password environment variable is not set", username);
            return;
        }
        if (accounts.findByUsername(username).isEmpty()) {
            accounts.save(new Account(username, encoder.encode(password), role, displayName));
            log.info("Created demo account '{}' with role {}", username, role);
        }
    }
}
