package com.sau.erp.inbox.mail;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class XmlBytesTest {

    @Test
    void bildirilen_kodlamayla_okur_ve_bildirimi_utf8_yapar() {
        String xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-9\"?><a>Şişli Ğ ı</a>";
        assertThat(XmlBytes.decode(xml.getBytes(Charset.forName("ISO-8859-9"))))
                .isEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\"?><a>Şişli Ğ ı</a>");
    }

    @Test
    void bom_atilir_bildirim_yoksa_utf8_sayilir() {
        assertThat(XmlBytes.decode("\uFEFF<a>Çağrı</a>".getBytes(StandardCharsets.UTF_8))).isEqualTo("<a>Çağrı</a>");
        assertThat(XmlBytes.decode("\uFEFF<?xml version='1.0' encoding='utf-8'?><a/>".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("<?xml version='1.0' encoding='UTF-8'?><a/>");
    }

    @Test
    void bozuk_veya_bilinmeyen_kodlama_anlasilir_hata_verir() {
        assertThatThrownBy(() -> XmlBytes.decode(new byte[]{'<', (byte) 0xFF, '>'})).hasMessageContaining("karakter kodlaması");
        assertThatThrownBy(() -> XmlBytes.decode("<?xml version=\"1.0\" encoding=\"yok-1\"?><a/>".getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("yok-1");
    }
}
