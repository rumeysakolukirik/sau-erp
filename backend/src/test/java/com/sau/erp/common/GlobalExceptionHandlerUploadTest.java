package com.sau.erp.common;

import com.sau.erp.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.assertj.core.api.Assertions.assertThat;

/** Sunucu boyut sınırı aşıldığında 500 yerine alan bazlı 400 döner. */
class GlobalExceptionHandlerUploadTest {

    @Test
    void boyut_siniri_asilinca_400_ve_turkce_mesaj() {
        var response = new GlobalExceptionHandler().handleUploadTooLarge(new MaxUploadSizeExceededException(10_485_760));

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isFalse();
        assertThat(response.getBody().error().code()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().error().details()).hasSize(1);
        assertThat(response.getBody().error().details().get(0).field()).isEqualTo("file");
        assertThat(response.getBody().error().details().get(0).message()).contains("10 MB");
    }
}
