package com.sau.erp.common;

/**
 * Satış faturasının açık tutarından düşülecek iade tutarı. Yaşlandırma, cari kart, Bugün Masası ve radar aynı parçayı
 * kullanır; biri ayrı hesaplasaydı aynı müşteri için ekranlar farklı tutar gösterirdi.
 *
 * <p>Yalnızca muhasebeleşmiş iadeler sayılır. Müşteriye parası geri ödenen iadenin ödenen kısmı düşülmez: o tutar cariden
 * ödeme fişiyle çıkmıştır, faturadan da düşülseydi iki kez sayılırdı.
 */
public final class ReturnedAmountSql {

    /** {@code i} takma adlı faturaya bağlanır; iade yoksa {@code rt.returned} null olur. */
    public static final String JOIN = join("", "");

    /** Tek cari için; parametre: cari numarası. */
    public static final String JOIN_OF_PARTY = join("", " and r.party_id = ?");

    /** Geçmiş bir gün itibarıyla; parametreler: gün (geri ödeme), gün (iade). */
    public static final String JOIN_AS_OF = join(" and rp.payment_date <= ?", " and r.issue_date <= ?");

    private ReturnedAmountSql() {
    }

    private static String join(String refundFilter, String returnFilter) {
        return " left join (select r.original_invoice_id, sum(r.payable_amount - coalesce((select sum(ra.amount) "
                + "from payment_allocation ra join payment rp on rp.id = ra.payment_id where ra.invoice_id = r.id" + refundFilter
                + "), 0)) as returned from invoice r where r.direction = 'SALES' and r.invoice_type = 'IADE' "
                + "and r.status in ('APPROVED','SENT','DELIVERED','ACCEPTED','ERROR')" + returnFilter
                + " group by r.original_invoice_id) rt on rt.original_invoice_id = i.id ";
    }
}
