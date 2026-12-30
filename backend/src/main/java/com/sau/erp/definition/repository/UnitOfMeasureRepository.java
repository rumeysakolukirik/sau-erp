package com.sau.erp.definition.repository;

import com.sau.erp.definition.domain.UnitOfMeasure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UnitOfMeasureRepository extends JpaRepository<UnitOfMeasure, Long> {

    List<UnitOfMeasure> findAllByOrderByCodeAsc();

    /** Gelen belgede UBL kodunun karşılığı: aynı kodlu iki birimden aktif olan önce gelir. */
    List<UnitOfMeasure> findAllByOrderByActiveDescIdAsc();

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    boolean existsByUblCodeAndIdNot(String ublCode, Long id);

    /**
     * Birimi kilitleyerek okur. FOR UPDATE, birime yeni ürün veya satır bağlayan işlemleri de bekletir (yabancı anahtar
     * denetimi satırı kilitler); "kullanılmış mı" sorusunun cevabı işlem bitene kadar değişmez.
     */
    @Query(value = "select * from unit where id = :id for update", nativeQuery = true)
    Optional<UnitOfMeasure> findForUpdate(@Param("id") Long id);
}
