package com.sau.erp.radar;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Bir kuralın bulduğu durum. Kanıt belgesi (docType, docId, docNo) zorunludur (RAD-03).
 *
 * @param key      aynı durumun değişmeyen anahtarı (RAD-04)
 * @param dueDate  yasal son gün; yoksa null (parametredeki çözme süresi kullanılır)
 * @param watching yalnızca izlensin, bulgu sayılmasın (RAD-07)
 */
record Detection(RadarRule rule, String key, DocType docType, long docId, String docNo, Long partyId,
                 BigDecimal amountTry, String detail, LocalDate dueDate, boolean watching) {

    enum DocType {
        DESPATCH("/irsaliyeler/"), INVOICE("/faturalar/"), INBOX("/gelen-kutusu/"), PAYMENT("/finans/fisler/"),
        PRODUCT("/stok/urunler/"), LOT("/stok/partiler?parti=");

        private final String path;

        DocType(String path) {
            this.path = path;
        }

        String link(long id) {
            return path + id;
        }
    }

    Detection {
        if (docType == null || docNo == null || docNo.isBlank()) {
            throw new IllegalArgumentException("Kanıt belgesi olmayan bulgu açılamaz: " + key);
        }
    }
}
