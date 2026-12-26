package com.sau.erp.finance.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.finance.domain.AccountType;
import com.sau.erp.finance.domain.Cheque;
import com.sau.erp.finance.domain.ChequeDirection;
import com.sau.erp.finance.domain.ChequeMovement;
import com.sau.erp.finance.domain.ChequeStatus;
import com.sau.erp.finance.domain.Payment;
import com.sau.erp.finance.domain.PaymentDirection;
import com.sau.erp.finance.domain.TreasuryAccount;
import com.sau.erp.finance.domain.TreasuryMovementType;
import com.sau.erp.finance.dto.ChequeActionRequest;
import com.sau.erp.finance.dto.ChequeDto;
import com.sau.erp.finance.repository.ChequeMovementRepository;
import com.sau.erp.finance.repository.ChequeRepository;
import com.sau.erp.finance.repository.PaymentRepository;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Çek/senet portföyü (FIN-06, FIN-07; İş Analiz §7.3):
 * alınan çek PORTFÖYDE → BANKADA → TAHSİL / KARŞILIKSIZ → İADE; portföyden ciro (ödemede);
 * kendi çekimiz VERİLDİ → ÖDENDİ. Her geçiş cheque_movement'a yazılır.
 */
@Service
@Transactional(readOnly = true)
public class ChequeService {

    private static final Logger log = LogManager.getLogger(ChequeService.class);

    private final ChequeRepository cheques;
    private final ChequeMovementRepository movements;
    private final TreasuryService treasury;
    private final PartyService partyService;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final PaymentRepository payments;
    private final PaymentAllocationService allocationService;

    public ChequeService(ChequeRepository cheques, ChequeMovementRepository movements, TreasuryService treasury,
                         PartyService partyService, CurrentUserService currentUser, AuditService audit,
                         PaymentRepository payments, PaymentAllocationService allocationService) {
        this.cheques = cheques;
        this.movements = movements;
        this.treasury = treasury;
        this.partyService = partyService;
        this.currentUser = currentUser;
        this.audit = audit;
        this.payments = payments;
        this.allocationService = allocationService;
    }

    // ------------------------------------------------------------------ sorgular

