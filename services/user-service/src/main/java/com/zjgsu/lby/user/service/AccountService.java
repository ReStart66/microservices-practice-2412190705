package com.zjgsu.lby.user.service;

import com.zjgsu.lby.user.dto.AccountResponse;
import com.zjgsu.lby.user.exception.BusinessRuleException;
import com.zjgsu.lby.user.exception.ResourceNotFoundException;
import com.zjgsu.lby.user.model.Account;
import com.zjgsu.lby.user.repository.AccountRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final AccountRepository accounts;

    public AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> findAll() {
        return accounts.findAllByOrderByUsernameAsc().stream().map(AccountResponse::from).toList();
    }

    @Transactional
    public AccountResponse disable(Long id, String currentUserId) {
        Account account = accounts.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("账号不存在: " + id));
        if (id.toString().equals(currentUserId)) {
            throw new BusinessRuleException("不能停用当前登录账号");
        }
        if (account.getRole() == Account.Role.ADMIN && account.isEnabled()
                && accounts.countByRoleAndEnabledTrue(Account.Role.ADMIN) <= 1) {
            throw new BusinessRuleException("不能停用最后一个启用的管理员账号");
        }
        account.disable();
        return AccountResponse.from(accounts.save(account));
    }
}
