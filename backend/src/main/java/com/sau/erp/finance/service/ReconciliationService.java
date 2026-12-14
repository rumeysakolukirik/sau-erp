package com.sau.erp.finance.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.finance.domain.Reconciliation;
import com.sau.erp.finance.dto.ReconciliationDto;
import com.sau.erp.finance.dto.ReconciliationResponseRequest;
import com.sau.erp.finance.repository.ReconciliationRepository;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Cari mutabakat (CAR-09): dönem sonu bakiyesi gönderilir, karşı tarafın onayı/itirazı kaydedilir. */
@Service
@Transactional(readOnly = true)
public class ReconciliationService {

    private final ReconciliationRepository repository;
    private final PartyService partyService;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public ReconciliationService(ReconciliationRepository repository, PartyService partyService,
                                 CurrentUserService currentUser, AuditService audit) {
        this.repository = repository;
        this.partyService = partyService;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    public List<ReconciliationDto> list(Long partyId) {
        return repository.findByPartyIdOrderByPeriodEndDesc(partyId).stream().map(ReconciliationDto::from).toList();
    }

    @Transactional
    public ReconciliationDto create(Long partyId, LocalDate periodEnd) {
        if (periodEnd.isAfter(LocalDate.now())) {
            throw ValidationFailedException.of("periodEnd", "Mutabakat tarihi ileri bir tarih olamaz");
        }
        if (repository.existsByPartyIdAndPeriodEndAndCurrencyCode(partyId, periodEnd, "TRY")) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu tarih için mutabakat zaten gönderilmiş");
        }
        BigDecimal balance = partyService.balanceAsOf(partyId, periodEnd);
        Long userId = currentUser.currentUserId();
        Reconciliation r = repository.save(new Reconciliation(partyId, periodEnd, balance, "TRY", userId));
        audit.record("PARTY", partyId, "RECONCILIATION_SENT", null, Map.of("periodEnd", periodEnd.toString(),
                "balance", balance), userId);
        return ReconciliationDto.from(r);
    }

    @Transactional
    public ReconciliationDto respond(Long id, ReconciliationResponseRequest req) {
        Reconciliation r = repository.findById(id).orElseThrow(() -> new NotFoundException("Mutabakat", id));
        if (r.getStatus() != Reconciliation.Status.SENT) {
            throw new BusinessException("Bu mutabakata zaten yanıt girilmiş");
        }
        if (!req.confirmed() && req.counterpartyBalance() == null) {
            throw ValidationFailedException.of("counterpartyBalance", "İtirazda karşı tarafın bakiyesi girilmelidir");
        }
        BigDecimal theirs = req.confirmed() ? r.getBalance() : req.counterpartyBalance();
        r.respond(req.confirmed(), theirs, req.note(), currentUser.currentUserId());
        return ReconciliationDto.from(r);
    }
}
