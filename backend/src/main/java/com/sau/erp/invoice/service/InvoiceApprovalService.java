package com.sau.erp.invoice.service;

import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.party.einvoice.TaxpayerStatusService;
import org.springframework.stereotype.Service;

/**
 * Fatura onayının giriş noktası (BR-06). Alıcının mükellefiyeti dış servisten, onay işlemi başlamadan sorgulanır:
 * yavaş bir yanıt fatura serisinin kilidini ve veritabanı bağlantısını tutmaz. Servise ulaşılamazsa onay hiç başlamaz;
 * fatura taslak kalır, numara almaz ve yanlışlıkla e-Arşiv kesilmez.
 */
@Service
public class InvoiceApprovalService {

    private final InvoiceService invoices;
    private final InvoiceLifecycleService lifecycle;
    private final TaxpayerStatusService taxpayers;

    public InvoiceApprovalService(InvoiceService invoices, InvoiceLifecycleService lifecycle,
                                  TaxpayerStatusService taxpayers) {
        this.invoices = invoices;
        this.lifecycle = lifecycle;
        this.taxpayers = taxpayers;
    }

    public InvoiceDetailDto approve(Long id) {
        Invoice inv = invoices.find(id);
        InvoiceService.requireDraft(inv);
        return lifecycle.approve(id, taxpayers.query(inv.getPartyId()));
    }
}
