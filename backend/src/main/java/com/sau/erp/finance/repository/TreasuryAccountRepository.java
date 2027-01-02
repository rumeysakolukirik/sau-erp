package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.TreasuryAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TreasuryAccountRepository extends JpaRepository<TreasuryAccount, Long> {

    /** Aynı kasadan yapılan çıkışları sıraya sokar; kilit işlem bitince kalkar. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a.id from TreasuryAccount a where a.id = :id")
    Long lock(@Param("id") Long id);

    List<TreasuryAccount> findAllByOrderByAccountTypeAscCodeAsc();

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByIban(String iban);

    boolean existsByIbanAndIdNot(String iban, Long id);
}
