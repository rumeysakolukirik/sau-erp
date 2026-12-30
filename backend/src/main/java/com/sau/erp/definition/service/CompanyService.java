package com.sau.erp.definition.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.definition.domain.Company;
import com.sau.erp.definition.dto.CompanyDto;
import com.sau.erp.definition.dto.CompanyRequest;
import com.sau.erp.definition.repository.CompanyRepository;
import com.sau.erp.party.service.TaxIdValidator;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Belgeleri düzenleyen şirketin bilgisi (TAN-01). Her değişiklik yeni bir sürümdür. Fatura onayda, transfer sevkte o
 * günkü sürüme bağlanır; PDF ve UBL her istendiğinde yeniden üretildiği için çıktının aynı kalması buna dayanır.
 */
@Service
@Transactional(readOnly = true)
public class CompanyService {

    private final CompanyRepository repository;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public CompanyService(CompanyRepository repository, CurrentUserService currentUser, AuditService audit) {
        this.repository = repository;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    public CompanyDto get() {
        return CompanyDto.from(current());
    }

    /** Yeni düzenlenecek belgelerde kullanılacak bilgi. */
    public Company current() {
        return repository.findFirstByOrderByIdDesc()
                .orElseThrow(() -> new BusinessException("Şirket bilgileri tanımlı değil (company)"));
    }

    /** Belgenin bağlı olduğu sürüm; belge bizim düzenlediğimiz bir belge değilse (alış faturası) geçerli bilgi. */
    public Company ofDocument(Long companyId) {
        return companyId == null ? current() : repository.findById(companyId).orElseThrow();
    }

    public Company ofInvoice(Long invoiceId) {
        return ofDocument(repository.companyIdOfInvoice(invoiceId));
    }

    public Company ofTransfer(Long transferId) {
        return ofDocument(repository.companyIdOfTransfer(transferId));
    }

    @Transactional
    public CompanyDto update(CompanyRequest request) {
        CompanyRequest req = request.cleaned();
        if (!TaxIdValidator.isValidVkn(req.taxId())) {
            throw ValidationFailedException.of("taxId", "Geçerli bir VKN giriniz (10 hane, kontrol hanesi tutmalı)");
        }
        Company before = current();
        if (!before.getId().equals(req.id())) {
            throw changedMeanwhile();
        }
        if (CompanyDto.from(before).toRequest().equals(req)) {
            return CompanyDto.from(before);
        }
        Long userId = currentUser.currentUserId();
        Company saved;
        try {
            saved = repository.saveAndFlush(new Company(req, before.getId(), userId));
        } catch (DataIntegrityViolationException e) {
            throw changedMeanwhile(); // aynı sürümün yerine bu sırada başka kayıt geçti (uq_company_replaces)
        }
        audit.record("COMPANY", saved.getId(), "UPDATE", snapshot(before), snapshot(saved), userId);
        return CompanyDto.from(saved);
    }

    private static BusinessException changedMeanwhile() {
        return new BusinessException(ErrorCode.CONCURRENT_UPDATE,
                "Şirket bilgisi siz düzenlerken başka biri tarafından değiştirildi. Lütfen sayfayı yenileyin.");
    }

    private static Map<String, Object> snapshot(Company c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", c.getTitle());
        m.put("taxId", c.getTaxId());
        m.put("taxOffice", c.getTaxOffice());
        m.put("address", c.getAddress());
        m.put("district", c.getDistrict());
        m.put("city", c.getCity());
        m.put("phone", c.getPhone());
        m.put("email", c.getEmail());
        m.put("webSite", c.getWebSite());
        m.put("eInvoiceAlias", c.getEInvoiceAlias());
        m.put("tradeRegistryNo", c.getTradeRegistryNo());
        m.put("mersisNo", c.getMersisNo());
        return m;
    }
}
