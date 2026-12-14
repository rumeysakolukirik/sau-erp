package com.sau.erp.inbox.service;

import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.inbox.domain.CheckCode;
import com.sau.erp.inbox.domain.CheckOutcome;
import com.sau.erp.inbox.domain.InboxCheckResult;
import com.sau.erp.inbox.domain.InboxDocument;
import com.sau.erp.inbox.domain.InboxDocumentLine;
import com.sau.erp.inbox.repository.InboxDocumentRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Gelen belge için otomatik kontroller (FKB-04). FAIL kabulü engeller, WARN bilgi verir.
 * <ul>
 *   <li>PARTY_MATCH: gönderen VKN/TCKN aktif bir tedarikçi kartıyla eşleşti mi</li>
 *   <li>DUPLICATE: aynı gönderenden aynı numara ya da kayıtlı alış faturası (BR-12)</li>
 *   <li>TOTALS: satır toplamları ile belge toplamları tutarlı mı (±0,01)</li>
 *   <li>VAT_CALC: her satırda KDV = matrah × oran</li>
 *   <li>PRODUCT_MATCH: satırlar ürün kartlarıyla eşleşti mi</li>
 *   <li>DESPATCH_MATCH: tedarikçiden yakın tarihli onaylı alış irsaliyesi var mı</li>
 *   <li>DEADLINE: ticari faturada kabul/ret süresi (BR-11)</li>
 * </ul>
 */
@Service
public class InboxCheckService {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");

    private final InboxDocumentRepository repository;
    private final JdbcTemplate jdbc;
    private final ParameterService parameters;

    public InboxCheckService(InboxDocumentRepository repository, JdbcTemplate jdbc, ParameterService parameters) {
        this.repository = repository;
        this.jdbc = jdbc;
        this.parameters = parameters;
    }

