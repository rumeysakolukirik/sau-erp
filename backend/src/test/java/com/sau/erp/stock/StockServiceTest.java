package com.sau.erp.stock;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.definition.domain.UnitOfMeasure;
import com.sau.erp.definition.domain.VatRate;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.ProductType;
import com.sau.erp.stock.repository.ProductRepository;
import com.sau.erp.stock.repository.StockMovementRepository;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.stock.service.BranchScope;
import com.sau.erp.stock.service.LotService;
import com.sau.erp.stock.service.StockService;
import com.sau.erp.stock.service.WarehouseService;
import com.sau.erp.user.service.CurrentUserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Negatif stok kontrolü (BR-14) unit testi. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StockServiceTest {

    @Mock StockMovementRepository movementRepository;
    @Mock ProductRepository productRepository;
    @Mock ProductService productService;
    @Mock WarehouseService warehouseService;
    @Mock ParameterService parameters;
    @Mock CurrentUserService currentUser;
    @Mock AuditService audit;
    @Mock com.sau.erp.common.metrics.BusinessMetrics metrics;

    @Mock LotService lots;
    @Mock BranchScope scope;

    @InjectMocks StockService service;

    /** Kaydedilmemiş ürün: kimliği (id) null olduğundan eşleştiricilerde any() kullanılır. */
    private static Product product(ProductType type) {
        Product p = new Product("P1", 1L);
        p.apply("P1", "Vida", type, new UnitOfMeasure("ADET", "Adet", "C62"),
                new VatRate(new BigDecimal("20"), "KDV %20"), null, null, null, "TRY", true, null, null, null);
        return p;
    }

    @Test
    void depodaki_miktardan_fazla_cikis_engellenir() {
        when(parameters.getBoolean(eq(ParameterService.STOCK_ALLOW_NEGATIVE), eq(false))).thenReturn(false);
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product(ProductType.GOODS)));
        when(movementRepository.balance(any(), eq(9L))).thenReturn(new BigDecimal("3"));

        assertThatThrownBy(() -> service.ensureAvailable(Map.of(5L, new BigDecimal("4")), 9L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Yetersiz stok")
                .hasMessageContaining("3 ADET var, 4 isteniyor");
    }

    @Test
    void yeterli_stokta_hata_vermez() {
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product(ProductType.GOODS)));
        when(movementRepository.balance(any(), eq(9L))).thenReturn(new BigDecimal("4.0000"));

        assertThatCode(() -> service.ensureAvailable(Map.of(5L, new BigDecimal("4")), 9L)).doesNotThrowAnyException();
    }

    @Test
    void negatif_stoga_izin_parametresi_acikken_kontrol_yapilmaz() {
        when(parameters.getBoolean(eq(ParameterService.STOCK_ALLOW_NEGATIVE), eq(false))).thenReturn(true);

        assertThatCode(() -> service.ensureAvailable(Map.of(5L, new BigDecimal("1000")), 9L)).doesNotThrowAnyException();
        verify(productRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void hizmet_urunu_stok_kontrolune_girmez() {
        when(productRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(product(ProductType.SERVICE)));

        assertThatCode(() -> service.ensureAvailable(Map.of(7L, new BigDecimal("10")), 9L)).doesNotThrowAnyException();
        verify(movementRepository, never()).balance(any(), any());
    }
}
