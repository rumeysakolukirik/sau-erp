package com.sau.erp.finance;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Finans uçtan uca: kasa/banka, tahsilat/ödeme, fatura kapama, çek/senet, virman, yaşlandırma, mutabakat.
 * Her test kendi faturalarını kendi yılında keser (seri tarih kuralı testleri birbirinden etkilenmesin).
 */
class FinanceIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("fn-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("fn-satis", "SATIS");
    private static final RequestPostProcessor DEPO = user("fn-depo", "DEPO");
    private static final RequestPostProcessor YONETICI = user("fn-yonetici", "YONETICI");
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String[] CUSTOMER_VKN = {"2997924585", "6022140769", "1370359998", "6674300000",
            "3140001592", "9110001125"};
    private static final String[] SUPPLIER_VKN = {"8065540103","1054571807","4959787073","1370000008","1235813211","2143658709"};

    private int n;
    private long adet;
    private long cash;
    private long bank;
    private long customer;

    /** Test için geçerli TR IBAN üretir (mod 97). */
    static String iban(int seed) {
        String bban = "00062" + "0" + String.format("%016d", 9_100_000_000_000_000L + seed);
        String numeric = bban + "292700";   // T=29, R=27, 00
        int check = 98 - new BigInteger(numeric).mod(BigInteger.valueOf(97)).intValue();
        return String.format("TR%02d%s", check, bban);
    }

    @BeforeEach
    void setUp() throws Exception {
        n = SEQ.incrementAndGet();
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(DEPO)));
        adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        cash = id(post("/api/v1/treasury-accounts", Map.of("code", "FN-KASA" + n, "name", "Kasa " + n,
                "accountType", "CASH"), MUHASEBE).andExpect(status().isCreated()));
        bank = id(post("/api/v1/treasury-accounts", Map.of("code", "FN-BANKA" + n, "name", "Banka " + n,
                "accountType", "BANK", "bankName", "Ziraat", "iban", iban(n)), MUHASEBE).andExpect(status().isCreated()));
        customer = id(post("/api/v1/parties", Map.of("code", "FN-M" + n, "partyRole", "BOTH", "legalType", "CORPORATE",
                "title", "Finans Müşteri " + n, "taxId", CUSTOMER_VKN[n - 1]), MUHASEBE).andExpect(status().isCreated()));
    }

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r), "$.data.id")).longValue();
    }

    /** 100 TL + %20 KDV = 120 TL'lik onaylı satış faturası. */
    private long invoice(String issueDate, String dueDate) throws Exception {
        long inv = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", issueDate, "dueDate", dueDate,
                "lines", List.of(Map.of("description", "Hizmet", "quantity", 1, "unitId", adet, "unitPrice", 100,
                        "vatRate", 20))), SATIS).andExpect(status().isCreated()));
        post("/api/v1/invoices/" + inv + "/approve", null, MUHASEBE).andExpect(status().isOk());
        return inv;
    }

    private Map<String, Object> payment(String direction, String method, long partyId, Long accountId, double amount) {
        Map<String, Object> m = new HashMap<>();
        m.put("direction", direction);
        m.put("method", method);
        m.put("partyId", partyId);
        if (accountId != null) m.put("accountId", accountId);
        m.put("paymentDate", LocalDate.now().toString());
        m.put("amount", amount);
        return m;
    }

    private double num(String url, String path) throws Exception {
        return ((Number) JsonPath.read(body(mvc.perform(get(url).with(MUHASEBE))), path)).doubleValue();
    }

    private double accountBalance(long account) throws Exception {
        String res = body(mvc.perform(get("/api/v1/treasury-accounts").with(MUHASEBE)));
        return ((Number) JsonPath.<List<Object>>read(res, "$.data[?(@.id == " + account + ")].balance").get(0)).doubleValue();
    }

    @Test
    void nakit_tahsilat_faturalara_kapanir_fazla_kapama_reddedilir_iptal_geri_alir() throws Exception {
        int y = 2060 + n;
        long inv1 = invoice(y + "-01-10", y + "-02-10");
        long inv2 = invoice(y + "-01-20", y + "-02-20");

        Map<String, Object> body = payment("COLLECTION", "CASH", customer, cash, 150);
        body.put("allocations", List.of(Map.of("invoiceId", inv1, "amount", 120), Map.of("invoiceId", inv2, "amount", 30)));
        long pay = id(post("/api/v1/payments", body, MUHASEBE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentNo", containsString("THS")))
                .andExpect(jsonPath("$.data.allocatedAmount").value(150.0))
                .andExpect(jsonPath("$.data.unallocatedAmount").value(0.0)));

        assertThat(accountBalance(cash)).isEqualTo(150.0);
        assertThat(num("/api/v1/parties/" + customer, "$.data.balance.balance")).isEqualTo(90.0);
        mvc.perform(get("/api/v1/parties/" + customer + "/open-invoices").with(SATIS))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].invoiceId").value((int) inv2))
                .andExpect(jsonPath("$.data[0].openAmount").value(90.0));

        // Fazla kapama (BR-10) ve kapamalı faturanın iptali
        Map<String, Object> over = payment("COLLECTION", "CASH", customer, cash, 100);
        over.put("allocations", List.of(Map.of("invoiceId", inv2, "amount", 100)));
        post("/api/v1/payments", over, MUHASEBE).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("BR-10")));
        post("/api/v1/invoices/" + inv1 + "/cancel", null, MUHASEBE).andExpect(status().isUnprocessableEntity());

        post("/api/v1/payments/" + pay + "/cancel", null, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.allocatedAmount").value(0.0));
        assertThat(accountBalance(cash)).isEqualTo(0.0);
        assertThat(num("/api/v1/parties/" + customer, "$.data.balance.balance")).isEqualTo(240.0);
        post("/api/v1/invoices/" + inv1 + "/cancel", null, MUHASEBE).andExpect(status().isOk());
    }

    @Test
    void havale_otomatik_kapama_en_eski_vadeden_baslar() throws Exception {
        int y = 2060 + n;
        long newer = invoice(y + "-01-05", y + "-03-01");
        long oldest = invoice(y + "-01-06", y + "-01-15");
        long middle = invoice(y + "-01-07", y + "-02-01");

        Map<String, Object> body = payment("COLLECTION", "BANK_TRANSFER", customer, bank, 250);
        body.put("autoAllocate", true);
        String res = body(post("/api/v1/payments", body, MUHASEBE).andExpect(status().isCreated()));
        assertThat(JsonPath.<List<Integer>>read(res, "$.data.allocations[*].invoiceId"))
                .containsExactly((int) oldest, (int) middle, (int) newer);
        assertThat(JsonPath.<List<Double>>read(res, "$.data.allocations[*].amount")).containsExactly(120.0, 120.0, 10.0);
        assertThat(accountBalance(bank)).isEqualTo(250.0);

        // Nakit tahsilat banka hesabına yapılamaz
        post("/api/v1/payments", payment("COLLECTION", "CASH", customer, bank, 1), MUHASEBE)
                .andExpect(status().isBadRequest());
    }

    @Test
    void musteri_ceki_portfoy_banka_tahsil_ve_karsiliksiz_akisi() throws Exception {
        Map<String, Object> c1 = payment("COLLECTION", "CHEQUE", customer, null, 500);
        c1.put("document", Map.of("serialNo", "FN-C1-" + n, "bankName", "Ziraat", "dueDate", LocalDate.now().plusDays(30).toString()));
        String created = body(post("/api/v1/payments", c1, MUHASEBE).andExpect(status().isCreated()));
        long cheque = ((Number) JsonPath.read(created, "$.data.chequeId")).longValue();

        mvc.perform(get("/api/v1/parties/" + customer).with(MUHASEBE))
                .andExpect(jsonPath("$.data.balance.balance").value(-500.0))
                .andExpect(jsonPath("$.data.balance.chequeRisk").value(500.0));

        post("/api/v1/cheques/" + cheque + "/deposit", Map.of("accountId", cash), MUHASEBE)
                .andExpect(status().isBadRequest());   // kasa değil banka
        post("/api/v1/cheques/" + cheque + "/deposit", Map.of("accountId", bank), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("IN_BANK"));
        post("/api/v1/cheques/" + cheque + "/collect", Map.of(), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("COLLECTED"))
                .andExpect(jsonPath("$.data.movements", hasSize(3)));
        assertThat(accountBalance(bank)).isEqualTo(500.0);
        assertThat(num("/api/v1/parties/" + customer, "$.data.balance.chequeRisk")).isEqualTo(0.0);

        // Aynı seri ikinci kez portföye giremez
        post("/api/v1/payments", c1, MUHASEBE).andExpect(status().isConflict());

        // Karşılıksız: cari yeniden borçlanır
        Map<String, Object> c2 = payment("COLLECTION", "CHEQUE", customer, null, 200);
        c2.put("document", Map.of("serialNo", "FN-C2-" + n, "bankName", "Ziraat", "dueDate", LocalDate.now().plusDays(10).toString()));
        long cheque2 = ((Number) JsonPath.read(body(post("/api/v1/payments", c2, MUHASEBE)), "$.data.chequeId")).longValue();
        assertThat(num("/api/v1/parties/" + customer, "$.data.balance.balance")).isEqualTo(-700.0);
        post("/api/v1/cheques/" + cheque2 + "/bounce", Map.of("note", "Karşılıksız"), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("BOUNCED"));
        assertThat(num("/api/v1/parties/" + customer, "$.data.balance.balance")).isEqualTo(-500.0);
        post("/api/v1/cheques/" + cheque2 + "/return", null, MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("RETURNED"));
    }

    @Test
    void ciro_ve_kendi_cekimizle_odeme() throws Exception {
        Map<String, Object> rc = payment("COLLECTION", "CHEQUE", customer, null, 300);
        rc.put("document", Map.of("serialNo", "FN-R-" + n, "bankName", "İş Bankası", "dueDate", LocalDate.now().plusDays(45).toString()));
        long received = ((Number) JsonPath.read(body(post("/api/v1/payments", rc, MUHASEBE)), "$.data.chequeId")).longValue();

        long supplier = id(post("/api/v1/parties", Map.of("code", "FN-T" + n, "partyRole", "SUPPLIER", "legalType",
                "CORPORATE", "title", "Finans Tedarikçi " + n, "taxId", SUPPLIER_VKN[n - 1]), MUHASEBE));

        Map<String, Object> wrong = payment("PAYMENT", "CHEQUE", supplier, null, 250);
        wrong.put("endorseChequeId", received);
        post("/api/v1/payments", wrong, MUHASEBE).andExpect(status().isBadRequest());

        Map<String, Object> endorse = payment("PAYMENT", "CHEQUE", supplier, null, 300);
        endorse.put("endorseChequeId", received);
        post("/api/v1/payments", endorse, MUHASEBE).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentNo", containsString("ODM")));
        mvc.perform(get("/api/v1/cheques/" + received).with(MUHASEBE))
                .andExpect(jsonPath("$.data.status").value("ENDORSED"))
                .andExpect(jsonPath("$.data.currentHolderPartyId").value((int) supplier));

        // Kendi çekimiz: banka hesabına bağlı verilir, vadesinde ödenir
        post("/api/v1/treasury-accounts/" + bank + "/movements", Map.of("movementType", "OPENING",
                "movementDate", LocalDate.now().toString(), "amount", 1000, "description", "Açılış"), MUHASEBE)
                .andExpect(status().isCreated());
        Map<String, Object> own = payment("PAYMENT", "CHEQUE", supplier, bank, 400);
        own.put("document", Map.of("serialNo", "FN-O-" + n, "dueDate", LocalDate.now().plusDays(60).toString()));
        long issued = ((Number) JsonPath.read(body(post("/api/v1/payments", own, MUHASEBE)), "$.data.chequeId")).longValue();
        assertThat(accountBalance(bank)).as("çek verilince banka değişmez").isEqualTo(1000.0);
        post("/api/v1/cheques/" + issued + "/pay", Map.of(), MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("PAID"));
        assertThat(accountBalance(bank)).isEqualTo(600.0);
        assertThat(num("/api/v1/parties/" + supplier, "$.data.balance.balance")).isEqualTo(700.0);
    }

    @Test
    void kasa_eksiye_dusmez_virman_masraf_ve_ekstre() throws Exception {
        long supplier = customer;
        post("/api/v1/payments", payment("PAYMENT", "CASH", supplier, cash, 50), MUHASEBE)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("nakit")));

        post("/api/v1/treasury-accounts/" + bank + "/movements", Map.of("movementType", "OPENING",
                "movementDate", LocalDate.now().minusDays(2).toString(), "amount", 500, "description", "Açılış"), MUHASEBE);
        post("/api/v1/treasury-accounts/transfers", Map.of("fromAccountId", bank, "toAccountId", cash,
                "movementDate", LocalDate.now().minusDays(1).toString(), "amount", 200), MUHASEBE)
                .andExpect(status().isCreated());
        post("/api/v1/treasury-accounts/" + cash + "/movements", Map.of("movementType", "EXPENSE",
                "movementDate", LocalDate.now().toString(), "amount", 50, "description", "Kırtasiye"), MUHASEBE)
                .andExpect(status().isCreated());
        post("/api/v1/treasury-accounts/" + cash + "/movements", Map.of("movementType", "COLLECTION",
                "movementDate", LocalDate.now().toString(), "amount", 5, "description", "x"), MUHASEBE)
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/treasury-accounts/" + cash + "/statement?from=" + LocalDate.now() + "&to=" + LocalDate.now())
                        .with(YONETICI))
                .andExpect(jsonPath("$.data.openingBalance").value(200.0))
                .andExpect(jsonPath("$.data.lines", hasSize(1)))
                .andExpect(jsonPath("$.data.lines[0].amountOut").value(50.0))
                .andExpect(jsonPath("$.data.closingBalance").value(150.0));
        assertThat(accountBalance(bank)).isEqualTo(300.0);

        // IBAN ve kod kontrolleri
        post("/api/v1/treasury-accounts", Map.of("code", "FN-X" + n, "name", "x", "accountType", "BANK",
                "bankName", "Ziraat", "iban", "TR840006200000000012345678"), MUHASEBE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("iban"));
        post("/api/v1/treasury-accounts", Map.of("code", "FN-KASA" + n, "name", "x", "accountType", "CASH"), MUHASEBE)
                .andExpect(status().isConflict());
        post("/api/v1/treasury-accounts/" + cash + "/deactivate", null, MUHASEBE)
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void yaslandirma_mutabakat_ve_yetkiler() throws Exception {
        int y = 2060 + n;
        invoice(y + "-01-10", y + "-01-20");

        mvc.perform(get("/api/v1/finance/aging?direction=COLLECTION&asOf=" + y + "-03-15").with(YONETICI))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.partyId == " + customer + ")].days31to60").value(hasItem(120.0)));

        String rec = body(post("/api/v1/parties/" + customer + "/reconciliations",
                Map.of("periodEnd", LocalDate.now().toString()), MUHASEBE).andExpect(status().isCreated()));
        long recId = ((Number) JsonPath.read(rec, "$.data.id")).longValue();
        assertThat(((Number) JsonPath.read(rec, "$.data.balance")).doubleValue()).isEqualTo(0.0);
        post("/api/v1/parties/" + customer + "/reconciliations", Map.of("periodEnd", LocalDate.now().toString()), MUHASEBE)
                .andExpect(status().isConflict());
        post("/api/v1/reconciliations/" + recId + "/respond", Map.of("confirmed", false), MUHASEBE)
                .andExpect(status().isBadRequest());
        post("/api/v1/reconciliations/" + recId + "/respond", Map.of("confirmed", false, "counterpartyBalance", 25),
                MUHASEBE)
                .andExpect(jsonPath("$.data.status").value("DISPUTED"))
                .andExpect(jsonPath("$.data.difference").value(-25.0));

        mvc.perform(get("/api/v1/payments").with(SATIS)).andExpect(status().isOk());
        post("/api/v1/payments", payment("COLLECTION", "CASH", customer, cash, 1), SATIS).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/payments").with(DEPO)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/treasury-accounts").with(SATIS)).andExpect(status().isForbidden());
    }
}
