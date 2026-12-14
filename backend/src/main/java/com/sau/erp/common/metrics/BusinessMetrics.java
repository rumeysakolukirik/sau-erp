package com.sau.erp.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * İş metrikleri (OpenTelemetry/OTLP ile dışa aktarılır). Teknik metriklerin (HTTP süreleri, JVM, bağlantı
 * havuzu) yanında iş göstergeleri: onaylanan faturalar, entegratör başarısı, tahsilat tutarları, gelen kutusu.
 * Adlar nokta ayrımlı; OTLP'de olduğu gibi, Prometheus'ta alt çizgiye çevrilir.
 */
@Component
public class BusinessMetrics {

    private final MeterRegistry registry;

    public BusinessMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void invoiceApproved(String documentKind, String invoiceType, BigDecimal payableTry) {
        Counter.builder("erp.invoice.approved").description("Onaylanan satış faturası sayısı")
                .tag("document_kind", documentKind).tag("invoice_type", invoiceType)
                .register(registry).increment();
        DistributionSummary.builder("erp.invoice.amount").description("Onaylanan fatura tutarı").baseUnit("TRY")
                .tag("invoice_type", invoiceType).register(registry).record(payableTry.doubleValue());
    }

    public void invoiceSent(boolean success) {
        Counter.builder("erp.invoice.sent").description("Entegratöre gönderim denemesi")
                .tag("result", success ? "success" : "failure").register(registry).increment();
    }

    public void payment(String direction, String method, BigDecimal amountTry) {
        Counter.builder("erp.payment.created").description("Tahsilat/ödeme fişi")
                .tag("direction", direction).tag("method", method).register(registry).increment();
        DistributionSummary.builder("erp.payment.amount").baseUnit("TRY").tag("direction", direction)
                .register(registry).record(amountTry.doubleValue());
    }

    public void inboxReceived(String source) {
        Counter.builder("erp.inbox.received").description("Gelen kutusuna düşen belge")
                .tag("source", source).register(registry).increment();
    }

    public void inboxDecided(String result) {
        Counter.builder("erp.inbox.decided").description("Gelen belge kararı")
                .tag("result", result).register(registry).increment();
    }

    public void stockShortage() {
        Counter.builder("erp.stock.insufficient").description("Yetersiz stok nedeniyle reddedilen çıkış")
                .register(registry).increment();
    }
}
