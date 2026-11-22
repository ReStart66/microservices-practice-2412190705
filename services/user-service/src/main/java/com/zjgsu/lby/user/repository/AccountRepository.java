package com.zjgsu.lby.user.repository;

import com.zjgsu.lby.user.model.Account;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByUsername(String username);
    List<Account> findAllByOrderByUsernameAsc();
    long countByRoleAndEnabledTrue(Account.Role role);
}
