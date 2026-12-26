package com.sau.erp.pdf;

import com.lowagie.text.pdf.PdfPTable;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.invoice.domain.Company;
import com.sau.erp.invoice.domain.DocumentKind;
import com.sau.erp.invoice.domain.InvoiceType;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.repository.CompanyRepository;
import com.sau.erp.invoice.service.InvoiceService;
import com.sau.erp.party.dto.PartyDetailDto;
import com.sau.erp.party.dto.StatementDto;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.transfer.dto.TransferDto;
import com.sau.erp.transfer.service.TransferService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;

import static com.sau.erp.common.text.TrFormat.amount;
import static com.sau.erp.common.text.TrFormat.date;
import static com.sau.erp.common.text.TrFormat.money;
import static com.sau.erp.pdf.PdfSheet.BODY;
import static com.sau.erp.pdf.PdfSheet.SMALL;
import static com.sau.erp.pdf.PdfSheet.STRONG;
import static com.sau.erp.pdf.PdfSheet.TITLE;
import static com.sau.erp.pdf.PdfSheet.block;
import static com.sau.erp.pdf.PdfSheet.cell;

/**
 * Fatura (FKS-12), cari ekstre ve sevk irsaliyesi PDF'i. Faturanın yasal aslı UBL-TR XML'idir; PDF okunabilir görüntüsüdür
 * ve bu bilgi belgenin altına yazılır.
 */
@Service
@Transactional(readOnly = true)
public class PdfService {

    public record PdfFile(String name, byte[] content) {
    }

    private final InvoiceService invoices;
    private final PartyService parties;
    private final CompanyRepository companies;
    private final TransferService transfers;

    public PdfService(InvoiceService invoices, PartyService parties, CompanyRepository companies, TransferService transfers) {
        this.invoices = invoices;
        this.parties = parties;
        this.companies = companies;
        this.transfers = transfers;
    }

    public PdfFile invoice(Long id) {
        InvoiceDetailDto inv = invoices.get(id);
        if (inv.invoiceNo() == null) {
            throw new BusinessException("Taslak faturanın PDF'i oluşturulamaz; önce faturayı onaylayın");
        }
        Company company = company();
        PartyDetailDto party = parties.get(inv.partyId());
        String kind = inv.documentKind() == DocumentKind.E_ARCHIVE ? "e-Arşiv Fatura" : "e-Fatura";
        PdfSheet sheet = new PdfSheet(kind + " " + inv.invoiceNo(),
                "Bu belge faturanın okunabilir görüntüsüdür; yasal aslı UBL-TR biçimindeki elektronik kayıttır.");

        PdfPTable top = PdfSheet.table(3, 2);
        top.addCell(block(false, company.getTitle(), company.getAddress(),
                join(" / ", company.getDistrict(), company.getCity()),
                "Vergi dairesi: " + company.getTaxOffice() + "  VKN: " + company.getTaxId(), company.getPhone()));
        top.addCell(block(true, kind + (inv.invoiceType() == InvoiceType.IADE ? " (İade)" : ""),
                "No: " + inv.invoiceNo(), "Tarih: " + date(inv.issueDate()),
                inv.dueDate() == null ? null : "Vade: " + date(inv.dueDate()),
                inv.originalInvoiceNo() == null ? null : "Asıl fatura: " + inv.originalInvoiceNo()));
        sheet.add(top);

        sheet.text("Sayın", SMALL, 2);
        PdfPTable customer = PdfSheet.table(1);
        customer.addCell(block(false, party.displayName(), address(party),
                (party.taxOffice() == null ? "" : "Vergi dairesi: " + party.taxOffice() + "  ") + "VKN/TCKN: " + party.taxId()));
        sheet.add(customer);

        PdfPTable lines = PdfSheet.table(0.6f, 4.2f, 1.5f, 1.7f, 1.4f, 1.1f, 2f);
        PdfSheet.header(lines, "#", "Mal / hizmet", ">Miktar", ">Birim fiyat", ">İskonto", ">KDV %", ">Tutar");
        for (InvoiceDetailDto.Line l : inv.lines()) {
            lines.addCell(cell(String.valueOf(l.lineNo()), BODY, false));
            lines.addCell(cell(l.description(), BODY, false));
            lines.addCell(cell(TrFormat.quantity(l.quantity()) + " " + l.unitCode(), BODY, true));
            lines.addCell(cell(TrFormat.unitPrice(l.unitPrice()), BODY, true));
            lines.addCell(cell(amount(l.discountAmount()), BODY, true));
            lines.addCell(cell(TrFormat.quantity(l.vatRate()), BODY, true));
            lines.addCell(cell(amount(l.lineAmount()), BODY, true));
        }
        sheet.add(lines);

        String cur = inv.currencyCode();
        PdfPTable totals = PdfSheet.table(3, 2);
        totals.setWidthPercentage(48);
        totals.setHorizontalAlignment(com.lowagie.text.Element.ALIGN_RIGHT);
        total(totals, "Mal / hizmet toplamı", money(inv.lineExtensionAmount(), cur), false);
        if (inv.discountTotal().signum() > 0) {
            total(totals, "İskonto", money(inv.discountTotal(), cur), false);
        }
        total(totals, "KDV matrahı", money(inv.taxExclusiveAmount(), cur), false);
        total(totals, "Hesaplanan KDV", money(inv.vatTotal(), cur), false);
        if (inv.withholdingTotal().signum() > 0) {
            total(totals, "Tevkif edilen KDV", money(inv.withholdingTotal(), cur), false);
        }
        total(totals, "Ödenecek tutar", money(inv.payableAmount(), cur), true);
        if (!"TRY".equals(cur)) {
            total(totals, "Kur", TrFormat.quantity(inv.exchangeRate()), false);
        }
        sheet.add(totals);
        if (inv.notes() != null && !inv.notes().isBlank()) {
            sheet.text("Not: " + inv.notes(), BODY, 6);
        }
        sheet.text("ETTN: " + inv.ettn(), SMALL, 0);
        return new PdfFile("Fatura-" + inv.invoiceNo() + ".pdf", sheet.bytes());
    }

