package com.sau.erp.radar;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Sessiz zam (KR-02, RAD-07, RAD-09). Aynı tedarikçi, ürün ve dövizdeki alışlar sırayla incelenir. Karşılaştırma
 * fiyatı son "olağan" alıştır ve beklenen aylık artışla bugüne taşınır:
 * <pre>beklenen = eski fiyat × (1 + aylık artış)^(gün / 30,44)</pre>
 * Yeni fiyat beklenenin eşikten fazla üstündeyse zam sayılır. Fiyat olağana dönerse zam dizisi sıfırlanır.
 */
final class PriceRiseRule {

    private static final double DAYS_PER_MONTH = 30.44;

    /** Bir alış belgesindeki fiyat. Döviz cinsindendir; rate yalnızca TL etkisi için kullanılır. */
    record Purchase(long docId, String docNo, LocalDate day, BigDecimal price, BigDecimal quantity, BigDecimal rate) {
    }

    /**
     * @param first    zammın ilk görüldüğü alış
     * @param last     zamlı son alış (kanıt belgesi)
     * @param expected son alışta beklenen fiyat
     * @param count    art arda zamlı alış sayısı
     */
    record Rise(Purchase first, Purchase last, Purchase baseline, BigDecimal expected, int count, BigDecimal impactTry) {

        /** İlk görülen ve etkisi küçük artış yalnızca izlenir. */
        boolean watching(BigDecimal minImpactTry) {
            return count == 1 && impactTry.compareTo(minImpactTry) < 0;
        }
    }

    private final double monthlyIncrease;
    private final BigDecimal threshold;

    PriceRiseRule(BigDecimal risePercent, BigDecimal monthlyIncreasePercent) {
        this.threshold = BigDecimal.ONE.add(risePercent.movePointLeft(2));
        this.monthlyIncrease = 1 + monthlyIncreasePercent.movePointLeft(2).doubleValue();
    }

    BigDecimal expected(BigDecimal oldPrice, LocalDate from, LocalDate to) {
        double months = Math.max(0, ChronoUnit.DAYS.between(from, to)) / DAYS_PER_MONTH;
        return oldPrice.multiply(BigDecimal.valueOf(Math.pow(monthlyIncrease, months))).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * @param purchases      tarih sırasıyla alışlar
     * @param acceptedUpToId kullanıcının kapattığı son zam bulgusunun belgesi; o fiyat artık olağan sayılır
     */
    Optional<Rise> find(List<Purchase> purchases, Long acceptedUpToId) {
        Purchase baseline = null;
        Rise rise = null;
        for (Purchase p : purchases) {
            BigDecimal expected = baseline == null ? null : expected(baseline.price(), baseline.day(), p.day());
            boolean high = expected != null && p.price().compareTo(expected.multiply(threshold)) > 0;
            if (!high || Long.valueOf(p.docId()).equals(acceptedUpToId)) {
                baseline = p;
                rise = null;
                continue;
            }
            BigDecimal impact = p.price().subtract(expected).multiply(p.quantity()).multiply(p.rate())
                    .setScale(2, RoundingMode.HALF_UP);
            rise = rise == null ? new Rise(p, p, baseline, expected, 1, impact)
                    : new Rise(rise.first(), p, baseline, expected, rise.count() + 1, rise.impactTry().add(impact));
        }
        return Optional.ofNullable(rise);
    }
}
