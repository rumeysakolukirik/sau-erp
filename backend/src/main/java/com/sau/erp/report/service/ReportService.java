package com.sau.erp.report.service;

import com.sau.erp.common.csv.CsvWriter;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.report.dto.AmountRow;
import com.sau.erp.report.dto.DashboardDto;
import com.sau.erp.report.dto.EInvoiceStatusDto;
import com.sau.erp.report.dto.VatSummaryDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Raporlar (İş Analiz §9). Toplamalar SQL'de yapılır; tutarlar TL'dir (belge kuru ile).
 * Muhasebe etkisi olan faturalar sayılır: taslak, iptal ve reddedilenler hariç; iade faturaları eksi yönlüdür.
 */
@Service
@Transactional(readOnly = true)
public class ReportService {

    /** Muhasebe etkisi olan fatura durumları. */
    static final String POSTED = "('APPROVED','SENT','DELIVERED','ACCEPTED','ERROR','REGISTERED')";
    /** İade satırlarını eksi yöne çeviren çarpan × TL kur. */
    static final String SIGNED_TRY = "(case when i.invoice_type = 'IADE' then -1 else 1 end) * i.exchange_rate";

    private final JdbcTemplate jdbc;

    public ReportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ satış / alış

    /** Satış (SALES) veya alış (PURCHASE) raporu; gruplama: party | product | month (RAP-04, RAP-05). */
    public List<AmountRow> amounts(String direction, LocalDate from, LocalDate to, String groupBy) {
        checkRange(from, to);
        String dir = "PURCHASE".equals(direction) ? "PURCHASE" : "SALES";
        if ("product".equals(groupBy)) {
            return jdbc.query("select coalesce(p.code, '-') as k, coalesce(p.name, l.description) as label, "
                    + "count(distinct i.id) as cnt, "
                    + "sum(l.line_amount * " + SIGNED_TRY + ") as net, "
                    + "sum(l.vat_amount * " + SIGNED_TRY + ") as vat, "
                    + "sum(l.withholding_amount * " + SIGNED_TRY + ") as wh "
                    + "from invoice_line l join invoice i on i.id = l.invoice_id left join product p on p.id = l.product_id "
                    + "where i.direction = ? and i.status in " + POSTED + " and i.issue_date between ? and ? "
                    + "group by coalesce(p.code, '-'), coalesce(p.name, l.description) order by net desc",
                    (rs, n) -> row(rs.getString("k"), rs.getString("label"), rs.getLong("cnt"),
                            rs.getBigDecimal("net"), rs.getBigDecimal("vat"), rs.getBigDecimal("wh")),
                    dir, from, to);
        }
        boolean month = "month".equals(groupBy);
        String key = month ? "to_char(i.issue_date, 'YYYY-MM')" : "pa.code";
        String label = month ? "to_char(i.issue_date, 'YYYY-MM')"
                : "coalesce(pa.title, concat(pa.first_name, ' ', pa.last_name))";
        return jdbc.query("select " + key + " as k, " + label + " as label, count(*) as cnt, "
                + "sum(i.tax_exclusive_amount * " + SIGNED_TRY + ") as net, "
                + "sum(i.vat_total * " + SIGNED_TRY + ") as vat, "
                + "sum(i.withholding_total * " + SIGNED_TRY + ") as wh "
                + "from invoice i join party pa on pa.id = i.party_id "
                + "where i.direction = ? and i.status in " + POSTED + " and i.issue_date between ? and ? "
                + "group by " + key + ", " + label + " order by " + (month ? "k" : "net desc"),
                (rs, n) -> row(rs.getString("k"), rs.getString("label"), rs.getLong("cnt"),
                        rs.getBigDecimal("net"), rs.getBigDecimal("vat"), rs.getBigDecimal("wh")),
                dir, from, to);
    }

    // ------------------------------------------------------------------ KDV