    /** Ekstre; satış rolünün tedarikçi ekstresi alamaması PartyService'te denetlenir. */
    public PdfFile statement(Long partyId, LocalDate from, LocalDate to) {
        StatementDto s = parties.statement(partyId, from, to);
        Company company = company();
        PdfSheet sheet = new PdfSheet("Cari ekstre " + s.partyCode(), company.getTitle() + " · Tutarlar TL'dir.");
        sheet.text("Cari Hesap Ekstresi", TITLE, 8);
        PdfPTable top = PdfSheet.table(1, 1);
        top.addCell(block(false, s.partyName(), "Cari kodu: " + s.partyCode()));
        top.addCell(block(true, company.getTitle(), "Dönem: " + date(s.from()) + " - " + date(s.to())));
        sheet.add(top);

        PdfPTable t = PdfSheet.table(1.5f, 1.5f, 4.3f, 1.8f, 1.8f, 2f);
        PdfSheet.header(t, "Tarih", "Vade", "Açıklama", ">Borç", ">Alacak", ">Bakiye");
        row(t, date(s.from()), "", "Devreden bakiye", null, null, s.openingBalance());
        for (StatementDto.Line l : s.lines()) {
            row(t, date(l.txnDate()), l.dueDate() == null ? "" : date(l.dueDate()), l.description(),
                    l.debit(), l.credit(), l.balance());
        }
        t.addCell(cell("", STRONG, false));
        t.addCell(cell("", STRONG, false));
        t.addCell(cell("Dönem toplamı ve son bakiye", STRONG, false));
        t.addCell(cell(amount(s.totalDebit()), STRONG, true));
        t.addCell(cell(amount(s.totalCredit()), STRONG, true));
        t.addCell(cell(balance(s.closingBalance()), STRONG, true));
        sheet.add(t);
        sheet.text("(B) borç bakiyesi: müşterinin borcu. (A) alacak bakiyesi: müşterinin alacağı.", SMALL, 0);
        return new PdfFile("Ekstre-" + s.partyCode().replaceAll("[^A-Za-z0-9_-]", "_") + "-" + s.to() + ".pdf", sheet.bytes());
    }

