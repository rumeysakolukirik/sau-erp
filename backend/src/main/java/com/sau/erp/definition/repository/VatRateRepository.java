package com.sau.erp.definition.repository;

import com.sau.erp.definition.domain.VatRate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VatRateRepository extends JpaRepository<VatRate, Long> {

    List<VatRate> findAllByOrderByRateAsc();

    List<VatRate> findAllByActiveTrueOrderByRateAsc();
}
