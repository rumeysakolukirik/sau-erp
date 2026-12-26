package com.sau.erp.definition.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/** Günlük kurun geldiği yer. Bugün TCMB; başka bir kaynak bu arayüzle eklenir. */
public interface ExchangeRateSource {

    /** Kaynağın açıkladığı günlük kurlar: para birimi kodu → 1 birimin TL karşılığı. */
    record DailyRates(LocalDate date, Map<String, Rate> rates) {
    }

    record Rate(BigDecimal buying, BigDecimal selling) {
    }

    /** O gün kur açıklanmadıysa (tatil veya henüz erken) boş döner. */
    Optional<DailyRates> fetch(LocalDate day);

    /** Kaynağa bağlanılamadı veya süresinde yanıt gelmedi. */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Yanıt geldi ama kur dosyası olarak okunamadı. */
    class UnreadableException extends RuntimeException {
        public UnreadableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
