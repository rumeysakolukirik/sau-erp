package com.sau.erp.transfer.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Elde kalacak miktarı ve şubeler arası öneriyi hesaplar (SKT-03, TRF-01). Yalnızca verilen sayılarla çalışır,
 * veritabanına bakmaz. Tarihi en yakın partinin önce satıldığı kabul edilir.
 */
public final class TransferPlanner {

    /** Şubede duran parti. */
    public record Lot(long id, LocalDate expiry, BigDecimal quantity) {
    }

    /** Bir şubede bir ürün: günlük satış ve partiler. */
    public record Shelf(long warehouseId, long regionId, BigDecimal dailySales, List<Lot> lots) {

        Shelf with(Lot incoming) {
            List<Lot> all = new ArrayList<>(lots);
            all.add(incoming);
            return new Shelf(warehouseId, regionId, dailySales, all);
        }
    }

    /** Partinin tarihi dolmadan satılabilecek ve elde kalacak kısmı. */
    public record Forecast(Lot lot, long daysLeft, BigDecimal sellable, BigDecimal leftover) {
    }

    /** Öneri ve dayandığı sayılar. toStock, alıcı şubeye yolda olan malı da içerir. */
    public record Proposal(long lotId, long fromWarehouseId, long toWarehouseId, BigDecimal quantity, long daysLeft,
                           BigDecimal fromStock, BigDecimal fromSales, BigDecimal toStock, BigDecimal toSales,
                           BigDecimal wasteBefore, BigDecimal wasteAfter) {
    }

    /** Partinin gideceği yol. */
    public record Route(long lotId, long fromWarehouseId, long toWarehouseId) {
    }

    private static final Comparator<Lot> BY_DATE = Comparator.comparing(Lot::expiry).thenComparing(Lot::id);

    private final LocalDate today;
    private final int transitDays;

    public TransferPlanner(LocalDate today, int transitDays) {
        this.today = today;
        this.transitDays = transitDays;
    }

    /** Partiler sırayla satılır; önceki partilere giden satış sonrakine kalmaz. Tarihi geçen parti hesaba girmez. */
    public List<Forecast> forecast(Shelf shelf) {
        List<Forecast> result = new ArrayList<>();
        BigDecimal sold = BigDecimal.ZERO;
        for (Lot lot : shelf.lots().stream().sorted(BY_DATE).toList()) {
            long days = ChronoUnit.DAYS.between(today, lot.expiry());
            if (days < 0) {
                continue;
            }
            BigDecimal sellable = shelf.dailySales().multiply(BigDecimal.valueOf(days)).subtract(sold)
                    .max(BigDecimal.ZERO).min(lot.quantity());
            sold = sold.add(sellable);
            result.add(new Forecast(lot, days, sellable, lot.quantity().subtract(sellable)));
        }
        return result;
    }

    /**
     * Aynı ürünün rafları için öneriler. Elde kalacak miktar, aynı bölgede en çok yeri olan şubeden başlanarak dağıtılır.
     *
     * @param warnDays    yalnızca tarihine bu kadar gün veya daha az kalan partiler için öneri çıkar
     * @param minQuantity taşıma masrafını karşılayan en küçük miktar
     * @param rejected    daha önce reddedilmiş yollar; mal için başka şube aranır
     */
    public List<Proposal> plan(List<Shelf> shelves, int warnDays, BigDecimal minQuantity, Set<Route> rejected) {
        List<Shelf> current = new ArrayList<>(shelves);
        List<Proposal> result = new ArrayList<>();
        record Surplus(Shelf shelf, Forecast forecast) {
        }
        List<Surplus> surpluses = shelves.stream()
                .flatMap(s -> forecast(s).stream().filter(f -> f.leftover().signum() > 0 && f.daysLeft() <= warnDays)
                        .map(f -> new Surplus(s, f)))
                .sorted(Comparator.comparing((Surplus s) -> s.forecast().lot().expiry())
                        .thenComparing(s -> s.forecast().leftover(), Comparator.reverseOrder())
                        .thenComparing(s -> s.shelf().warehouseId()))
                .toList();
        for (Surplus s : surpluses) {
            Lot lot = s.forecast().lot();
            BigDecimal rest = s.forecast().leftover();
            while (rest.signum() > 0) {
                Shelf best = null;
                BigDecimal room = BigDecimal.ZERO;
                for (Shelf candidate : current) {
                    if (candidate.warehouseId() == s.shelf().warehouseId() || candidate.regionId() != s.shelf().regionId()
                            || rejected.contains(new Route(lot.id(), s.shelf().warehouseId(), candidate.warehouseId()))) {
                        continue;
                    }
                    BigDecimal r = room(candidate, lot.expiry());
                    if (r.compareTo(room) > 0) {
                        best = candidate;
                        room = r;
                    }
                }
                BigDecimal quantity = rest.min(room).setScale(0, RoundingMode.DOWN);
                if (best == null || quantity.signum() == 0 || quantity.compareTo(minQuantity) < 0) {
                    break;
                }
                result.add(new Proposal(lot.id(), s.shelf().warehouseId(), best.warehouseId(), quantity,
                        s.forecast().daysLeft(), lot.quantity(), s.shelf().dailySales(), stock(best), best.dailySales(),
                        rest, rest.subtract(quantity)));
                rest = rest.subtract(quantity);
                current.set(current.indexOf(best), best.with(new Lot(lot.id(), lot.expiry(), quantity)));
            }
        }
        return result;
    }

    /** Şubenin, kendi malından hiçbirini elde bırakmadan bu tarihe kadar satabileceği ek miktar. */
    BigDecimal room(Shelf shelf, LocalDate expiry) {
        long days = ChronoUnit.DAYS.between(today, expiry);
        if (days - transitDays <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal sold = BigDecimal.ZERO;
        BigDecimal soldBefore = BigDecimal.ZERO;
        BigDecimal room = null;
        for (Forecast f : forecast(shelf)) {
            sold = sold.add(f.sellable());
            if (f.daysLeft() <= days) {
                soldBefore = sold;
            } else {
                BigDecimal slack = shelf.dailySales().multiply(BigDecimal.valueOf(f.daysLeft())).subtract(sold);
                room = room == null ? slack : room.min(slack);
            }
        }
        BigDecimal own = shelf.dailySales().multiply(BigDecimal.valueOf(days)).subtract(soldBefore);
        BigDecimal afterArrival = shelf.dailySales().multiply(BigDecimal.valueOf(days - transitDays));
        BigDecimal limit = own.min(afterArrival);
        return (room == null ? limit : room.min(limit)).max(BigDecimal.ZERO);
    }

    private static BigDecimal stock(Shelf shelf) {
        return shelf.lots().stream().map(Lot::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
