package com.sau.erp.attachment;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AttachmentNameTest {

    @ParameterizedTest
    @CsvSource(nullValues = "YOK", value = {
            "Şubat İrsaliyesi.png, Şubat İrsaliyesi.png",
            "../../etc/passwd.pdf, passwd.pdf",
            "C:\\belgeler\\fatura.pdf, fatura.pdf",
            "klasor/, dosya",
            "YOK, dosya"})
    void dosya_adindan_yalnizca_son_parca_alinir(String gelen, String beklenen) {
        assertThat(AttachmentService.baseName(gelen)).isEqualTo(beklenen);
    }
}
