package com.zjgsu.lby.user.controller;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zjgsu.lby.user.model.Account;
import com.zjgsu.lby.user.repository.AccountRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AuthControllerTest {
    private final byte[] keyBytes = "0123456789012345678901234567890101234567890123456789012345678901"
        .getBytes(StandardCharsets.UTF_8);
    private final String secret = Base64.getEncoder().encodeToString(keyBytes);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final String adminPassword = UUID.randomUUID().toString();
    private final String advisorPassword = UUID.randomUUID().toString();
    private AccountRepository accounts;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        accounts = org.mockito.Mockito.mock(AccountRepository.class);
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(accounts, encoder, secret)).build();
    }

    @Test
    void logsInAndIssuesRoleToken() throws Exception {
        Account advisor = new Account("advisor", encoder.encode(advisorPassword),
            Account.Role.SERVICE_ADVISOR, "服务顾问");
        ReflectionTestUtils.setField(advisor, "id", 7L);
        given(accounts.findByUsername("advisor")).willReturn(Optional.of(advisor));

        String response = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"advisor\",\"password\":\"" + advisorPassword + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.role").value("SERVICE_ADVISOR"))
            .andReturn().getResponse().getContentAsString();

        String token = response.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");
        String role = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(keyBytes)).build()
            .parseSignedClaims(token).getPayload().get("role", String.class);
        org.junit.jupiter.api.Assertions.assertEquals("SERVICE_ADVISOR", role);
    }

    @Test
    void rejectsWrongPassword() throws Exception {
        Account admin = new Account("admin", encoder.encode(adminPassword),
            Account.Role.ADMIN, "系统管理员");
        given(accounts.findByUsername("admin")).willReturn(Optional.of(admin));

        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"" + adminPassword + "-wrong\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("invalid_credentials"));
    }
}
