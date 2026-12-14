package com.sau.erp.stock.repository;

import com.sau.erp.stock.domain.DespatchLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface DespatchLineRepository extends JpaRepository<DespatchLine, Long> {

    @Query("select l from DespatchLine l join fetch l.despatch where l.id in :ids")
    List<DespatchLine> findWithDespatch(@Param("ids") Collection<Long> ids);
}
