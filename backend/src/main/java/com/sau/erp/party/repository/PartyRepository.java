package com.sau.erp.party.repository;

import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.PartyRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PartyRepository extends JpaRepository<Party, Long> {

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    Optional<Party> findFirstByTaxId(String taxId);

    Optional<Party> findFirstByTaxIdAndIdNot(String taxId, Long id);

    /** Kartında bu e-posta adresi yazılı aktif tedarikçiler (EPS-04). Adres küçük harfle verilir. */
    @Query("""
            select p from Party p
            where p.active = true and lower(trim(p.email)) = :email
              and p.partyRole in (com.sau.erp.party.domain.PartyRole.SUPPLIER, com.sau.erp.party.domain.PartyRole.BOTH)
            """)
    List<Party> findActiveSuppliersByEmail(@Param("email") String email);

    /** q: {@link com.sau.erp.common.text.SearchPatterns#contains} deseni; boş arama için "%". */
    @Query("""
            select p from Party p
            where p.partyRole in :roles
              and p.active in :actives
              and (lower(p.code) like :q escape '!'
                   or lower(coalesce(p.title, '')) like :q escape '!'
                   or lower(concat(coalesce(p.firstName, ''), ' ', coalesce(p.lastName, ''))) like :q escape '!'
                   or p.taxId like :q escape '!')
            """)
    Page<Party> search(@Param("roles") Collection<PartyRole> roles,
                       @Param("actives") Collection<Boolean> actives,
                       @Param("q") String q,
                       Pageable pageable);
}
