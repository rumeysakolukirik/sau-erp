package com.sau.erp.party.einvoice;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.integrator.IntegratorPermanentException;
import com.sau.erp.common.integrator.IntegratorUnavailableException;
import com.sau.erp.party.service.PartyService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

/**
 * Carinin e-Fatura mükellefiyetini sorgular ve cari karta yazar (CAR-04). Sorgu veritabanı işleminin dışındadır.
 * Yanıt alınamazsa "mükellef değil" sayılmaz: kartta önceki sonuç kalır, çağıran hata alır (ENT-04).
 */
@Service
public class TaxpayerStatusService {

    private static final Logger log = LogManager.getLogger(TaxpayerStatusService.class);

    /** Sorgunun hangi cari ve vergi numarası için yapıldığını da taşır; onay sırasında değişmediği denetlenir. */
    public record TaxpayerStatus(Long partyId, String taxId, boolean registered, String alias, Instant checkedAt) {
    }

    private final PartyService parties;
    private final EInvoiceRegistryClient registry;

    public TaxpayerStatusService(PartyService parties, EInvoiceRegistryClient registry) {
        this.parties = parties;
        this.registry = registry;
    }

    public TaxpayerStatus query(Long partyId) {
        String taxId = parties.taxIdOf(partyId);
        Optional<String> alias;
        try {
            alias = registry.findAlias(taxId);
        } catch (IntegratorUnavailableException e) {
            log.warn("Mükellefiyet sorgulanamadı: cari id={} {}", partyId, e.getMessage());
            throw new BusinessException("Alıcının e-Fatura mükellefiyeti şu an sorgulanamadı; biraz sonra yeniden deneyin (ENT-04)");
        } catch (IntegratorPermanentException e) {
            log.error("Mükellefiyet sorgusu reddedildi: {}", e.getMessage());
            throw new BusinessException("Alıcının e-Fatura mükellefiyeti sorgulanamadı: " + e.getMessage());
        }
        TaxpayerStatus status = new TaxpayerStatus(partyId, taxId, alias.isPresent(), alias.orElse(null), Instant.now());
        parties.recordEInvoiceStatus(status);
        return status;
    }
}
