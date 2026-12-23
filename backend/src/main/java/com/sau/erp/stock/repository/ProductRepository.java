package com.sau.erp.stock.repository;

import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.ProductType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByBarcode(String barcode);

    java.util.Optional<Product> findFirstByCodeOrBarcode(String code, String barcode);

    boolean existsByBarcodeAndIdNot(String barcode, Long id);

    /** Stok çıkışında aynı ürün için eşzamanlı onayları sıraya sokar (negatif stok kontrolü, BR-14). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);

    @Query(value = """
            select p from Product p join fetch p.unit join fetch p.vatRate
            where p.productType in :types
              and p.active in :actives
              and (lower(p.code) like :q escape '!' or lower(p.name) like :q escape '!' or coalesce(p.barcode, '') like :q escape '!')
            """,
            countQuery = """
            select count(p) from Product p
            where p.productType in :types
              and p.active in :actives
              and (lower(p.code) like :q escape '!' or lower(p.name) like :q escape '!' or coalesce(p.barcode, '') like :q escape '!')
            """)
    Page<Product> search(@Param("types") Collection<ProductType> types,
                         @Param("actives") Collection<Boolean> actives,
                         @Param("q") String q,
                         Pageable pageable);
}
