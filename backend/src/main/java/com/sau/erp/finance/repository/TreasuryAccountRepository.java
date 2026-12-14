package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.TreasuryAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TreasuryAccountRepository extends JpaRepository<TreasuryAccount, Long> {

    List<TreasuryAccount> findAllByOrderByAccountTypeAscCodeAsc();

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByIban(String iban);

    boolean existsByIbanAndIdNot(String iban, Long id);
}
