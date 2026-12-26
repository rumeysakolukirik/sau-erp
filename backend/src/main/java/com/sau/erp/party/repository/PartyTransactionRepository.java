package com.sau.erp.party.repository;

import com.sau.erp.party.domain.PartyTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface PartyTransactionRepository extends JpaRepository<PartyTransaction, Long> {

    /** TL karşılığı bakiye: pozitif = cari bize borçlu, negatif = biz cariye borçluyuz. */
    @Query("select coalesce(sum(t.debitTry - t.creditTry), 0) from PartyTransaction t where t.partyId = :partyId")
    BigDecimal balanceTry(@Param("partyId") Long partyId);

    @Query("""
            select coalesce(sum(t.debitTry - t.creditTry), 0) from PartyTransaction t
            where t.partyId = :partyId and t.txnDate < :before
            """)
    BigDecimal balanceTryBefore(@Param("partyId") Long partyId, @Param("before") LocalDate before);

    boolean existsByReversalOfId(Long id);

    List<PartyTransaction> findByInvoiceIdAndSourceTypeNot(Long invoiceId,
                                                           com.sau.erp.party.domain.TransactionSource excluded);

    /** Fişin henüz ters çevrilmemiş hareketleri; kaldırılan kapamanın kur farkı ikinci kez ters çevrilmez. */
    @Query("""
            select t from PartyTransaction t
            where t.paymentId = :paymentId and t.reversalOfId is null
              and not exists (select r.id from PartyTransaction r where r.reversalOfId = t.id)
            order by t.id
            """)
    List<PartyTransaction> findUnreversedByPaymentId(@Param("paymentId") Long paymentId);

    @Query("""
            select coalesce(sum(t.debitTry - t.creditTry), 0) from PartyTransaction t
            where t.partyId = :partyId and t.txnDate <= :asOf
            """)
    BigDecimal balanceTryAsOf(@Param("partyId") Long partyId, @Param("asOf") LocalDate asOf);

    List<PartyTransaction> findByPartyIdAndTxnDateBetweenOrderByTxnDateAscIdAsc(Long partyId, LocalDate from, LocalDate to);
}
