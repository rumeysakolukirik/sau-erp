package com.sau.erp.finance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class IbanValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {"TR830006200000000012345678", "TR27 0001 0000 0000 0087 6543 21", "tr830006200000000012345678"})
    void gecerli_iban(String iban) {
        assertThat(IbanValidator.isValid(iban)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"TR840006200000000012345678", "TR8300062000000000123456", "1234", ""})
    void gecersiz_iban(String iban) {
        assertThat(IbanValidator.isValid(iban)).isFalse();
    }

    @Test
    void test_yardimcisi_gecerli_iban_uretir() {
        for (int i = 0; i < 20; i++) {
            assertThat(IbanValidator.isValid(FinanceIntegrationTest.iban(i))).isTrue();
        }
    }
}
