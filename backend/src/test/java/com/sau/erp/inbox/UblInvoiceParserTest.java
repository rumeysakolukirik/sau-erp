package com.sau.erp.inbox;

import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.inbox.service.UblInvoiceParser;
import com.sau.erp.invoice.domain.InvoiceProfile;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UblInvoiceParserTest {

    @Test
    void uygulamanin_urettigi_ubl_geri_okunur() {
        String xml = UblTestDocuments.incoming("2718281825", "Tedarik A.Ş.", "TED2027000000009",
                InvoiceProfile.TICARIFATURA, "VIDA-M6", "3", "100");

        UblInvoiceParser.Parsed p = UblInvoiceParser.parse(xml);

        assertThat(p.senderTaxId()).isEqualTo("2718281825");
        assertThat(p.senderTitle()).isEqualTo("Tedarik A.Ş.");
        assertThat(p.invoiceNo()).isEqualTo("TED2027000000009");
        assertThat(p.profile()).isEqualTo("TICARIFATURA");
        assertThat(p.payableAmount()).isEqualByComparingTo("360.00");
        assertThat(p.vatTotal()).isEqualByComparingTo("60.00");
        assertThat(p.lines()).hasSize(1);
        assertThat(p.lines().get(0).sellerItemCode()).isEqualTo("VIDA-M6");
        assertThat(p.lines().get(0).unitCode()).isEqualTo("C62");
        assertThat(p.lines().get(0).vatRate()).isEqualByComparingTo("20");
    }

    @Test
    void dtd_ve_dis_varlik_iceren_xml_reddedilir_xxe() {
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE Invoice [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <Invoice xmlns="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2">&xxe;</Invoice>
                """;
        assertThatThrownBy(() -> UblInvoiceParser.parse(xxe)).isInstanceOf(ValidationFailedException.class);
    }

    @Test
    void zorunlu_alan_eksikse_dogrulama_hatasi() {
        String xml = "<Invoice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\"/>";
        assertThatThrownBy(() -> UblInvoiceParser.parse(xml))
                .isInstanceOf(ValidationFailedException.class)
                .satisfies(e -> assertThat(((ValidationFailedException) e).violations().get(0).field()).isEqualTo("xml"));
    }
}
