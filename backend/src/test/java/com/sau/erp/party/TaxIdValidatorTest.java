package com.sau.erp.party;

import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.service.TaxIdValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TaxIdValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {"1234567890", "9876543217", "4567890128", "2222222224", "1357924685"})
    void gecerli_vkn(String vkn) {
        assertThat(TaxIdValidator.isValidVkn(vkn)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567891", "123456789", "12345678901", "12345A7890", ""})
    void gecersiz_vkn(String vkn) {
        assertThat(TaxIdValidator.isValidVkn(vkn)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"10000000146", "12345678950", "98765432150", "11111111111"})
    void gecerli_tckn(String tckn) {
        assertThat(TaxIdValidator.isValidTckn(tckn)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"10000000147", "01234567890", "1234567890", "1234567895a"})
    void gecersiz_tckn(String tckn) {
        assertThat(TaxIdValidator.isValidTckn(tckn)).isFalse();
    }

    @Test
    void kisi_turune_gore_dogru_algoritma_secilir() {
        assertThat(TaxIdValidator.validate(LegalType.CORPORATE, "1234567890")).isNull();
        assertThat(TaxIdValidator.validate(LegalType.CORPORATE, "10000000146")).contains("VKN");
        assertThat(TaxIdValidator.validate(LegalType.INDIVIDUAL, "10000000146")).isNull();
        assertThat(TaxIdValidator.validate(LegalType.INDIVIDUAL, "1234567890")).contains("TCKN");
        assertThat(TaxIdValidator.validate(LegalType.INDIVIDUAL, " ")).isEqualTo("VKN/TCKN zorunludur");
    }
}
