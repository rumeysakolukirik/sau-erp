package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.Reconciliation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ReconciliationRepository extends JpaRepository<Reconciliation, Long> {

    List<Reconciliation> findByPartyIdOrderByPeriodEndDesc(Long partyId);

    boolean existsByPartyIdAndPeriodEndAndCurrencyCode(Long partyId, LocalDate periodEnd, String currencyCode);
}