    public List<InboxCheckResult> run(InboxDocument d, boolean partyIsActiveSupplier, LocalDate today) {
        List<InboxCheckResult> r = new ArrayList<>();

        // Cari eşleşmesi
        if (d.getPartyId() == null) {
            r.add(new InboxCheckResult(CheckCode.PARTY_MATCH, CheckOutcome.FAIL,
                    "Gönderen VKN/TCKN " + d.getSenderTaxId() + " ile kayıtlı cari yok; tedarikçi kartı oluşturun"));
        } else if (!partyIsActiveSupplier) {
            r.add(new InboxCheckResult(CheckCode.PARTY_MATCH, CheckOutcome.FAIL,
                    "Eşleşen cari pasif veya tedarikçi türünde değil"));
        } else {
            r.add(new InboxCheckResult(CheckCode.PARTY_MATCH, CheckOutcome.PASS, "Tedarikçi kartıyla eşleşti"));
        }

        // Mükerrer (BR-12)
        boolean dupInbox = d.getInvoiceNo() != null && d.getSenderTaxId() != null
                && repository.existsDuplicate(d.getId() == null ? 0L : d.getId(), d.getSenderTaxId(), d.getInvoiceNo());
        Integer registered = d.getPartyId() == null || d.getInvoiceNo() == null ? 0 : jdbc.queryForObject(
                "select count(*) from invoice where direction = 'PURCHASE' and party_id = ? and invoice_no = ?"
                        + " and (inbox_document_id is null or inbox_document_id <> ?)",
                Integer.class, d.getPartyId(), d.getInvoiceNo(), d.getId() == null ? 0L : d.getId());
        r.add(dupInbox || (registered != null && registered > 0)
                ? new InboxCheckResult(CheckCode.DUPLICATE, CheckOutcome.FAIL,
                "Bu tedarikçiden " + d.getInvoiceNo() + " numaralı fatura daha önce alınmış")
                : new InboxCheckResult(CheckCode.DUPLICATE, CheckOutcome.PASS, "Mükerrer değil"));

        // Toplamlar ve KDV
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        List<Integer> vatErrors = new ArrayList<>();
        for (InboxDocumentLine l : d.getLines()) {
            net = net.add(l.getLineAmount());
            vat = vat.add(l.getVatAmount());
            BigDecimal expected = l.getLineAmount().multiply(l.getVatRate())
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            if (expected.subtract(l.getVatAmount()).abs().compareTo(TOLERANCE) > 0) {
                vatErrors.add(l.getLineNo());
            }
        }
        r.add(vatErrors.isEmpty()
                ? new InboxCheckResult(CheckCode.VAT_CALC, CheckOutcome.PASS, "Satır KDV hesapları doğru")
                : new InboxCheckResult(CheckCode.VAT_CALC, CheckOutcome.FAIL, "KDV hesabı hatalı satırlar: " + vatErrors));
        List<String> totalErrors = new ArrayList<>();
        if (d.getTaxExclusiveAmount() != null && net.subtract(d.getTaxExclusiveAmount()).abs().compareTo(TOLERANCE) > 0) {
            totalErrors.add("matrah " + net + " ≠ " + d.getTaxExclusiveAmount());
        }
        if (d.getVatTotal() != null && vat.subtract(d.getVatTotal()).abs().compareTo(TOLERANCE) > 0) {
            totalErrors.add("KDV " + vat + " ≠ " + d.getVatTotal());
        }
        if (d.getPayableAmount() != null && d.getPayableAmount().compareTo(net.add(vat)) > 0) {
            totalErrors.add("ödenecek tutar matrah + KDV'den büyük");
        }
        r.add(totalErrors.isEmpty()
                ? new InboxCheckResult(CheckCode.TOTALS, CheckOutcome.PASS, "Satır toplamları belge toplamlarıyla tutarlı")
                : new InboxCheckResult(CheckCode.TOTALS, CheckOutcome.FAIL, "Toplam uyuşmazlığı: " + String.join("; ", totalErrors)));

        // Ürün eşleşmesi
        long unmatched = d.getLines().stream().filter(l -> l.getMatchedProductId() == null).count();
        r.add(unmatched == 0
                ? new InboxCheckResult(CheckCode.PRODUCT_MATCH, CheckOutcome.PASS, "Tüm satırlar ürün kartıyla eşleşti")
                : new InboxCheckResult(CheckCode.PRODUCT_MATCH, CheckOutcome.WARN, unmatched
                + " satır ürünle eşleşmedi; eşleşmeyen satırlar stok hareketi üretmez"));

        // İrsaliye eşleşmesi
        if (d.getPartyId() != null && d.getIssueDate() != null) {
            int days = Integer.parseInt(parameters.get("inbox.despatchMatchDays", "7"));
            Integer despatches = jdbc.queryForObject(
                    "select count(*) from despatch where direction = 'IN' and status in ('APPROVED','INVOICED')"
                            + " and party_id = ? and despatch_date between ? and ?",
                    Integer.class, d.getPartyId(), d.getIssueDate().minusDays(days), d.getIssueDate().plusDays(days));
            r.add(despatches != null && despatches > 0
                    ? new InboxCheckResult(CheckCode.DESPATCH_MATCH, CheckOutcome.PASS, despatches + " alış irsaliyesi ile tarih eşleşti")
                    : new InboxCheckResult(CheckCode.DESPATCH_MATCH, CheckOutcome.WARN,
                    "±" + days + " gün içinde onaylı alış irsaliyesi bulunamadı"));
        }

        // Ticari fatura yanıt süresi
        if (d.isCommercial() && d.getResponseDeadline() != null) {
            long left = ChronoUnit.DAYS.between(today, d.getResponseDeadline());
            int soon = Integer.parseInt(parameters.get("inbox.dueSoonDays", "2"));
            r.add(left < 0
                    ? new InboxCheckResult(CheckCode.DEADLINE, CheckOutcome.FAIL, "Yanıt süresi doldu; fatura kabul edilmiş sayılır")
                    : left <= soon
                    ? new InboxCheckResult(CheckCode.DEADLINE, CheckOutcome.WARN, "Yanıt için son " + left + " gün")
                    : new InboxCheckResult(CheckCode.DEADLINE, CheckOutcome.PASS, "Yanıt için " + left + " gün var"));
        }
        return r;
    }
}
