package com.sau.erp.mail;

import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.common.text.TrFormat;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * Vade hatırlatması (EPS-02, BR-24): parametredeki günlerde taslak hazırlar, göndermeye insan karar verir.
 * Ödenmiş, tamamı iade edilmiş, iptal/ret edilmiş veya itirazlı faturaya taslak hazırlanmaz.
 */
@Service
@Transactional
public class ReminderService {

    private static final Logger log = LogManager.getLogger(ReminderService.class);

    /** Açık tutar: fatura − kapamalar − onaylı iade faturaları. */
    private static final String OPEN_INVOICE = """
            select i.id, i.invoice_no, i.issue_date, i.due_date, i.currency_code, i.party_id, i.disputed_at, i.status,
                   coalesce(p.title, concat(p.first_name, ' ', p.last_name)) as party_name, p.email,
                   (select c.title from company c order by c.id desc limit 1) as company,
                   i.payable_amount
                     - coalesce((select sum(a.amount) from payment_allocation a where a.invoice_id = i.id), 0)
                     - coalesce((select sum(r.payable_amount) from invoice r where r.original_invoice_id = i.id
                                 and r.invoice_type = 'IADE' and r.status not in ('DRAFT','CANCELLED','REJECTED')), 0) as open_amount
            from invoice i join party p on p.id = i.party_id
            """;

    private record OpenInvoice(long id, String no, LocalDate issueDate, LocalDate dueDate, String currency, long partyId,
                               boolean disputed, String status, String partyName, String email, String company,
                               BigDecimal open) {
    }

    private final JdbcTemplate jdbc;
    private final ParameterService parameters;
    private final EmailOutbox outbox;

    public ReminderService(JdbcTemplate jdbc, ParameterService parameters, EmailOutbox outbox) {
        this.jdbc = jdbc;
        this.parameters = parameters;
        this.outbox = outbox;
    }

    /** Verilen gün için taslakları hazırlar. Aynı fatura ve gün için ikinci taslak oluşmaz. */
    public int prepare(LocalDate day) {
        int created = 0;
        for (int offset : offsets(day)) {
            for (OpenInvoice i : query(OPEN_INVOICE + " where i.direction = 'SALES' and i.invoice_type <> 'IADE' and i.due_date = ? "
                    + "and i.status in ('APPROVED','SENT','DELIVERED','ACCEPTED') and i.disputed_at is null order by i.id",
                    day.minusDays(offset))) {
                if (i.open().signum() > 0 && outbox.add(draft(i, offset)).isPresent()) {
                    created++;
                }
            }
        }
        log.info("Vade hatırlatma: {} için {} taslak hazırlandı", day, created);
        return created;
    }

    /** Taslak onaylanırken yeniden bakılır; null ise gönderilebilir. */
    @Transactional(readOnly = true)
    public String reasonNotToSend(Long invoiceId) {
        OpenInvoice i = query(OPEN_INVOICE + " where i.id = ?", invoiceId).get(0);
        if (i.disputed()) {
            return "Fatura itirazlı; hatırlatma gönderilmedi (BR-24)";
        }
        if (List.of("CANCELLED", "REJECTED").contains(i.status())) {
            return "Fatura artık geçerli değil; hatırlatma gönderilmedi";
        }
        return i.open().signum() <= 0 ? "Fatura kapanmış; hatırlatma gönderilmedi" : null;
    }

    private static OutgoingEmail draft(OpenInvoice i, int offset) {
        String amount = TrFormat.money(i.open(), i.currency());
        String due = TrFormat.date(i.dueDate());
        String state = offset < 0 ? "vadesi " + due + " tarihinde dolacaktır"
                : offset == 0 ? "vadesi bugün dolmaktadır" : "vadesi " + due + " tarihinde dolmuştur";
        String text = "Sayın " + i.partyName() + ",\n\n"
                + TrFormat.date(i.issueDate()) + " tarihli " + i.no() + " numaralı faturanın " + state
                + ". Kayıtlarımıza göre açık tutar " + amount + ".\n\n"
                + "Ödemeyi yaptıysanız bu mesajı dikkate almayın. Faturayla ilgili bir sorununuz varsa bu e-postayı yanıtlayabilirsiniz.\n\n"
                + "Saygılarımızla,\n" + i.company();
        return new OutgoingEmail(EmailKind.DUE_REMINDER, EmailStatus.DRAFT, "due-reminder:" + i.id() + ":" + offset,
                i.email() == null || i.email().isBlank() ? null : i.email().strip(),
                "Ödeme hatırlatması: " + i.no() + " (vade " + due + ")", text, EmailTemplate.htmlFromText(text),
                null, null, i.partyId(), i.id(), null);
    }

    private List<Integer> offsets(LocalDate day) {
        String value = parameters.get(ParameterService.REMINDER_DUE_DAYS, "", day);
        return Arrays.stream(value.split(",")).map(String::strip).filter(s -> !s.isEmpty()).map(Integer::valueOf)
                .distinct().toList();
    }

    private List<OpenInvoice> query(String sql, Object arg) {
        return jdbc.query(sql, (rs, n) -> new OpenInvoice(rs.getLong("id"), rs.getString("invoice_no"),
                rs.getObject("issue_date", LocalDate.class), rs.getObject("due_date", LocalDate.class),
                rs.getString("currency_code"), rs.getLong("party_id"), rs.getObject("disputed_at") != null,
                rs.getString("status"), rs.getString("party_name"), rs.getString("email"), rs.getString("company"),
                rs.getBigDecimal("open_amount")), arg);
    }
}
