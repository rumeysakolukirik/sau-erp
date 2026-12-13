package com.sau.erp.definition;

import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.definition.domain.UnitOfMeasure;
import com.sau.erp.definition.domain.VatRate;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.definition.repository.VatRateRepository;
import com.sau.erp.definition.service.DefinitionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Service katmanı unit testi: veritabanı yok, repository'ler mock. */
@ExtendWith(MockitoExtension.class)
class DefinitionServiceTest {

    @Mock UnitOfMeasureRepository unitRepository;
    @Mock VatRateRepository vatRateRepository;
    @Mock CurrencyRepository currencyRepository;

    @InjectMocks DefinitionService service;

    @Test
    void getUnit_bulunamazsa_NotFoundException_firlatir() {
        when(unitRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getUnit(99L))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("99")
                .extracting(e -> ((NotFoundException) e).code())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void getUnit_bulunursa_dto_doner() {
        when(unitRepository.findById(1L)).thenReturn(Optional.of(new UnitOfMeasure("ADET", "Adet", "C62")));

        var dto = service.getUnit(1L);

        assertThat(dto.code()).isEqualTo("ADET");
        assertThat(dto.ublCode()).isEqualTo("C62");
    }

    @Test
    void listVatRates_activeOnly_true_ise_yalnizca_aktifleri_sorgular() {
        when(vatRateRepository.findAllByActiveTrueOrderByRateAsc())
                .thenReturn(List.of(new VatRate(new BigDecimal("20.00"), "KDV %20")));

        var result = service.listVatRates(true);

        assertThat(result).hasSize(1);
        verify(vatRateRepository, never()).findAllByOrderByRateAsc();
    }
}
