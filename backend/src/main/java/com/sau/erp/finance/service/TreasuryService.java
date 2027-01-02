package com.sau.erp.finance.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.idempotency.IdempotencyService;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.finance.IbanValidator;
import com.sau.erp.finance.domain.AccountType;
import com.sau.erp.finance.domain.TreasuryAccount;
import com.sau.erp.finance.domain.TreasuryMovement;
import com.sau.erp.finance.domain.TreasuryMovementType;
import com.sau.erp.finance.dto.AccountDto;
import com.sau.erp.finance.dto.AccountRequest;
import com.sau.erp.finance.dto.AccountStatementDto;
import com.sau.erp.finance.dto.TransferRequest;
import com.sau.erp.finance.dto.TreasuryMovementRequest;
import com.sau.erp.finance.repository.TreasuryAccountRepository;
import com.sau.erp.finance.repository.TreasuryMovementRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Kasa ve banka hesapları, hareketleri, ekstre ve virman (FIN-01, FIN-08, FIN-09). */
@Service
@Transactional(readOnly = true)
public class TreasuryService {

    private static final Logger log = LogManager.getLogger(TreasuryService.class);
    private static final IdempotencyService.Operation TRANSFER =
            new IdempotencyService.Operation("POST /api/v1/treasury-accounts/transfers", 201);

    private final TreasuryAccountRepository accounts;
    private final TreasuryMovementRepository movements;
    private final CurrencyRepository currencies;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final IdempotencyService idempotency;

    public TreasuryService(TreasuryAccountRepository accounts, TreasuryMovementRepository movements,
                           CurrencyRepository currencies, CurrentUserService currentUser, AuditService audit,
                           IdempotencyService idempotency) {
        this.accounts = accounts;
        this.movements = movements;
        this.currencies = currencies;
        this.currentUser = currentUser;
        this.audit = audit;
        this.idempotency = idempotency;
    }

    public List<AccountDto> list() {
        return accounts.findAllByOrderByAccountTypeAscCodeAsc().stream()
                .map(a -> AccountDto.from(a, movements.balance(a.getId()))).toList();
    }

    public TreasuryAccount find(Long id) {
        return accounts.findById(id).orElseThrow(() -> new NotFoundException("Kasa/banka hesabı", id));
    }

    /** İşlem yapılacak hesap: aktif ve belge para birimiyle aynı olmalı. */
    public TreasuryAccount requireUsable(Long id, String currency) {
        TreasuryAccount a = find(id);
        if (!a.isActive()) {
            throw new BusinessException("Pasif hesaba işlem yapılamaz: " + a.getCode());
        }
        if (currency != null && !a.getCurrencyCode().equals(currency)) {
            throw new BusinessException("Hesap " + a.getCode() + " " + a.getCurrencyCode()
                    + " cinsinden; işlem para birimi " + currency);
        }
        return a;
    }

    @Transactional
    public AccountDto create(AccountRequest req) {
        TreasuryAccount a = new TreasuryAccount(req.code().trim());
        apply(a, req, null);
        a = accounts.save(a);
        log.info("Kasa/banka hesabı oluşturuldu: {} {}", a.getAccountType(), a.getCode());
        return AccountDto.from(a, BigDecimal.ZERO);
    }

    @Transactional
    public AccountDto update(Long id, AccountRequest req) {
        TreasuryAccount a = find(id);
        if (req.accountType() != a.getAccountType() || !currencyOf(req).equals(a.getCurrencyCode())) {
            if (movements.balance(id).signum() != 0) {
                throw new BusinessException("Bakiyesi olan hesabın türü veya para birimi değiştirilemez");
            }
        }
        apply(a, req, id);
        return AccountDto.from(a, movements.balance(id));
    }

    @Transactional
    public AccountDto setActive(Long id, boolean active) {
        TreasuryAccount a = find(id);
        if (!active && movements.balance(id).signum() != 0) {
            throw new BusinessException("Bakiyesi sıfır olmayan hesap pasife alınamaz");
        }
        a.setActive(active);
        return AccountDto.from(a, movements.balance(id));
    }

    public AccountStatementDto statement(Long id, LocalDate from, LocalDate to) {
        TreasuryAccount a = find(id);
        LocalDate start = from != null ? from : LocalDate.now().withDayOfYear(1);
        LocalDate end = to != null ? to : LocalDate.now();
        BigDecimal opening = movements.balanceBefore(id, start);
        BigDecimal running = opening;
        BigDecimal in = BigDecimal.ZERO;
        BigDecimal out = BigDecimal.ZERO;
        List<AccountStatementDto.Line> lines = new ArrayList<>();
        for (TreasuryMovement m : movements.findByAccountIdAndMovementDateBetweenOrderByMovementDateAscIdAsc(id, start, end)) {
            running = running.add(m.signedAmount());
            in = in.add(m.getAmountIn());
            out = out.add(m.getAmountOut());
            lines.add(new AccountStatementDto.Line(m.getId(), m.getMovementDate(), m.getMovementType(), m.getDescription(),
                    m.getAmountIn(), m.getAmountOut(), running, m.getPaymentId(), m.getChequeId()));
        }
        return new AccountStatementDto(id, a.getCode(), a.getCurrencyCode(), start, end, opening, in, out, running, lines);
    }

