package com.sau.erp.stock.repository;

import com.sau.erp.stock.domain.Despatch;
import com.sau.erp.stock.domain.DespatchDirection;
import com.sau.erp.stock.domain.DespatchStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;

public interface DespatchRepository extends JpaRepository<Despatch, Long> {

    boolean existsByDirectionAndPartyIdAndDespatchNo(DespatchDirection direction, Long partyId, String despatchNo);

    boolean existsByDirectionAndPartyIdAndDespatchNoAndIdNot(DespatchDirection direction, Long partyId,
                                                            String despatchNo, Long id);

    @Query("""
            select d from Despatch d
            where d.direction in :directions and d.status in :statuses
              and (:partyId = 0 or d.partyId = :partyId)
              and (:allWarehouses = true or d.warehouseId in :warehouseIds)
            """)
    Page<Despatch> search(@Param("directions") Collection<DespatchDirection> directions,
                          @Param("statuses") Collection<DespatchStatus> statuses,
                          @Param("partyId") long partyId,
                          @Param("allWarehouses") boolean allWarehouses,
                          @Param("warehouseIds") Collection<Long> warehouseIds,
                          Pageable pageable);

    @Query(value = "select nextval('despatch_out_no_seq')", nativeQuery = true)
    long nextOutNumber();
}
