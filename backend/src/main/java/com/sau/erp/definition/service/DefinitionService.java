package com.sau.erp.definition.service;

import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.definition.dto.CurrencyDto;
import com.sau.erp.definition.dto.UnitDto;
import com.sau.erp.definition.dto.VatRateDto;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.definition.repository.VatRateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Ortak tanımlar (birim, KDV oranı, para birimi) için iş katmanı. */
@Service
@Transactional(readOnly = true)
public class DefinitionService {

    private final UnitOfMeasureRepository unitRepository;
    private final VatRateRepository vatRateRepository;
    private final CurrencyRepository currencyRepository;

    public DefinitionService(UnitOfMeasureRepository unitRepository,
                             VatRateRepository vatRateRepository,
                             CurrencyRepository currencyRepository) {
        this.unitRepository = unitRepository;
        this.vatRateRepository = vatRateRepository;
        this.currencyRepository = currencyRepository;
    }

    public List<UnitDto> listUnits() {
        return unitRepository.findAllByOrderByCodeAsc().stream().map(UnitDto::from).toList();
    }

    public UnitDto getUnit(Long id) {
        return unitRepository.findById(id)
                .map(UnitDto::from)
                .orElseThrow(() -> new NotFoundException("Birim", id));
    }

    public List<VatRateDto> listVatRates(boolean activeOnly) {
        var rates = activeOnly
                ? vatRateRepository.findAllByActiveTrueOrderByRateAsc()
                : vatRateRepository.findAllByOrderByRateAsc();
        return rates.stream().map(VatRateDto::from).toList();
    }

    public List<CurrencyDto> listCurrencies() {
        return currencyRepository.findAllByOrderByCodeAsc().stream().map(CurrencyDto::from).toList();
    }
}
