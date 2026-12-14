package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.Cheque;
import com.sau.erp.finance.domain.ChequeDirection;
import com.sau.erp.finance.domain.ChequeStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;

public interface ChequeRepository extends JpaRepository<Cheque, Long> {

    @Query("""
            select c from Cheque c
            where c.direction in :directions and c.status in :statuses and c.dueDate <= :dueBefore
              and (:partyId = 0 or c.partyId = :partyId)
            """)
    Page<Cheque> search(@Param("directions") Collection<ChequeDirection> directions,
                        @Param("statuses") Collection<ChequeStatus> statuses,
                        @Param("dueBefore") LocalDate dueBefore,
                        @Param("partyId") long partyId, Pageable pageable);
}
