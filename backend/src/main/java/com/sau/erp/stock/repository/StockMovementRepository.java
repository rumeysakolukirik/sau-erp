package com.sau.erp.stock.repository;

import com.sau.erp.stock.domain.StockMovement;
import com.sau.erp.stock.dto.BelowMinDto;
import com.sau.erp.stock.dto.StockBalanceDto;
import com.sau.erp.stock.dto.StockMovementDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    @Query("""
            select coalesce(sum(m.quantity), 0) from StockMovement m
            where m.productId = :productId and m.warehouseId = :warehouseId
            """)
    BigDecimal balance(@Param("productId") Long productId, @Param("warehouseId") Long warehouseId);

    String BALANCE_SELECT = """
            select new com.sau.erp.stock.dto.StockBalanceDto(
                p.id, p.code, p.name, u.code, w.id, w.code, w.name, sum(m.quantity), p.minStock)
            from StockMovement m
              join Product p on p.id = m.productId
              join p.unit u
              join Warehouse w on w.id = m.warehouseId
            """;
    String BALANCE_GROUP = """
             group by p.id, p.code, p.name, u.code, w.id, w.code, w.name, p.minStock
             having sum(m.quantity) <> 0
             order by p.code, w.code
            """;

    @Query(BALANCE_SELECT + BALANCE_GROUP)
    List<StockBalanceDto> balances();

    @Query(BALANCE_SELECT + " where m.warehouseId = :warehouseId " + BALANCE_GROUP)
    List<StockBalanceDto> balancesByWarehouse(@Param("warehouseId") Long warehouseId);

    @Query(BALANCE_SELECT + " where m.productId = :productId " + BALANCE_GROUP)
    List<StockBalanceDto> balancesByProduct(@Param("productId") Long productId);

    /** Minimum stok altındaki aktif, stok takipli ürünler (tüm depolar toplamı; hiç hareketi olmayanlar dahil). */
    @Query("""
            select new com.sau.erp.stock.dto.BelowMinDto(p.id, p.code, p.name, u.code, p.minStock, coalesce(sum(m.quantity), 0))
            from Product p
              join p.unit u
              left join StockMovement m on m.productId = p.id
            where p.trackStock = true and p.active = true and p.minStock is not null
            group by p.id, p.code, p.name, u.code, p.minStock
            having coalesce(sum(m.quantity), 0) < p.minStock
            order by p.code
            """)
    List<BelowMinDto> belowMinimum();

    String MOVEMENT_SELECT = """
            select new com.sau.erp.stock.dto.StockMovementDto(
                m.id, m.movementDate, m.movementType, m.productId, p.code, p.name,
                m.warehouseId, w.code, m.quantity, m.unitCost, m.description, m.despatchLineId, m.transferGroup, l.lotNo, l.expiryDate)
            from StockMovement m
              join Product p on p.id = m.productId
              join Warehouse w on w.id = m.warehouseId
              left join StockLot l on l.id = m.lotId
            """;

    /** Bölge müdürü ve şube çalışanı ürünün yalnızca kendi depolarındaki hareketlerini görür. */
    @Query(value = MOVEMENT_SELECT + " where m.productId = :productId and m.warehouseId in :warehouseIds"
            + " order by m.movementDate desc, m.id desc",
            countQuery = "select count(m) from StockMovement m where m.productId = :productId and m.warehouseId in :warehouseIds")
    Page<StockMovementDto> movementsOfProductIn(@Param("productId") Long productId,
                                                @Param("warehouseIds") Collection<Long> warehouseIds, Pageable pageable);

    @Query(value = MOVEMENT_SELECT + " where m.productId = :productId order by m.movementDate desc, m.id desc",
            countQuery = "select count(m) from StockMovement m where m.productId = :productId")
    Page<StockMovementDto> movementsOfProduct(@Param("productId") Long productId, Pageable pageable);

    @Query(value = MOVEMENT_SELECT + " where m.warehouseId = :warehouseId order by m.movementDate desc, m.id desc",
            countQuery = "select count(m) from StockMovement m where m.warehouseId = :warehouseId")
    Page<StockMovementDto> movementsOfWarehouse(@Param("warehouseId") Long warehouseId, Pageable pageable);

    List<StockMovement> findByDespatchLineIdInAndReversalOfIdIsNull(Collection<Long> despatchLineIds);

    List<StockMovement> findByInvoiceLineIdInAndReversalOfIdIsNull(Collection<Long> invoiceLineIds);
}