    public VatSummaryDto vat(LocalDate from, LocalDate to) {
        checkRange(from, to);
        Map<BigDecimal, BigDecimal[]> byRate = new TreeMap<>();
        BigDecimal[] wh = {BigDecimal.ZERO, BigDecimal.ZERO};
        jdbc.query("select i.direction, l.vat_rate, sum(l.line_amount * " + SIGNED_TRY + ") as base, "
                + "sum(l.vat_amount * " + SIGNED_TRY + ") as vat, sum(l.withholding_amount * " + SIGNED_TRY + ") as wh "
                + "from invoice_line l join invoice i on i.id = l.invoice_id "
                + "where i.status in " + POSTED + " and i.issue_date between ? and ? "
                + "group by i.direction, l.vat_rate", rs -> {
            BigDecimal rate = new BigDecimal(rs.getBigDecimal("vat_rate").stripTrailingZeros().toPlainString());
            BigDecimal[] v = byRate.computeIfAbsent(rate, r -> new BigDecimal[]{
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            int offset = "SALES".equals(rs.getString("direction")) ? 0 : 2;
            v[offset] = v[offset].add(rs.getBigDecimal("base"));
            v[offset + 1] = v[offset + 1].add(rs.getBigDecimal("vat"));
            wh[offset / 2] = wh[offset / 2].add(rs.getBigDecimal("wh"));
        }, from, to);
        List<VatSummaryDto.Rate> rates = new ArrayList<>();
        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal purchase = BigDecimal.ZERO;
        for (var e : byRate.entrySet()) {
            BigDecimal[] v = e.getValue();
            rates.add(new VatSummaryDto.Rate(e.getKey(), r2(v[0]), r2(v[1]), r2(v[2]), r2(v[3])));
            sales = sales.add(v[1]);
            purchase = purchase.add(v[3]);
        }
        // Satıştaki tevkifat alıcı tarafından beyan edilir: hesaplanan KDV'den düşülür;
        // alıştaki tevkifat bizim tarafımızdan beyan edilir (2 no.lu KDV), indirimden ayrı gösterilir.
        BigDecimal net = sales.subtract(wh[0]).subtract(purchase.subtract(wh[1]));
        return new VatSummaryDto(from, to, rates, r2(sales), r2(purchase), r2(wh[0]), r2(wh[1]), r2(net));
    }

    // ------------------------------------------------------------------ e-Fatura durumu

    public EInvoiceStatusDto einvoiceStatus(LocalDate from, LocalDate to) {
        checkRange(from, to);
        List<EInvoiceStatusDto.Count> counts = jdbc.query("""
                select coalesce(document_kind, '-') as kind, status, count(*) as cnt,
                       sum(payable_amount * exchange_rate) as total
                from invoice where direction = 'SALES' and issue_date between ? and ?
                group by coalesce(document_kind, '-'), status order by 1, 2
                """, (rs, n) -> new EInvoiceStatusDto.Count(rs.getString("kind"), rs.getString("status"),
                rs.getLong("cnt"), r2(rs.getBigDecimal("total"))), from, to);
        List<EInvoiceStatusDto.Attention> attention = jdbc.query("""
                select i.id, i.invoice_no, coalesce(p.title, concat(p.first_name, ' ', p.last_name)) as party,
                       i.status, i.profile, i.issue_date,
                       case when exists (select 1 from einvoice_submission s where s.invoice_id = i.id and s.status = 'PENDING')
                                then 'Entegratörden yanıt bekleniyor; durum kendiliğinden sorgulanıyor'
                            when i.status = 'ERROR' then 'Gönderim hatası; yeniden gönderin'
                            when i.status = 'APPROVED' then 'Onaylandı ama entegratöre gönderilmedi'
                            when i.status = 'SENT' then 'Gönderildi; teslim bilgisi bekleniyor'
                            else 'Ticari fatura: alıcı yanıtı bekleniyor' end as reason
                from invoice i join party p on p.id = i.party_id
                where i.direction = 'SALES' and i.issue_date between ? and ?
                  and (i.status in ('ERROR','APPROVED','SENT')
                       or (i.status = 'DELIVERED' and i.profile = 'TICARIFATURA'))
                order by i.issue_date, i.id
                """, (rs, n) -> new EInvoiceStatusDto.Attention(rs.getLong("id"), rs.getString("invoice_no"),
                rs.getString("party"), rs.getString("status"), rs.getString("profile"),
                rs.getObject("issue_date", LocalDate.class), rs.getString("reason")), from, to);
        return new EInvoiceStatusDto(counts, attention);
    }

    // ------------------------------------------------------------------ yönetici panosu

    public DashboardDto dashboard(LocalDate today) {
        LocalDate monthStart = today.withDayOfMonth(1);
        BigDecimal sales = dec("select coalesce(sum(i.tax_exclusive_amount * " + SIGNED_TRY + "), 0) from invoice i "
                + "where i.direction = 'SALES' and i.status in " + POSTED + " and i.issue_date between ? and ?", monthStart, today);
        BigDecimal collections = dec("""
                select coalesce(sum(amount * exchange_rate), 0) from payment
                where direction = 'COLLECTION' and status = 'POSTED' and payment_date between ? and ?
                """, monthStart, today);
        String open = "(i.payable_amount - coalesce((select sum(a.amount) from payment_allocation a where a.invoice_id = i.id), 0)) * i.exchange_rate";
        // Açık alacak/borç cari bakiyelerden gelir: yalnızca faturalara bakmak, veri geçişiyle gelen açılış
        // bakiyelerini ve faturaya kapanmamış tahsilatları dışarıda bırakıyordu (cari kartı ile pano tutmuyordu).
        String balances = "select sum(debit_try - credit_try) as b from party_transaction group by party_id";
        BigDecimal receivables = dec("select coalesce(sum(b), 0) from (" + balances + ") x where b > 0");
        BigDecimal payables = dec("select coalesce(-sum(b), 0) from (" + balances + ") x where b < 0");
        // Vadesi geçmiş: açık satış faturaları + vadesi geçmiş açılış borçları. Üst sınır her carinin kendi bakiyesidir:
        // toplam alacakla sınırlamak, borcunu ödemiş carinin açılışını başkasının alacağı yüzünden gecikmiş gösteriyordu.
        BigDecimal overdue = dec("select coalesce(sum(least(o.amount, b.balance)), 0) from ("
                + "select party_id, sum(amount) as amount from ("
                + "select i.party_id, " + open + " as amount from invoice i where i.direction = 'SALES' "
                + "and i.invoice_type <> 'IADE' and i.status in " + POSTED + " and i.due_date < ? "
                + "union all select party_id, debit_try from party_transaction "
                + "where source_type = 'OPENING' and debit_try > 0 and due_date < ?) x group by party_id) o "
                + "join (select party_id, sum(debit_try - credit_try) as balance from party_transaction group by party_id) b "
                + "on b.party_id = o.party_id where b.balance > 0", today, today);
        BigDecimal cash = dec("""
                select coalesce(sum(m.amount_in - m.amount_out), 0) from treasury_movement m
                join treasury_account a on a.id = m.treasury_account_id where a.currency_code = 'TRY'
                """);
        long belowMin = count("""
                select count(*) from (select p.id from product p left join stock_movement m on m.product_id = p.id
                where p.track_stock and p.is_active and p.min_stock is not null
                group by p.id, p.min_stock having coalesce(sum(m.quantity), 0) < p.min_stock) x
                """);
        long inbox = count("select count(*) from inbox_document where status in ('NEW','IN_REVIEW','PENDING_APPROVAL')");
        long approvals = count("select count(*) from inbox_document where status = 'PENDING_APPROVAL'");
        long drafts = count("select count(*) from invoice where direction = 'SALES' and status = 'DRAFT'");
        long errors = count("select count(*) from invoice where direction = 'SALES' and status = 'ERROR'");

        Map<String, BigDecimal[]> months = new LinkedHashMap<>();
        for (int i = 5; i >= 0; i--) {
            months.put(YearMonth.from(today).minusMonths(i).toString(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        LocalDate since = YearMonth.from(today).minusMonths(5).atDay(1);
        jdbc.query("select to_char(i.issue_date, 'YYYY-MM') as m, sum(i.tax_exclusive_amount * " + SIGNED_TRY + ") as v "
                + "from invoice i where i.direction = 'SALES' and i.status in " + POSTED + " and i.issue_date between ? and ? "
                + "group by 1", rs -> {
            BigDecimal[] b = months.get(rs.getString("m"));
            if (b != null) b[0] = rs.getBigDecimal("v");
        }, since, today);
        jdbc.query("""
                select to_char(payment_date, 'YYYY-MM') as m, sum(amount * exchange_rate) as v from payment
                where direction = 'COLLECTION' and status = 'POSTED' and payment_date between ? and ? group by 1
                """, rs -> {
            BigDecimal[] b = months.get(rs.getString("m"));
            if (b != null) b[1] = rs.getBigDecimal("v");
        }, since, today);
        List<DashboardDto.Month> series = months.entrySet().stream()
                .map(e -> new DashboardDto.Month(e.getKey(), r2(e.getValue()[0]), r2(e.getValue()[1]))).toList();
        return new DashboardDto(r2(sales), r2(collections), r2(receivables), r2(overdue), r2(payables), r2(cash),
                belowMin, inbox, approvals, drafts, errors, series);
    }

    // ------------------------------------------------------------------ CSV / mali müşavir paketi

    public byte[] amountsCsv(String direction, LocalDate from, LocalDate to, String groupBy) {
        CsvWriter csv = new CsvWriter().row("Anahtar", "Açıklama", "Fatura adedi", "Matrah (TL)", "KDV (TL)",
                "Tevkifat (TL)", "Toplam (TL)");
        amounts(direction, from, to, groupBy).forEach(r -> csv.row(r.key(), r.label(), r.invoiceCount(), r.netAmount(),
                r.vatAmount(), r.withholdingAmount(), r.totalAmount()));
        return csv.bytes();
    }

    public byte[] vatCsv(LocalDate from, LocalDate to) {
        VatSummaryDto v = vat(from, to);
        CsvWriter csv = new CsvWriter().row("KDV oranı (%)", "Satış matrahı", "Hesaplanan KDV", "Alış matrahı", "İndirilecek KDV");
        v.rates().forEach(r -> csv.row(r.rate(), r.salesBase(), r.salesVat(), r.purchaseBase(), r.purchaseVat()));
        csv.row("Toplam", null, v.salesVat(), null, v.purchaseVat());
        csv.row("Satış tevkifatı (alıcı beyan eder)", null, v.salesWithholding(), null, null);
        csv.row("Alış tevkifatı (2 no.lu KDV)", null, null, null, v.purchaseWithholding());
        csv.row("Ödenecek / devreden KDV", null, v.netVatPayable(), null, null);
        return csv.bytes();
    }

    /**
     * Mali müşavir aktarım paketi (RAP-13): dönemin satış ve alış faturaları, tahsilat/ödemeler, KDV özeti ve
     * dönem sonu cari bakiyeleri — ayrı CSV dosyaları halinde tek ZIP.
     */
    public byte[] accountantPackage(LocalDate from, LocalDate to) {
        checkRange(from, to);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream(); ZipOutputStream zip = new ZipOutputStream(out)) {
            add(zip, "satis-faturalari.csv", invoicesCsv("SALES", from, to));
            add(zip, "alis-faturalari.csv", invoicesCsv("PURCHASE", from, to));
            add(zip, "tahsilat-odeme.csv", paymentsCsv(from, to));
            add(zip, "kdv-ozeti.csv", vatCsv(from, to));
            add(zip, "cari-bakiyeler.csv", balancesCsv(to));
            add(zip, "OKUBENI.txt", ("SAÜ ERP mali müşavir aktarım paketi\r\nDönem: " + from + " - " + to
                    + "\r\nDosyalar UTF-8, ';' ayraçlı, ondalık ayraç virgüldür. Tutarlar belge dövizi ve TL karşılığıyla verilmiştir.\r\n"
                    + "İptal ve reddedilmiş faturalar 'Durum' sütununda işaretlidir; toplamlara dahil edilmemelidir.\r\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.finish();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Aktarım paketi oluşturulamadı", e);
        }
    }

    private byte[] invoicesCsv(String direction, LocalDate from, LocalDate to) {
        CsvWriter csv = new CsvWriter().row("Fatura no", "ETTN", "Tarih", "Vade", "Tip", "Belge", "Durum", "Cari kodu",
                "Unvan / ad soyad", "VKN/TCKN", "Para birimi", "Kur", "Matrah", "KDV", "Tevkifat", "Ödenecek", "Ödenecek (TL)");
        jdbc.query("""
                select i.invoice_no, i.ettn, i.issue_date, i.due_date, i.invoice_type, i.document_kind, i.status,
                       p.code, coalesce(p.title, concat(p.first_name, ' ', p.last_name)) as name, p.tax_id,
                       i.currency_code, i.exchange_rate, i.tax_exclusive_amount, i.vat_total, i.withholding_total,
                       i.payable_amount
                from invoice i join party p on p.id = i.party_id
                where i.direction = ? and i.status <> 'DRAFT' and i.issue_date between ? and ?
                order by i.issue_date, i.invoice_no
                """, rs -> {
            BigDecimal rate = rs.getBigDecimal("exchange_rate");
            csv.row(rs.getString("invoice_no"), rs.getString("ettn"), rs.getObject("issue_date", LocalDate.class),
                    rs.getObject("due_date", LocalDate.class), rs.getString("invoice_type"), rs.getString("document_kind"),
                    rs.getString("status"), rs.getString("code"), rs.getString("name"), rs.getString("tax_id"),
                    rs.getString("currency_code"), rate.stripTrailingZeros(), rs.getBigDecimal("tax_exclusive_amount"),
                    rs.getBigDecimal("vat_total"), rs.getBigDecimal("withholding_total"), rs.getBigDecimal("payable_amount"),
                    r2(rs.getBigDecimal("payable_amount").multiply(rate)));
        }, direction, from, to);
        return csv.bytes();
    }

    private byte[] paymentsCsv(LocalDate from, LocalDate to) {
        CsvWriter csv = new CsvWriter().row("Fiş no", "Tarih", "Tür", "Yöntem", "Durum", "Cari kodu", "Unvan / ad soyad",
                "Hesap", "Para birimi", "Tutar", "Tutar (TL)", "Açıklama");
        jdbc.query("""
                select y.payment_no, y.payment_date, y.direction, y.method, y.status, p.code,
                       coalesce(p.title, concat(p.first_name, ' ', p.last_name)) as name, a.code as account,
                       y.currency_code, y.amount, y.exchange_rate, y.description
                from payment y join party p on p.id = y.party_id
                left join treasury_account a on a.id = y.treasury_account_id
                where y.payment_date between ? and ? order by y.payment_date, y.payment_no
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> csv.row(rs.getString("payment_no"), rs.getObject("payment_date", LocalDate.class),
                rs.getString("direction"), rs.getString("method"), rs.getString("status"), rs.getString("code"),
                rs.getString("name"), rs.getString("account"), rs.getString("currency_code"), rs.getBigDecimal("amount"),
                r2(rs.getBigDecimal("amount").multiply(rs.getBigDecimal("exchange_rate"))), rs.getString("description")),
                from, to);
        return csv.bytes();
    }

    private byte[] balancesCsv(LocalDate asOf) {
        CsvWriter csv = new CsvWriter().row("Cari kodu", "Unvan / ad soyad", "VKN/TCKN", "Tür", "Borç (TL)", "Alacak (TL)", "Bakiye (TL)");
        jdbc.query("""
                select p.code, coalesce(p.title, concat(p.first_name, ' ', p.last_name)) as name, p.tax_id, p.party_role,
                       coalesce(sum(t.debit_try), 0) as debit, coalesce(sum(t.credit_try), 0) as credit
                from party p join party_transaction t on t.party_id = p.id and t.txn_date <= ?
                group by p.id, p.code, p.title, p.first_name, p.last_name, p.tax_id, p.party_role
                having coalesce(sum(t.debit_try - t.credit_try), 0) <> 0
                order by p.code
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> csv.row(rs.getString("code"), rs.getString("name"), rs.getString("tax_id"),
                rs.getString("party_role"), rs.getBigDecimal("debit"), rs.getBigDecimal("credit"),
                rs.getBigDecimal("debit").subtract(rs.getBigDecimal("credit"))), asOf);
        return csv.bytes();
    }

    // ------------------------------------------------------------------ yardımcılar

    private static void add(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }

    private static AmountRow row(String key, String label, long count, BigDecimal net, BigDecimal vat, BigDecimal wh) {
        BigDecimal n = r2(net);
        BigDecimal v = r2(vat);
        BigDecimal w = r2(wh);
        return new AmountRow(key, label, count, n, v, w, n.add(v).subtract(w));
    }

    private BigDecimal dec(String sql, Object... args) {
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, args);
        return v == null ? BigDecimal.ZERO : v;
    }

    private long count(String sql) {
        Long v = jdbc.queryForObject(sql, Long.class);
        return v == null ? 0 : v;
    }

    static BigDecimal r2(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw ValidationFailedException.of("from", "Geçerli bir tarih aralığı verilmelidir");
        }
        if (from.plusYears(5).isBefore(to)) {
            throw ValidationFailedException.of("to", "Tarih aralığı en fazla 5 yıl olabilir");
        }
    }
}
