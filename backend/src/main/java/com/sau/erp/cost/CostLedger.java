package com.sau.erp.cost;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Ağırlıklı ortalama maliyet (MAL-01). Stok hareketleri tarih sırasıyla baştan oynatılır; bu yüzden geç gelen
 * alış faturası veya geriye tarihli giriş de doğru yere oturur. Tutarlar TL ve KDV hariçtir.
 * <pre>
 *   giriş: yeni ortalama = (eldeki × ortalama + giren × alış maliyeti) / (eldeki + giren)
 *   çıkış: ortalama değişmez; çıkan mal o günkü ortalamayla değerlenir
 * </pre>
 */
public final class CostLedger {

    private static final int SCALE = 6;

    /**
     * @param inCost         girişin birim maliyeti; bilinmiyorsa null (giriş o günkü ortalamayla değerlenir)
     * @param purchase       satın alma mı (son alış fiyatı için)
     * @param invoiceLineId  hareketi üreten fatura satırı
     * @param despatchLineId hareketi üreten irsaliye satırı
     * @param returnOf       satış iadesinde asıl fatura satırı; mal çıktığı maliyetle geri girer
     */
    public record Movement(long productId, LocalDate date, BigDecimal quantity, BigDecimal inCost, boolean purchase,
                           Long invoiceLineId, Long despatchLineId, SaleLine returnOf) {
    }

    /** Satış satırının maliyetinin arandığı yer: irsaliyeliyse irsaliye satırı, değilse fatura satırı. */
    public record SaleLine(Long invoiceLineId, Long despatchLineId) {
    }

    private static final class State {
        private BigDecimal quantity = BigDecimal.ZERO;
        private BigDecimal average;
        private final TreeMap<LocalDate, BigDecimal> purchases = new TreeMap<>();
    }

    private final Map<Long, State> products = new HashMap<>();
    private final Map<Long, BigDecimal> costByInvoiceLine = new HashMap<>();
    private final Map<Long, BigDecimal> costByDespatchLine = new HashMap<>();

    /** Bir hareketten sonraki durum. unitCost: girişin kullanılan maliyeti, bilinmiyorsa null; çıkışta o günkü ortalama. */
    public record Step(BigDecimal unitCost, BigDecimal quantity, BigDecimal average) {
    }

    /** @param movements tarih, sonra kayıt sırasıyla */
    public CostLedger(List<Movement> movements) {
        this(movements, step -> { });
    }

    /** @param onStep her hareketten sonra, aynı sırayla çağrılır */
    public CostLedger(List<Movement> movements, Consumer<Step> onStep) {
        movements.forEach(m -> onStep.accept(apply(m)));
    }

    private Step apply(Movement m) {
        BigDecimal used;
        State s = products.computeIfAbsent(m.productId(), k -> new State());
        if (m.quantity().signum() > 0) {
            BigDecimal cost = m.returnOf() != null ? saleCost(m.returnOf()) : m.inCost();
            used = cost;
            if (cost != null) {
                boolean noStock = s.average == null || s.quantity.signum() <= 0;
                s.average = noStock ? cost.setScale(SCALE, RoundingMode.HALF_UP)
                        : s.quantity.multiply(s.average).add(m.quantity().multiply(cost))
                        .divide(s.quantity.add(m.quantity()), SCALE, RoundingMode.HALF_UP);
                if (m.purchase()) {
                    s.purchases.put(m.date(), cost);
                }
            }
        } else {
            used = s.average;
            if (s.average != null && m.invoiceLineId() != null) {
                costByInvoiceLine.put(m.invoiceLineId(), s.average);
            }
            if (s.average != null && m.despatchLineId() != null) {
                costByDespatchLine.put(m.despatchLineId(), s.average);
            }
        }
        s.quantity = s.quantity.add(m.quantity());
        return new Step(used, s.quantity, s.average);
    }

    /** Bugünkü ortalama maliyet; hiç maliyetli giriş yoksa null. */
    public BigDecimal average(Long productId) {
        State s = products.get(productId);
        return s == null ? null : s.average;
    }

    public BigDecimal quantity(Long productId) {
        State s = products.get(productId);
        return s == null ? BigDecimal.ZERO : s.quantity;
    }

    /** Verilen güne kadarki son alış fiyatı (yerine koyma maliyeti); yoksa null. */
    public BigDecimal lastPurchase(Long productId, LocalDate asOf) {
        State s = products.get(productId);
        var entry = s == null ? null : s.purchases.floorEntry(asOf);
        return entry == null ? null : entry.getValue();
    }

    /** Satılan malın, çıktığı andaki ortalama maliyeti; bilinmiyorsa null. */
    public BigDecimal saleCost(SaleLine line) {
        return line.despatchLineId() != null ? costByDespatchLine.get(line.despatchLineId())
                : costByInvoiceLine.get(line.invoiceLineId());
    }
}
