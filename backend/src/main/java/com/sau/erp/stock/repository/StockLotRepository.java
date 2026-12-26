package com.sau.erp.stock.repository;

import com.sau.erp.stock.domain.StockLot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface StockLotRepository extends JpaRepository<StockLot, Long> {

    Optional<StockLot> findByProductIdAndLotNo(Long productId, String lotNo);

    /** Depoda miktarı kalan partiler, tarihi en yakın olan önce. */
    @Query("""
            select l from StockLot l where l.productId = :productId
              and (select coalesce(sum(m.quantity), 0) from StockMovement m
                   where m.lotId = l.id and m.warehouseId = :warehouseId) > 0
            order by l.expiryDate, l.id
            """)
    List<StockLot> findInStock(@Param("productId") Long productId, @Param("warehouseId") Long warehouseId);

    @Query("select coalesce(sum(m.quantity), 0) from StockMovement m where m.lotId = :lotId and m.warehouseId = :warehouseId")
    BigDecimal balance(@Param("lotId") Long lotId, @Param("warehouseId") Long warehouseId);

    /** Satış satırından çıkıp henüz iade edilmemiş miktarlar: [parti, miktar]. */
    @Query("""
            select m.lotId, -sum(m.quantity) from StockMovement m
            where m.lotId is not null and (m.invoiceLineId in :invoiceLineIds or m.despatchLineId = :despatchLineId)
            group by m.lotId having sum(m.quantity) < 0 order by m.lotId
            """)
    List<Object[]> stillSold(@Param("invoiceLineIds") Collection<Long> invoiceLineIds,
                             @Param("despatchLineId") Long despatchLineId);

    @Query("select l.id from InvoiceLine l where l.originalLineId = :lineId")
    List<Long> returnLinesOf(@Param("lineId") Long lineId);
}