    public PageResponse<ChequeDto> search(ChequeDirection direction, ChequeStatus status, LocalDate dueBefore,
                                          Long partyId, int page, int size) {
        var directions = direction == null ? EnumSet.allOf(ChequeDirection.class) : EnumSet.of(direction);
        var statuses = status == null ? EnumSet.allOf(ChequeStatus.class) : EnumSet.of(status);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Order.asc("dueDate"), Sort.Order.asc("id")));
        var result = cheques.search(directions, statuses, dueBefore != null ? dueBefore : LocalDate.of(9999, 12, 31),
                partyId == null ? 0L : partyId, pageable);
        Set<Long> partyIds = new HashSet<>();
        result.getContent().forEach(c -> {
            partyIds.add(c.getPartyId());
            if (c.getCurrentHolderPartyId() != null) partyIds.add(c.getCurrentHolderPartyId());
        });
        Map<Long, Party> parties = partyService.findByIds(partyIds);
        return PageResponse.of(result, c -> toDto(c, parties, false));
    }

    public ChequeDto get(Long id) {
        Cheque c = find(id);
        Set<Long> ids = new HashSet<>(List.of(c.getPartyId()));
        if (c.getCurrentHolderPartyId() != null) ids.add(c.getCurrentHolderPartyId());
        return toDto(c, partyService.findByIds(ids), true);
    }

    // ------------------------------------------------------------------ tahsilat / ödeme ile

    /** Tahsilat veya ödeme fişiyle portföye giren / verilen çek-senet. */
    @Transactional
    public Cheque register(Cheque cheque, LocalDate date, Long userId) {
        try {
            Cheque saved = cheques.saveAndFlush(cheque);
            movements.save(new ChequeMovement(saved.getId(), null, saved.getStatus(), date, saved.getPartyId(),
                    saved.getAccountId(), saved.getDirection() == ChequeDirection.RECEIVED ? "Portföye alındı" : "Verildi",
                    userId));
            return saved;
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "Bu bankanın " + cheque.getSerialNo() + " seri numaralı çeki portföyde zaten kayıtlı");
        }
    }

    /** Ödemede portföydeki müşteri çekinin tedarikçiye cirosu. Tutar ve para birimi aynı olmalı. */
    @Transactional
    public Cheque endorse(Long chequeId, Long toPartyId, BigDecimal amount, String currency, LocalDate date, Long userId) {
        Cheque c = find(chequeId);
        if (c.getDirection() != ChequeDirection.RECEIVED || c.getStatus() != ChequeStatus.PORTFOLIO) {
            throw new BusinessException("Yalnızca portföydeki alınan çek/senet ciro edilebilir");
        }
        if (c.getAmount().compareTo(amount) != 0 || !c.getCurrencyCode().equals(currency)) {
            throw ValidationFailedException.of("amount", "Ödeme tutarı ciro edilen çekin tutarına eşit olmalıdır ("
                    + c.getAmount().toPlainString() + " " + c.getCurrencyCode() + ")");
        }
        transition(c, ChequeStatus.ENDORSED, date, toPartyId, null, "Ciro edildi", userId);
        return c;
    }

    /** Fiş iptali: çek/senet işlem görmemişse geri alınır. */
    @Transactional
    public void revertForCancelledPayment(Long chequeId, PaymentDirection direction, Long userId) {
        Cheque c = find(chequeId);
        LocalDate today = LocalDate.now();
        if (direction == PaymentDirection.PAYMENT && c.getStatus() == ChequeStatus.ENDORSED) {
            transition(c, ChequeStatus.PORTFOLIO, today, null, null, "Ciro fişi iptal edildi; portföye döndü", userId);
            return;
        }
        boolean untouched = (c.getDirection() == ChequeDirection.RECEIVED && c.getStatus() == ChequeStatus.PORTFOLIO)
                || (c.getDirection() == ChequeDirection.ISSUED && c.getStatus() == ChequeStatus.ISSUED);
        if (!untouched) {
            throw new BusinessException("Çek/senet işlem görmüş (" + c.getStatus() + "); fiş iptal edilemez");
        }
        transition(c, ChequeStatus.RETURNED, today, null, null, "Fiş iptal edildi", userId);
    }

    // ------------------------------------------------------------------ portföy işlemleri

    /** Alınan çeki tahsil için bankaya verir. */
    @Transactional
    public ChequeDto deposit(Long id, ChequeActionRequest req) {
        Cheque c = received(id, ChequeStatus.PORTFOLIO);
        TreasuryAccount bank = account(req, c, AccountType.BANK);
        transition(c, ChequeStatus.IN_BANK, date(req), null, bank.getId(), note(req, "Tahsile verildi"), userId());
        return get(id);
    }

    /** Tahsil: bankadaki çek bankaya, portföydeki çek/senet (elden) seçilen hesaba girer. */
    @Transactional
    public ChequeDto collect(Long id, ChequeActionRequest req) {
        Cheque c = find(id);
        if (c.getDirection() != ChequeDirection.RECEIVED
                || (c.getStatus() != ChequeStatus.IN_BANK && c.getStatus() != ChequeStatus.PORTFOLIO)) {
            throw new BusinessException("Yalnızca portföydeki veya bankadaki alınan çek/senet tahsil edilir");
        }
        TreasuryAccount target = c.getStatus() == ChequeStatus.IN_BANK && (req == null || req.accountId() == null)
                ? treasury.requireUsable(c.getAccountId(), c.getCurrencyCode())
                : account(req, c, null);
        treasury.post(target, date(req), TreasuryMovementType.CHEQUE_COLLECT, c.getAmount(),
                "Çek/senet tahsili " + c.getSerialNo(), null, c.getId(), null);
        transition(c, ChequeStatus.COLLECTED, date(req), null, target.getId(), note(req, "Tahsil edildi"), userId());
        return get(id);
    }

    /**
     * Karşılıksız: müşteri yeniden borçlanır (tahsilatla düşen alacak geri gelir). Çekin tahsilat fişinin
     * fatura kapamaları da kaldırılır; aksi halde cari borçlu olduğu halde fatura "ödendi" görünür,
     * açık faturalar ve yaşlandırmada çıkmaz, yeni tahsilat da o faturaya kapatılamazdı.
     */
    @Transactional
    public ChequeDto bounce(Long id, ChequeActionRequest req) {
        // Önce fiş kilitlenir, çekin durumu sonra okunur: aynı anda gelen kapama ya da iptal bu işlemle sıraya girer.
        List<Payment> collections = payments.findPostedCollectionIds(id).stream().map(allocationService::lockPayment).toList();
        Cheque c = find(id);
        if (c.getDirection() != ChequeDirection.RECEIVED
                || (c.getStatus() != ChequeStatus.IN_BANK && c.getStatus() != ChequeStatus.PORTFOLIO)) {
            throw new BusinessException("Yalnızca portföydeki veya bankadaki alınan çek karşılıksız işaretlenir");
        }
        Long userId = userId();
        partyService.postCheque(c.getPartyId(), c.getId(), date(req), "Karşılıksız çek/senet " + c.getSerialNo(),
                c.getAmount(), BigDecimal.ZERO, c.getCurrencyCode(), userId);
        transition(c, ChequeStatus.BOUNCED, date(req), null, null, note(req, "Karşılıksız"), userId);
        BigDecimal released = BigDecimal.ZERO;
        for (Payment p : collections) {
            released = released.add(allocationService.releaseAll(p, userId));
        }
        audit.record("CHEQUE", id, "BOUNCE", null, Map.of("amount", c.getAmount(), "releasedAllocation", released),
                userId);
        log.warn("Karşılıksız çek: {} cari={} tutar={}", c.getSerialNo(), c.getPartyId(), c.getAmount());
        return get(id);
    }

    /** Karşılıksız çek/senet müşteriye iade edildi (fiziksel iade, muhasebe etkisi yok). */
    @Transactional
    public ChequeDto returnToParty(Long id, ChequeActionRequest req) {
        Cheque c = received(id, ChequeStatus.BOUNCED);
        transition(c, ChequeStatus.RETURNED, date(req), null, null, note(req, "Müşteriye iade edildi"), userId());
        return get(id);
    }

    /** Kendi çekimizin/senedimizin vadesinde ödenmesi: bankadan (veya seçilen hesaptan) çıkış. */
    @Transactional
    public ChequeDto pay(Long id, ChequeActionRequest req) {
        Cheque c = find(id);
        if (c.getDirection() != ChequeDirection.ISSUED || c.getStatus() != ChequeStatus.ISSUED) {
            throw new BusinessException("Yalnızca verilmiş ve ödenmemiş kendi çekimiz/senedimiz ödenir");
        }
        TreasuryAccount source = (req == null || req.accountId() == null) && c.getAccountId() != null
                ? treasury.requireUsable(c.getAccountId(), c.getCurrencyCode())
                : account(req, c, null);
        treasury.post(source, date(req), TreasuryMovementType.CHEQUE_PAY, c.getAmount().negate(),
                "Çek/senet ödemesi " + c.getSerialNo(), null, c.getId(), null);
        transition(c, ChequeStatus.PAID, date(req), null, source.getId(), note(req, "Ödendi"), userId());
        return get(id);
    }

    // ------------------------------------------------------------------ yardımcılar

    private Cheque find(Long id) {
        return cheques.findById(id).orElseThrow(() -> new NotFoundException("Çek/senet", id));
    }

    private Cheque received(Long id, ChequeStatus required) {
        Cheque c = find(id);
        if (c.getDirection() != ChequeDirection.RECEIVED || c.getStatus() != required) {
            throw new BusinessException("Bu işlem için çek/senet " + required + " durumunda olmalıdır (şu an " + c.getStatus() + ")");
        }
        return c;
    }

    private TreasuryAccount account(ChequeActionRequest req, Cheque c, AccountType required) {
        if (req == null || req.accountId() == null) {
            throw ValidationFailedException.of("accountId", "Hesap seçilmelidir");
        }
        TreasuryAccount a = treasury.requireUsable(req.accountId(), c.getCurrencyCode());
        if (required != null && a.getAccountType() != required) {
            throw ValidationFailedException.of("accountId", "Banka hesabı seçilmelidir");
        }
        return a;
    }

    private void transition(Cheque c, ChequeStatus to, LocalDate date, Long holder, Long accountId, String note, Long userId) {
        ChequeStatus from = c.getStatus();
        c.moveTo(to, holder, accountId);
        movements.save(new ChequeMovement(c.getId(), from, to, date, holder, accountId, note, userId));
        log.info("Çek/senet {} {}: {} → {}", c.getSerialNo(), c.getId(), from, to);
    }

    private ChequeDto toDto(Cheque c, Map<Long, Party> parties, boolean withMovements) {
        Party p = parties.get(c.getPartyId());
        Party holder = c.getCurrentHolderPartyId() == null ? null : parties.get(c.getCurrentHolderPartyId());
        String accountCode = c.getAccountId() == null ? null : treasury.find(c.getAccountId()).getCode();
        List<ChequeDto.Movement> history = !withMovements ? List.of()
                : movements.findByChequeIdOrderByIdAsc(c.getId()).stream()
                .map(m -> new ChequeDto.Movement(m.getFromStatus(), m.getToStatus(), m.getMovementDate(), m.getNote(),
                        m.getCreatedAt())).toList();
        return new ChequeDto(c.getId(), c.getKind(), c.getDirection(), c.getStatus(), c.getSerialNo(), c.getPartyId(),
                p == null ? null : p.getCode(), p == null ? null : p.displayName(), c.getDrawerName(), c.getBankName(),
                c.getBranchName(), c.getIssueDate(), c.getDueDate(), c.getAmount(), c.getCurrencyCode(),
                c.getCurrentHolderPartyId(), holder == null ? null : holder.displayName(), c.getAccountId(), accountCode,
                ChronoUnit.DAYS.between(LocalDate.now(), c.getDueDate()), history);
    }

    private Long userId() {
        return currentUser.currentUserId();
    }

    private static LocalDate date(ChequeActionRequest req) {
        return req == null || req.date() == null ? LocalDate.now() : req.date();
    }

    private static String note(ChequeActionRequest req, String fallback) {
        return req == null || req.note() == null || req.note().isBlank() ? fallback : req.note();
    }
}
