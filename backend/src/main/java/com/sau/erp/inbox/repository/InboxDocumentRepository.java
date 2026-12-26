package com.sau.erp.inbox.repository;

import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxSource;
import com.sau.erp.inbox.domain.InboxStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InboxDocumentRepository extends JpaRepository<InboxDocument, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from InboxDocument d where d.id = :id")
    Optional<InboxDocument> findByIdForUpdate(@Param("id") Long id);

    boolean existsByEttn(UUID ettn);

    Optional<InboxDocument> findByEttn(UUID ettn);

    /** Aynı gönderenden aynı numaralı, reddedilmemiş başka belge (BR-12). */
    @Query("""
            select count(d) > 0 from InboxDocument d
            where d.id <> :selfId and d.senderTaxId = :taxId and d.invoiceNo = :invoiceNo
              and d.status <> com.sau.erp.inbox.domain.InboxStatus.REJECTED
            """)
    boolean existsDuplicate(@Param("selfId") long selfId, @Param("taxId") String taxId,
                            @Param("invoiceNo") String invoiceNo);

    @Query("""
            select d from InboxDocument d
            where d.status in :statuses and d.source in :sources
              and (:assignedTo = 0 or d.assignedTo = :assignedTo)
            """)
    Page<InboxDocument> search(@Param("statuses") Collection<InboxStatus> statuses,
                               @Param("sources") Collection<InboxSource> sources,
                               @Param("assignedTo") long assignedTo,
                               Pageable pageable);

    /** Yanıt süresi dolmuş, hâlâ açık ticari faturalar (BR-11: kabul edilmiş sayılır). */
    @Query("""
            select d.id from InboxDocument d
            where d.profile = 'TICARIFATURA' and d.responseDeadline < :today
              and d.status in (com.sau.erp.inbox.domain.InboxStatus.NEW,
                               com.sau.erp.inbox.domain.InboxStatus.IN_REVIEW,
                               com.sau.erp.inbox.domain.InboxStatus.PENDING_APPROVAL)
            order by d.id
            """)
    List<Long> findExpiredCommercial(@Param("today") LocalDate today);

    /** Yanıt süresi dolmak üzere olan açık belgeler (AKS-01 hatırlatması). */
    @Query("""
            select d.id from InboxDocument d
            where d.responseDeadline between :today and :until
              and d.status in (com.sau.erp.inbox.domain.InboxStatus.NEW,
                               com.sau.erp.inbox.domain.InboxStatus.IN_REVIEW,
                               com.sau.erp.inbox.domain.InboxStatus.PENDING_APPROVAL)
            order by d.id
            """)
    List<Long> findDueSoon(@Param("today") LocalDate today, @Param("until") LocalDate until);
}
