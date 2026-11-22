package com.zjgsu.lby.user.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.zjgsu.lby.user.exception.BusinessRuleException;
import com.zjgsu.lby.user.model.Account;
import com.zjgsu.lby.user.repository.AccountRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AccountServiceTest {
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountService service = new AccountService(accounts);

    @Test
    void disablesAnotherAccount() {
        Account advisor = new Account("advisor", "hash", Account.Role.SERVICE_ADVISOR, "顾问");
        ReflectionTestUtils.setField(advisor, "id", 2L);
        given(accounts.findById(2L)).willReturn(Optional.of(advisor));
        given(accounts.save(advisor)).willReturn(advisor);

        assertFalse(service.disable(2L, "1").enabled());
        assertFalse(advisor.isEnabled());
    }

    @Test
    void refusesSelfDisableAndLastAdminDisable() {
        Account admin = new Account("admin", "hash", Account.Role.ADMIN, "管理员");
        ReflectionTestUtils.setField(admin, "id", 1L);
        given(accounts.findById(1L)).willReturn(Optional.of(admin));

        assertThrows(BusinessRuleException.class, () -> service.disable(1L, "1"));
        assertThrows(BusinessRuleException.class, () -> service.disable(1L, "99"));
    }
}
