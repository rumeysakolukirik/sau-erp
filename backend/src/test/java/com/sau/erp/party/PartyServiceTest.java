package com.sau.erp.party;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.security.Roles;
import com.sau.erp.definition.repository.CurrencyRepository;
import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;
import com.sau.erp.party.domain.PartyRole;
import com.sau.erp.party.dto.BalanceDto;
import com.sau.erp.party.dto.PartyRequest;
import com.sau.erp.party.einvoice.EInvoiceRegistryClient;
import com.sau.erp.party.repository.PartyRepository;
import com.sau.erp.party.repository.PartyTransactionRepository;
import com.sau.erp.party.service.PartyService;
import com.sau.erp.user.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartyServiceTest {

    @Mock PartyRepository partyRepository;
    @Mock PartyTransactionRepository transactionRepository;
    @Mock CurrencyRepository currencyRepository;
    @Mock EInvoiceRegistryClient eInvoiceRegistry;
    @Mock CurrentUserService currentUser;
    @Mock AuditService audit;

    @InjectMocks PartyService service;

    @BeforeEach
    void setUp() {
        when(currencyRepository.existsById("TRY")).thenReturn(true);
        when(partyRepository.findFirstByTaxId(any())).thenReturn(Optional.empty());
        when(currentUser.currentUserId()).thenReturn(1L);
    }

    private void loggedInAs(String... roles) {
        List<String> list = List.of(roles);
        when(currentUser.hasRole(any())).thenAnswer(inv -> list.contains(inv.<String>getArgument(0)));
    }

    private static PartyRequest corporate(PartyRole role, String taxId, BigDecimal riskLimit) {
        return new PartyRequest("M001", role, LegalType.CORPORATE, "Örnek Ticaret A.Ş.", null, null, taxId,
                "Sakarya", "TRY", 30, riskLimit, null, null, null, List.of(), List.of(), null);
    }

    @Test
    void gecersiz_vkn_taxId_alaninda_dogrulama_hatasi_verir() {
        loggedInAs(Roles.MUHASEBE);

        assertThatThrownBy(() -> service.create(corporate(PartyRole.CUSTOMER, "1234567891", null)))
                .isInstanceOf(ValidationFailedException.class)
                .satisfies(e -> assertThat(((ValidationFailedException) e).violations())
                        .anySatisfy(v -> assertThat(v.field()).isEqualTo("taxId")));
        verify(partyRepository, never()).save(any());
    }

    @Test
    void tuzel_kiside_unvan_zorunlu() {
        loggedInAs(Roles.MUHASEBE);
        var req = new PartyRequest("M002", PartyRole.CUSTOMER, LegalType.CORPORATE, " ", null, null,
                "1234567890", null, null, null, null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ValidationFailedException.class)
                .satisfies(e -> assertThat(((ValidationFailedException) e).violations())
                        .extracting(v -> v.field()).contains("title"));
    }

    @Test
    void satis_rolu_tedarikci_olusturamaz() {
        loggedInAs(Roles.SATIS);

        assertThatThrownBy(() -> service.create(corporate(PartyRole.SUPPLIER, "1234567890", null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code()).isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void risk_limitini_yalnizca_yonetici_belirler() {
        loggedInAs(Roles.MUHASEBE);

        assertThatThrownBy(() -> service.create(corporate(PartyRole.CUSTOMER, "1234567890", new BigDecimal("1000"))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code()).isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void ayni_vkn_ile_ikinci_cari_acilamaz() {
        loggedInAs(Roles.MUHASEBE);
        Party existing = new Party("ESKI", 1L);
        existing.applyIdentity(PartyRole.CUSTOMER, LegalType.CORPORATE, "Eski Firma", null, null, "1234567890", null);
        when(partyRepository.findFirstByTaxId("1234567890")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.create(corporate(PartyRole.CUSTOMER, "1234567890", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("ESKI")
                .extracting(e -> ((BusinessException) e).code()).isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    void risk_hesabi_limit_asimini_ve_kullanilabilir_riski_dogru_verir() {
        BalanceDto over = PartyService.toBalance(new BigDecimal("1000"), new BigDecimal("1200"));
        assertThat(over.riskExceeded()).isTrue();
        assertThat(over.availableRisk()).isEqualByComparingTo("-200");

        BalanceDto creditBalance = PartyService.toBalance(new BigDecimal("1000"), new BigDecimal("-300"));
        assertThat(creditBalance.availableRisk()).isEqualByComparingTo("1000");
        assertThat(creditBalance.riskExceeded()).isFalse();

        BalanceDto noLimit = PartyService.toBalance(null, new BigDecimal("5000"));
        assertThat(noLimit.availableRisk()).isNull();
        assertThat(noLimit.riskExceeded()).isFalse();
    }

}