    /** Kendi şubesine giden malın sevk irsaliyesi (TRF-03, BR-33). Satış değildir, tutar yazılmaz. */
    public PdfFile transfer(Long transferId) {
        TransferDto t = transfers.get(transferId);
        if (t.transferNo() == null) {
            throw new BusinessException("Sevk irsaliyesi, mal sevk edilince numaralanır (TRF-03)");
        }
        Company company = company();
        PdfSheet sheet = new PdfSheet("Sevk irsaliyesi " + t.transferNo(), company.getTitle()
                + " · Şirket içi sevktir, satış değildir.");
        sheet.text("Sevk İrsaliyesi", TITLE, 8);
        PdfPTable top = PdfSheet.table(1, 1);
        top.addCell(block(false, company.getTitle(), "VKN: " + company.getTaxId()));
        top.addCell(block(true, "No: " + t.transferNo(), "Sevk tarihi: "
                + date(t.shippedAt().atZone(ZoneId.of("Europe/Istanbul")).toLocalDate()),
                t.vehiclePlate() == null ? null : "Araç plakası: " + t.vehiclePlate()));
        top.addCell(block(false, "Çıkış yeri: " + t.from().name(), t.from().address()));
        top.addCell(block(true, "Varış yeri: " + t.to().name(), t.to().address()));
        sheet.add(top);
        PdfPTable lines = PdfSheet.table(0.6f, 1.8f, 4f, 2f, 1.8f, 1.8f);
        PdfSheet.header(lines, "#", "Ürün kodu", "Ürün", "Parti", "Son tarih", ">Miktar");
        for (TransferDto.Line l : t.lines()) {
            lines.addCell(cell(String.valueOf(l.lineNo()), BODY, false));
            lines.addCell(cell(l.productCode(), BODY, false));
            lines.addCell(cell(l.productName(), BODY, false));
            lines.addCell(cell(l.lotNo(), BODY, false));
            lines.addCell(cell(l.expiryDate() == null ? "" : date(l.expiryDate()), BODY, false));
            lines.addCell(cell(TrFormat.quantity(l.quantity()) + " " + l.unitCode(), BODY, true));
        }
        sheet.add(lines);
        PdfPTable signs = PdfSheet.table(1, 1);
        signs.addCell(block(false, "Teslim eden", "Ad soyad, imza:"));
        signs.addCell(block(true, "Teslim alan", "Ad soyad, imza:"));
        sheet.add(signs);
        return new PdfFile("Sevk-" + t.transferNo() + ".pdf", sheet.bytes());
    }

    private static void row(PdfPTable t, String day, String due, String text, BigDecimal debit, BigDecimal credit, BigDecimal balance) {
        t.addCell(cell(day, BODY, false));
        t.addCell(cell(due, BODY, false));
        t.addCell(cell(text, BODY, false));
        t.addCell(cell(debit == null || debit.signum() == 0 ? "" : amount(debit), BODY, true));
        t.addCell(cell(credit == null || credit.signum() == 0 ? "" : amount(credit), BODY, true));
        t.addCell(cell(balance(balance), BODY, true));
    }

    private static String balance(BigDecimal v) {
        return amount(v.abs()) + (v.signum() > 0 ? " (B)" : v.signum() < 0 ? " (A)" : "");
    }

    private static void total(PdfPTable t, String label, String value, boolean strong) {
        t.addCell(cell(label, strong ? STRONG : BODY, false));
        t.addCell(cell(value, strong ? STRONG : BODY, true));
    }

    private static String address(PartyDetailDto p) {
        return p.addresses().stream().filter(PartyDetailDto.Address::isDefault).findFirst()
                .or(() -> p.addresses().stream().findFirst())
                .map(a -> join(" ", a.addressLine(), join(" / ", a.district(), a.city()))).orElse(null);
    }

    private static String join(String separator, String... parts) {
        return String.join(separator, java.util.Arrays.stream(parts).filter(s -> s != null && !s.isBlank()).toList());
    }

    private Company company() {
        return companies.findFirstByOrderByIdAsc()
                .orElseThrow(() -> new BusinessException("Şirket bilgileri tanımlı değil (company)"));
    }
}
