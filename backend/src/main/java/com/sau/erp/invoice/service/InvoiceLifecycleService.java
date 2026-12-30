package com.sau.erp.invoice.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.invoice.domain.Company;
import com.sau.erp.invoice.domain.Invoice;
import com.sau.erp.invoice.domain.InvoiceLine;
import com.sau.erp.invoice.domain.InvoiceProfile;
import com.sau.erp.invoice.domain.InvoiceStatus;
import com.sau.erp.invoice.domain.InvoiceStatusHistory;
import com.sau.erp.invoice.dto.InvoiceDetailDto;
import com.sau.erp.invoice.dto.ReceiverResponseRequest;
import com.sau.erp.invoice.repository.CompanyRepository;
import com.sau.erp.invoice.repository.InvoiceRepository;
import com.sau.erp.invoice.repository.InvoiceStatusHistoryRepository;
import com.sau.erp.invoice.ubl.UblInvoiceBuilder;
import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.PartyAddress;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Onaydan sonraki durumlar: alıcının kabul/reddi (FKS-10), süresi dolan yanıt, itiraz işareti ve UBL belgesi.
 * Onay: {@link InvoiceApprovalService}, iptal: {@link InvoiceCancellationService}, entegratöre gönderim ve durum
 * takibi: {@link InvoiceDeliveryService}.
 */
@Service
@Transactional
public class InvoiceLifecycleService {

