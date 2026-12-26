package com.sau.erp.trace;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * "Neden bu rakam?" izi (IZ-01, IZ-02): ekrandaki rakam ve onu oluşturan hareketler.
 *
 * @param unit         TRY veya ürünün birim kodu
 * @param displayed    ekranların gösterdiği rakam (ekranın kullandığı servisten)
 * @param total        hareketler tek tek toplanınca çıkan rakam
 * @param matches      ikisi kuruşu kuruşuna eşit mi
 * @param earlierCount listeye sığmayan eski hareket sayısı; toplamları earlierTotal ile hesaba katılır
 */
public record TraceDto(Kind kind, String title, String unit, BigDecimal displayed, BigDecimal total, boolean matches,
                       long earlierCount, BigDecimal earlierTotal, List<Line> lines) {

    public enum Kind { PARTY_BALANCE, STOCK, COST, MARGIN }

    static TraceDto of(Kind kind, String title, String unit, BigDecimal displayed, BigDecimal total,
                       long earlierCount, BigDecimal earlierTotal, List<Line> lines) {
        return new TraceDto(kind, title, unit, displayed, total, displayed.compareTo(total) == 0,
                earlierCount, earlierTotal, lines);
    }

    /**
     * @param amount  rakama etkisi (işaretli)
     * @param running bu satırdan sonraki rakam
     * @param detail  yalnızca maliyet ve kârda: tutarın nasıl hesaplandığı
     */
    public record Line(Long id, LocalDate date, String type, String description, BigDecimal amount, BigDecimal running,
                       Detail detail, Document document, String recordedBy, Instant recordedAt) {
    }

    /** Kârda net ve maliyet; maliyette girişin birim fiyatı. Maliyeti bilinmeyen satışta unitCost boştur. */
    public record Detail(BigDecimal quantity, BigDecimal unitCost, BigDecimal net, BigDecimal cost) {
    }

    /** @param restricted kullanıcının rolü bu belgeyi açamaz; numarası ve onaylayanı verilmez (IZ-02) */
    public record Document(DocumentType type, Long id, String number, String approvedBy, Instant approvedAt,
                           boolean restricted) {
    }

    public enum DocumentType { INVOICE, INBOX, PAYMENT, CHEQUE, DESPATCH, TRANSFER }
}