    @Transactional
    public AccountStatementDto.Line addManual(Long accountId, TreasuryMovementRequest req) {
        if (!req.movementType().isManual()) {
            throw ValidationFailedException.of("movementType", "Elle yalnızca masraf, gelir veya açılış girilebilir");
        }
        TreasuryAccount a = requireUsable(accountId, null);
        BigDecimal signed = req.movementType() == TreasuryMovementType.EXPENSE ? req.amount().negate() : req.amount();
        TreasuryMovement m = post(a, req.movementDate(), req.movementType(), signed, req.description(), null, null, null);
        audit.record("TREASURY_ACCOUNT", accountId, "MANUAL_" + req.movementType().name(), null,
                Map.of("amount", req.amount(), "description", req.description()), currentUser.currentUserId());
        return new AccountStatementDto.Line(m.getId(), m.getMovementDate(), m.getMovementType(), m.getDescription(),
                m.getAmountIn(), m.getAmountOut(), movements.balance(accountId), null, null);
    }

    /**
     * Virmanı yazar ve iki hareketi bağlayan grup numarasını döner. Aynı anahtarla gelen ikinci istek yeni hareket
     * yazmaz; ilk virmanın grubu, kimliği saklanan çıkış hareketinden okunur.
     */
    @Transactional
    public UUID transfer(String idempotencyKey, TransferRequest req) {
        return idempotency.execute(idempotencyKey, TRANSFER, req, () -> transfer(req), TreasuryMovement::getId,
                id -> movements.findById(id).orElseThrow(() -> new NotFoundException("Kasa/banka hareketi", id)))
                .getTransferGroup();
    }

    /** @return çıkış hareketi */
    private TreasuryMovement transfer(TransferRequest req) {
        if (req.fromAccountId().equals(req.toAccountId())) {
            throw ValidationFailedException.of("toAccountId", "Kaynak ve hedef hesap aynı olamaz");
        }
        TreasuryAccount from = requireUsable(req.fromAccountId(), null);
        TreasuryAccount to = requireUsable(req.toAccountId(), from.getCurrencyCode());
        UUID group = UUID.randomUUID();
        String desc = req.description() != null ? req.description() : "Virman " + from.getCode() + " → " + to.getCode();
        TreasuryMovement out = post(from, req.movementDate(), TreasuryMovementType.TRANSFER_OUT, req.amount().negate(), desc,
                null, null, group);
        post(to, req.movementDate(), TreasuryMovementType.TRANSFER_IN, req.amount(), desc, null, null, group);
        log.info("Virman {}: {} → {} {}", group, from.getCode(), to.getCode(), req.amount());
        return out;
    }

    /**
     * Hareket yazar. Kasa eksiye düşemez (nakit fiziksel olarak yoksa çıkamaz); banka hesabında
     * eksi bakiye (kredili mevduat) serbesttir. Kasa satırı bakiye okunmadan kilitlenir: aynı anda gelen ikinci çıkış
     * bekler ve ilkinden kalan bakiyeyi görür. Girişler beklemez.
     */
    @Transactional
    public TreasuryMovement post(TreasuryAccount a, LocalDate date, TreasuryMovementType type, BigDecimal signedAmount,
                                 String description, Long paymentId, Long chequeId, UUID group) {
        if (signedAmount.signum() < 0 && a.getAccountType() == AccountType.CASH) {
            accounts.lock(a.getId());
            BigDecimal balance = movements.balance(a.getId());
            if (balance.add(signedAmount).signum() < 0) {
                throw new BusinessException("Kasada yeterli nakit yok: " + a.getCode() + " bakiye "
                        + balance.toPlainString() + ", çıkış " + signedAmount.negate().toPlainString());
            }
        }
        return movements.save(new TreasuryMovement(a.getId(), date, type, signedAmount, description, paymentId,
                chequeId, group, currentUser.currentUserId()));
    }

    /** Tahsilat/ödeme iptalinde o fişin kasa/banka hareketlerini ters kayıtla geri alır. */
    @Transactional
    public void reversePayment(Long paymentId, LocalDate date, String description) {
        Long userId = currentUser.currentUserId();
        for (TreasuryMovement m : movements.findByPaymentIdAndReversalOfIdIsNull(paymentId)) {
            if (m.getMovementType() != TreasuryMovementType.REVERSAL) {
                TreasuryAccount a = find(m.getAccountId());
                post(a, date, TreasuryMovementType.REVERSAL, m.signedAmount().negate(), description, paymentId,
                        m.getChequeId(), null);
            }
        }
        log.debug("Ödeme {} kasa/banka ters kaydı, kullanıcı {}", paymentId, userId);
    }

    private void apply(TreasuryAccount a, AccountRequest req, Long selfId) {
        String code = req.code().trim();
        if (selfId == null ? accounts.existsByCode(code) : accounts.existsByCodeAndIdNot(code, selfId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir hesap zaten var: " + code);
        }
        String currency = currencyOf(req);
        if (!currencies.existsById(currency)) {
            throw ValidationFailedException.of("currencyCode", "Tanımlı olmayan para birimi: " + currency);
        }
        String iban = IbanValidator.normalize(req.iban());
        if (req.accountType() == AccountType.BANK) {
            if (req.bankName() == null || req.bankName().isBlank()) {
                throw ValidationFailedException.of("bankName", "Banka hesabında banka adı zorunludur");
            }
            if (!IbanValidator.isValid(iban)) {
                throw ValidationFailedException.of("iban", "Geçerli bir IBAN giriniz (TR ile başlayan 26 karakter)");
            }
            if (selfId == null ? accounts.existsByIban(iban) : accounts.existsByIbanAndIdNot(iban, selfId)) {
                throw new BusinessException(ErrorCode.CONFLICT, "Bu IBAN başka bir hesapta kayıtlı");
            }
        }
        a.apply(code, req.name().trim(), req.accountType(), currency, trim(req.bankName()), trim(req.branchName()), iban);
    }

    private static String currencyOf(AccountRequest req) {
        return req.currencyCode() == null ? "TRY" : req.currencyCode();
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
