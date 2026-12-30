package com.sau.erp.definition.repository;

import com.sau.erp.definition.domain.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {

    /** Geçerli şirket bilgisi: en son eklenen sürüm. */
    Optional<Company> findFirstByOrderByIdDesc();

    @Query(value = "select company_id from invoice where id = :id", nativeQuery = true)
    Long companyIdOfInvoice(@Param("id") Long id);

    @Query(value = "select company_id from branch_transfer where id = :id", nativeQuery = true)
    Long companyIdOfTransfer(@Param("id") Long id);
}