    private static final Logger log = LogManager.getLogger(InvoiceLifecycleService.class);
    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    private final InvoiceRepository repository;
    private final InvoiceService invoiceService;
    private final InvoiceCancellationService cancellation;
    private final InvoiceStatusHistoryRepository historyRepository;
    private final CompanyRepository companyRepository;
    private final UnitOfMeasureRepository unitRepository;
    private final PartyService partyService;
    private final ProductService productService;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public InvoiceLifecycleService(InvoiceRepository repository, InvoiceService invoiceService,
                                   InvoiceCancellationService cancellation,
                                   InvoiceStatusHistoryRepository historyRepository,
                                   CompanyRepository companyRepository, UnitOfMeasureRepository unitRepository,
                                   PartyService partyService, ProductService productService,
                                   ParameterService parameters, CurrentUserService currentUser, AuditService audit,
                                   JdbcTemplate jdbc) {
        this.repository = repository;
        this.invoiceService = invoiceService;
        this.cancellation = cancellation;
        this.historyRepository = historyRepository;
        this.companyRepository = companyRepository;
        this.unitRepository = unitRepository;
        this.partyService = partyService;
        this.productService = productService;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ alıcı yanıtı ve itiraz

    /** Ticari faturaya alıcı yanıtı (FKS-10). Ret: stok ve cari hareketleri ters kayıtla geri alınır. */
    public InvoiceDetailDto receiverResponse(Long id, ReceiverResponseRequest req) {
        Invoice inv = invoiceService.find(id);
        if (inv.getProfile() != InvoiceProfile.TICARIFATURA || inv.getStatus() != InvoiceStatus.DELIVERED) {
            throw new BusinessException("Kabul/ret yanıtı yalnızca alıcıya ulaşmış ticari faturaya verilir");
        }
        Long userId = currentUser.currentUserId();
        if (req.accepted()) {
            inv.changeStatus(InvoiceStatus.ACCEPTED, userId);
            history(inv, InvoiceStatus.DELIVERED, InvoiceStatus.ACCEPTED, "Alıcı kabul etti", userId);
        } else {
            if (req.reason() == null || req.reason().isBlank()) {
                throw ValidationFailedException.of("reason", "Ret gerekçesi zorunludur");
            }
            cancellation.reverse(inv, "Alıcı reddetti: " + inv.getInvoiceNo(), userId);
            inv.changeStatus(InvoiceStatus.REJECTED, userId);
            history(inv, InvoiceStatus.DELIVERED, InvoiceStatus.REJECTED, "Alıcı reddetti: " + req.reason(), userId);
        }
        audit.record("INVOICE", id, req.accepted() ? "RECEIVER_ACCEPT" : "RECEIVER_REJECT", null,
                Map.of("reason", req.reason() == null ? "" : req.reason()), userId);
        return invoiceService.toDetail(inv);
    }

    /**
     * Alıcıya ulaşmasından sonra yanıt süresi (parametre, varsayılan 8 gün) geçmiş ve yanıt gelmemiş ticari satış faturalarını kabul edilmiş sayar (BR-11).
     * Zamanlanmış görev çağırır; asOf, testte ve yönetim ekranında tarih verilebilmesi içindir.
     */
    public int autoAcceptExpiredSales(Instant asOf) {
        Map<Long, Integer> expired = new LinkedHashMap<>();
        jdbc.query("""
                select i.id, min(h.changed_at) as delivered_at from invoice i
                join invoice_status_history h on h.invoice_id = i.id and h.to_status = 'DELIVERED'
                where i.direction = 'SALES' and i.status = 'DELIVERED' and i.profile = 'TICARIFATURA'
                group by i.id order by i.id
                """, rs -> {
            Instant delivered = rs.getTimestamp("delivered_at").toInstant();
            // Süre, belgenin ulaştığı gün geçerli olan parametreden okunur (BR-23)
            int days = Integer.parseInt(parameters.get(ParameterService.COMMERCIAL_RESPONSE_DAYS, "8",
                    LocalDate.ofInstant(delivered, TR)));
            if (delivered.isBefore(asOf.minus(days, ChronoUnit.DAYS))) {
                expired.put(rs.getLong("id"), days);
            }
        });
        expired.forEach((id, days) -> {
            Invoice inv = invoiceService.find(id);
            inv.changeStatus(InvoiceStatus.ACCEPTED, null);
            history(inv, InvoiceStatus.DELIVERED, InvoiceStatus.ACCEPTED,
                    days + " gün içinde yanıt gelmedi; kabul edilmiş sayıldı (BR-11)", null);
        });
        if (!expired.isEmpty()) {
            log.info("Süresi dolan {} ticari satış faturası kabul edilmiş sayıldı", expired.size());
        }
        return expired.size();
    }

    /** İtiraz işareti (BR-24): itirazlı faturaya vade hatırlatması gönderilmez. note boşsa itiraz kaldırılır. */
    public InvoiceDetailDto dispute(Long id, String note) {
        Invoice inv = invoiceService.find(id);
        if (!inv.getStatus().isPosted()) {
            throw new BusinessException("Yalnızca onaylanmış fatura itirazlı işaretlenebilir (durum: " + inv.getStatus() + ")");
        }
        Long userId = currentUser.currentUserId();
        boolean on = note != null && !note.isBlank();
        inv.markDisputed(on ? note.trim() : null, userId);
        history(inv, inv.getStatus(), inv.getStatus(), on ? "İtiraz: " + note.trim() : "İtiraz kaldırıldı", userId);
        audit.record("INVOICE", id, on ? "DISPUTE" : "DISPUTE_RESOLVED", null, Map.of("note", on ? note.trim() : ""), userId);
        return invoiceService.toDetail(inv);
    }

    /** Onaylı faturanın UBL-TR XML'i (onaydan önce numara/ETTN olmadığı için üretilmez). */
    @Transactional(readOnly = true)
    public String ublXml(Long id) {
        Invoice inv = invoiceService.find(id);
        if (inv.getEttn() == null) {
            throw new BusinessException("UBL belgesi onaydan sonra üretilir");
        }
        return ubl(inv);
    }

    // ------------------------------------------------------------------ yardımcılar

    private void history(Invoice inv, InvoiceStatus from, InvoiceStatus to, String note, Long userId) {
        historyRepository.save(new InvoiceStatusHistory(inv.getId(), from, to, note, userId));
    }

    private String ubl(Invoice inv) {
        Company company = companyRepository.findFirstByOrderByIdAsc()
                .orElseThrow(() -> new BusinessException("Şirket bilgileri tanımlı değil (company)"));
        Party p = partyService.findByIds(List.of(inv.getPartyId())).get(inv.getPartyId());
        PartyAddress address = p.getAddresses().stream()
                .filter(a -> inv.getBillingAddressId() == null ? a.isDefaultAddress() : a.getId().equals(inv.getBillingAddressId()))
                .findFirst().orElse(p.getAddresses().isEmpty() ? null : p.getAddresses().get(0));
        var customer = new UblInvoiceBuilder.Customer(p.displayName(), p.getFirstName(), p.getLastName(),
                p.getLegalType() == LegalType.INDIVIDUAL, p.getTaxId(), p.getTaxOffice(),
                address == null ? null : address.getAddressLine(), address == null ? null : address.getDistrict(),
                address == null ? null : address.getCity(), p.getEmail());
        Map<Long, String> ublUnits = new HashMap<>();
        unitRepository.findAll().forEach(u -> ublUnits.put(u.getId(), u.getUblCode()));
        Map<Long, UblInvoiceBuilder.LineInfo> info = new HashMap<>();
        for (InvoiceLine l : inv.getLines()) {
            String code = l.getProductId() == null ? null : productService.find(l.getProductId()).getCode();
            info.put(l.getId(), new UblInvoiceBuilder.LineInfo(ublUnits.getOrDefault(l.getUnitId(), "C62"),
                    l.getDescription(), code));
        }
        Invoice original = inv.getOriginalInvoiceId() == null ? null : repository.findById(inv.getOriginalInvoiceId()).orElse(null);
        var supplier = new UblInvoiceBuilder.Supplier(company.getTitle(), company.getTaxId(), company.getTaxOffice(),
                company.getAddress(), company.getDistrict(), company.getCity(), company.getEmail());
        return UblInvoiceBuilder.build(inv, supplier, customer, info,
                original == null ? null : original.getInvoiceNo(), original == null ? null : original.getIssueDate());
    }
}
