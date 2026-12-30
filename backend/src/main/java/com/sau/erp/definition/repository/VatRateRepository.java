package com.sau.erp.definition.repository;

import com.sau.erp.definition.domain.VatRate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface VatRateRepository extends JpaRepository<VatRate, Long> {

    List<VatRate> findAllByOrderByRateAsc();

    List<VatRate> findAllByActiveTrueOrderByRateAsc();

    Optional<VatRate> findByRate(BigDecimal rate);

    /** Oranı kilitleyerek okur; orana yeni ürün bağlayan işlemler de bekler. */
    @Query(value = "select * from vat_rate where id = :id for update", nativeQuery = true)
    Optional<VatRate> findForUpdate(@Param("id") Long id);
}
