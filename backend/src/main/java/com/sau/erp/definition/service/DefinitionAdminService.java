package com.sau.erp.definition.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.definition.domain.UnitOfMeasure;
import com.sau.erp.definition.domain.VatRate;
import com.sau.erp.definition.dto.DefinitionUsageDto;
import com.sau.erp.definition.dto.UnitDto;
import com.sau.erp.definition.dto.UnitRequest;
import com.sau.erp.definition.dto.VatRateDto;
import com.sau.erp.definition.dto.VatRateRequest;
import com.sau.erp.definition.repository.UnitOfMeasureRepository;
import com.sau.erp.definition.repository.VatRateRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Birim ve KDV oranı değişiklikleri (TAN-02, TAN-03). Kesilmiş faturanın çıktısı birimin kodunu ve UBL kodunu tanımdan
 * okur; bu yüzden kullanılmış birimin kodları, kullanılmış oranın yüzdesi değişmez ve ikisi de silinmez, pasife alınır.
 */
@Service
@Transactional
public class DefinitionAdminService {

    /** Gelen faturada birimi tanınmayan satırlar bu UBL koduna yazılır (InboxDecisionService). */
    private static final String FALLBACK_UBL = "C62";

    private final UnitOfMeasureRepository units;
    private final VatRateRepository vatRates;
    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public DefinitionAdminService(UnitOfMeasureRepository units, VatRateRepository vatRates, JdbcTemplate jdbc,
                                  CurrentUserService currentUser, AuditService audit) {
        this.units = units;
        this.vatRates = vatRates;
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ birim

    @Transactional(readOnly = true)
    public DefinitionUsageDto unitUsage(Long id) {
        if (!units.existsById(id)) {
            throw new NotFoundException("Birim", id);
        }
        return new DefinitionUsageDto(unitUsed(id),
                count("select count(*) from product where unit_id = ? and is_active", id),
                count("select count(distinct i.id) from invoice i join invoice_line l on l.invoice_id = i.id "
                        + "where i.status = 'DRAFT' and l.unit_id = ?", id));
    }

    public UnitDto createUnit(UnitRequest req) {
        String code = req.code().trim();
        if (units.existsByCodeIgnoreCase(code)) {
            throw duplicateUnit(code);
        }
        UnitOfMeasure u = units.saveAndFlush(new UnitOfMeasure(code, req.name().trim(), req.ublCode().trim()));
        record("UNIT", u.getId(), "CREATE", null, snapshot(u));
        return UnitDto.from(u);
    }

    public UnitDto updateUnit(Long id, UnitRequest req) {
        UnitOfMeasure u = lockUnit(id);
        requireSameVersion(req.version(), u.getVersion());
        String code = req.code().trim();
        String ublCode = req.ublCode().trim();
        boolean codeChanged = !code.equals(u.getCode());
        boolean ublChanged = !ublCode.equals(u.getUblCode());
        if ((codeChanged || ublChanged) && unitUsed(id)) {
            throw ValidationFailedException.of(codeChanged ? "code" : "ublCode",
                    "Kullanılmış birimin kodu ve UBL kodu değişmez, eski faturalarda görünür. Yeni birim ekleyip bunu pasife alın");
        }
        if (ublChanged) {
            requireOtherFallback(u);
        }
        if (codeChanged && units.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw duplicateUnit(code);
        }
        Map<String, Object> before = snapshot(u);
        u.update(code, req.name().trim(), ublCode);
        units.flush();
        if (!before.equals(snapshot(u))) {
            record("UNIT", id, "UPDATE", before, snapshot(u));
        }
        return UnitDto.from(u);
    }

    public UnitDto setUnitActive(Long id, boolean active) {
        UnitOfMeasure u = lockUnit(id);
        if (u.isActive() != active) {
            u.setActive(active);
            units.flush();
            recordActive("UNIT", id, active);
        }
        return UnitDto.from(u);
    }

    public void deleteUnit(Long id) {
        UnitOfMeasure u = lockUnit(id);
        if (unitUsed(id)) {
            throw new BusinessException("Kullanılmış birim silinemez, pasife alınabilir: " + u.getCode() + " (TAN-02)");
        }
        requireOtherFallback(u);
        units.delete(u);
        record("UNIT", id, "DELETE", snapshot(u), null);
    }

    private UnitOfMeasure lockUnit(Long id) {
        return units.findForUpdate(id).orElseThrow(() -> new NotFoundException("Birim", id));
    }

    private boolean unitUsed(Long id) {
        return exists("select exists (select 1 from product where unit_id = ?) "
                + "or exists (select 1 from invoice_line where unit_id = ?) "
                + "or exists (select 1 from despatch_line where unit_id = ?)", id, id, id);
    }

    private void requireOtherFallback(UnitOfMeasure u) {
        if (FALLBACK_UBL.equals(u.getUblCode()) && !units.existsByUblCodeAndIdNot(FALLBACK_UBL, u.getId())) {
            throw new BusinessException("UBL kodu C62 olan en az bir birim kalmalıdır; gelen faturalarda birimi "
                    + "tanınmayan satırlar ona yazılır (TAN-02)");
        }
    }

    private static BusinessException duplicateUnit(String code) {
        return new BusinessException(ErrorCode.CONFLICT, "Bu kodla bir birim zaten var: " + code);
    }

    private static Map<String, Object> snapshot(UnitOfMeasure u) {
        return Map.of("code", u.getCode(), "name", u.getName(), "ublCode", u.getUblCode());
    }

    // ------------------------------------------------------------------ KDV oranı

    @Transactional(readOnly = true)
    public DefinitionUsageDto vatRateUsage(Long id) {
        VatRate v = vatRates.findById(id).orElseThrow(() -> new NotFoundException("KDV oranı", id));
        return new DefinitionUsageDto(vatRateUsed(v),
                count("select count(*) from product where vat_rate_id = ? and is_active", id),
                count("select count(distinct i.id) from invoice i join invoice_line l on l.invoice_id = i.id "
                        + "where i.status = 'DRAFT' and l.vat_rate = ?", v.getRate()));
    }

    public VatRateDto createVatRate(VatRateRequest req) {
        BigDecimal rate = rate(req);
        requireNewRate(rate, null);
        VatRate v = vatRates.saveAndFlush(new VatRate(rate, req.name().trim()));
        record("VAT_RATE", v.getId(), "CREATE", null, snapshot(v));
        return VatRateDto.from(v);
    }

    public VatRateDto updateVatRate(Long id, VatRateRequest req) {
        VatRate v = lockVatRate(id);
        requireSameVersion(req.version(), v.getVersion());
        BigDecimal rate = rate(req);
        if (rate.compareTo(v.getRate()) != 0) {
            if (vatRateUsed(v)) {
                throw ValidationFailedException.of("rate",
                        "Kullanılmış oranın yüzdesi değişmez. Yeni oran ekleyip bunu pasife alın");
            }
            requireNewRate(rate, id);
        }
        Map<String, Object> before = snapshot(v);
        v.update(rate, req.name().trim());
        vatRates.flush();
        if (!before.equals(snapshot(v))) {
            record("VAT_RATE", id, "UPDATE", before, snapshot(v));
        }
        return VatRateDto.from(v);
    }

    public VatRateDto setVatRateActive(Long id, boolean active) {
        VatRate v = lockVatRate(id);
        if (v.isActive() != active) {
            v.setActive(active);
            vatRates.flush();
            recordActive("VAT_RATE", id, active);
        }
        return VatRateDto.from(v);
    }

    public void deleteVatRate(Long id) {
        VatRate v = lockVatRate(id);
        if (vatRateUsed(v)) {
            throw new BusinessException("Kullanılmış KDV oranı silinemez, pasife alınabilir: " + v.getName() + " (TAN-03)");
        }
        vatRates.delete(v);
        record("VAT_RATE", id, "DELETE", snapshot(v), null);
    }

    private VatRate lockVatRate(Long id) {
        return vatRates.findForUpdate(id).orElseThrow(() -> new NotFoundException("KDV oranı", id));
    }

    /** Fatura satırı oranı değer olarak taşır, yabancı anahtarı yoktur; bu yüzden değerle aranır. */
    private boolean vatRateUsed(VatRate v) {
        return exists("select exists (select 1 from product where vat_rate_id = ?) "
                + "or exists (select 1 from invoice_line where vat_rate = ?)", v.getId(), v.getRate());
    }

    private void requireNewRate(BigDecimal rate, Long selfId) {
        vatRates.findByRate(rate).filter(other -> !other.getId().equals(selfId)).ifPresent(other -> {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu oran zaten var: " + other.getName()
                    + (other.isActive() ? "" : " (pasif, yeniden aktifleştirilebilir)"));
        });
    }

    private static BigDecimal rate(VatRateRequest req) {
        return req.rate().setScale(2, RoundingMode.HALF_UP);
    }

    private static Map<String, Object> snapshot(VatRate v) {
        return Map.of("rate", v.getRate(), "name", v.getName());
    }

    // ------------------------------------------------------------------ ortak

    private static void requireSameVersion(Integer requested, Integer current) {
        if (requested == null) {
            throw ValidationFailedException.of("version", "Güncellemede kayıt sürümü (version) zorunludur");
        }
        if (!requested.equals(current)) {
            throw new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                    "Kayıt siz düzenlerken başka biri tarafından değiştirildi. Lütfen sayfayı yenileyin.");
        }
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, args));
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private void recordActive(String type, Long id, boolean active) {
        record(type, id, active ? "ACTIVATE" : "DEACTIVATE", Map.of("active", !active), Map.of("active", active));
    }

    private void record(String type, Long id, String action, Map<String, Object> before, Map<String, Object> after) {
        audit.record(type, id, action, before, after, currentUser.currentUserId());
    }
}
