package com.sau.erp.definition.service;

import com.sau.erp.definition.dto.ExchangeRateDto;
import com.sau.erp.definition.service.ExchangeRateSource.DailyRates;
import com.sau.erp.definition.service.ExchangeRateSource.UnavailableException;
import com.sau.erp.definition.service.ExchangeRateSource.UnreadableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Günlük döviz kuru: kaynaktan alır, exchange_rate tablosunda saklar, belge tarihine göre önerir. Kur yalnızca öneridir;
 * kaynak kapalıyken de belge elle yazılan kurla kaydedilir.
 */
@Service
public class ExchangeRateService {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateService.class);
    /** En uzun bayram tatili artı hafta sonları. Bundan eski kur önerilmez, eksik günler de bu kadar geriye tamamlanır. */
    static final int MAX_AGE_DAYS = 10;

    private final JdbcTemplate jdbc;
    private final ExchangeRateSource source;

    public ExchangeRateService(JdbcTemplate jdbc, ExchangeRateSource source) {
        this.jdbc = jdbc;
        this.source = source;
    }

    /**
     * Son günlerin eksik kurlarını tamamlar, yazılan satır sayısını döner. Kaynağa ulaşılamazsa hata fırlatmaz: log'a
     * uyarı yazar ve sonraki çalışmaya bırakır. Ağ beklenirken veritabanı işlemi açık tutulmaz.
     */
    public int refresh(LocalDate today) {
        int written = 0;
        for (LocalDate day = today.minusDays(MAX_AGE_DAYS); !day.isAfter(today); day = day.plusDays(1)) {
            if (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY || complete(day)) {
                continue;
            }
            try {
                written += source.fetch(day).map(this::store).orElse(0);
            } catch (UnavailableException e) {
                log.warn("Döviz kuru alınamadı, elle giriş açık: {}", e.getMessage());
                break;
            } catch (UnreadableException e) {
                log.warn("{} gününün kuru atlandı: {}", day, e.getMessage());
            }
        }
        if (written > 0) {
            log.info("{} döviz kuru kaydedildi", written);
        }
        return written;
    }

    /** Belge tarihinden önce açıklanan son döviz alış kuru; TL'de, bilinmeyen birimde ve kur eskiyse boş. */
    public Optional<ExchangeRateDto> suggest(String currencyCode, LocalDate documentDate) {
        List<ExchangeRateDto> found = jdbc.query("""
                SELECT currency_code, rate_date, buying_rate FROM exchange_rate
                WHERE currency_code = ? AND rate_date < ? AND rate_date >= ?
                ORDER BY rate_date DESC LIMIT 1
                """, (rs, i) -> new ExchangeRateDto(rs.getString("currency_code"),
                rs.getObject("rate_date", LocalDate.class), rs.getBigDecimal("buying_rate").stripTrailingZeros()),
                currencyCode, documentDate, documentDate.minusDays(MAX_AGE_DAYS));
        return found.stream().findFirst();
    }

    private boolean complete(LocalDate day) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT NOT EXISTS (SELECT 1 FROM currency c WHERE c.code <> 'TRY' AND NOT EXISTS (
                    SELECT 1 FROM exchange_rate r WHERE r.currency_code = c.code AND r.rate_date = ?))
                """, Boolean.class, day));
    }

    /** Yalnızca tanımlı para birimleri yazılır. İki kopya aynı günü birlikte yazarsa ikincisi sessizce geçilir. */
    private int store(DailyRates daily) {
        int written = 0;
        for (String code : jdbc.queryForList("SELECT code FROM currency WHERE code <> 'TRY' ORDER BY code", String.class)) {
            var rate = daily.rates().get(code);
            if (rate != null) {
                written += jdbc.update("""
                        INSERT INTO exchange_rate (currency_code, rate_date, buying_rate, selling_rate) VALUES (?, ?, ?, ?)
                        ON CONFLICT (currency_code, rate_date) DO NOTHING
                        """, code, daily.date(), rate.buying(), rate.selling());
            }
        }
        return written;
    }
}
