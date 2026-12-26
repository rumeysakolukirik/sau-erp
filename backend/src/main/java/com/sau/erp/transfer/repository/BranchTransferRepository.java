package com.sau.erp.transfer.repository;

import com.sau.erp.transfer.domain.BranchTransfer;
import com.sau.erp.transfer.domain.TransferOrigin;
import com.sau.erp.transfer.domain.TransferStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BranchTransferRepository extends JpaRepository<BranchTransfer, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from BranchTransfer t where t.id = :id")
    Optional<BranchTransfer> findByIdForUpdate(@Param("id") Long id);

    List<BranchTransfer> findByStatusInOrderByIdDesc(Collection<TransferStatus> statuses, Limit limit);

    List<BranchTransfer> findByOriginAndStatusIn(TransferOrigin origin, Collection<TransferStatus> statuses);

    /** Bölge müdürünün süresi içinde yanıtlamadığı öneriler (AKS-02). */
    @Query("select t.id from BranchTransfer t where t.status = com.sau.erp.transfer.domain.TransferStatus.PROPOSED "
            + "and t.escalatedAt is null and t.createdAt < :before order by t.id")
    List<Long> findOverdue(@Param("before") Instant before);

    @Query(value = "select nextval('branch_transfer_no_seq')", nativeQuery = true)
    long nextNumber();
}
