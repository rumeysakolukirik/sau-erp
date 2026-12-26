package com.sau.erp.finance;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Çek/senet işlemlerinin uç durumları (FIN-06, FIN-07): dövizli çekin karşılıksız çıkması, fiş iptali, arama,
 * hesap seçimi ve yanlış durumdaki işlemler. Ana akış FinanceIntegrationTest'tedir. Kodlar CS-*, fatura yılı 2105.
 */
class ChequeServiceIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("cs-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor SATIS = user("cs-satis", "SATIS");
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final AtomicInteger IBAN = new AtomicInteger();
    private static final String[] CUSTOMER_VKN = {"6301517295", "6302517294", "6303517293", "6304517292", "6305517291",
            "6306517290", "6307517299", "6308517298", "6309517297", "6310517294", "6311517293", "6312517292", "6325517297"};
    private static final String[] SUPPLIER_VKN = {"6313517291", "6314517290", "6315517299", "6316517298", "6317517297",
            "6318517296", "6319517295", "6320517292", "6321517291", "6322517290", "6323517299", "6324517298", "6326517296"};

    private final LocalDate today = LocalDate.now();
    private int n;
    private long cash;
    private long bank;
    private long customer;
    private long supplier;

    @BeforeEach
    void setUp() throws Exception {
        n = SEQ.incrementAndGet();
        cash = account("KASA", "CASH", "TRY");
        bank = account("BANKA", "BANK", "TRY");
        customer = party("M", "CUSTOMER", CUSTOMER_VKN[n - 1]);
        supplier = party("T", "SUPPLIER", SUPPLIER_VKN[n - 1]);
    }

    // ------------------------------------------------------------------ dövizli çek

    @Test
    void kismen_kapanmis_doviz_ceki_karsiliksiz_cikinca_ekstre_ve_fatura_basa_doner() throws Exception {
        long usdCash = account("USD", "CASH", "USD");
        long invoice = usdInvoice();                                     // 120 USD x 30 = 3.600 TL borç
        Map<String, Object> body = usd(document("COLLECTION", "CHEQUE", customer, 100, "USD1", 30), 35);
        body.put("allocations", List.of(Map.of("invoiceId", invoice, "amount", 100)));
        long cheque = chequeId(create(body));                            // 3.500 TL alacak, 500 TL kur farkı
        assertThat(balance(customer)).as("kalan 20 USD x 30").isEqualTo(600.0);

        act(cheque, "bounce", Map.of("date", today.toString())).andExpect(status().isOk());

        String statement = body(mvc.perform(get("/api/v1/parties/" + customer + "/statement?from=2000-01-01&to=2110-12-31")
                .with(MUHASEBE)).andExpect(status().isOk()));
        assertThat(amounts(statement, "CHEQUE", "debit")).as("karşılıksız kayıt tahsilat kuruyla").containsExactly(3500.0);
        assertThat(amounts(statement, "EXCHANGE_DIFFERENCE", "debit")).containsExactly(500.0);
        assertThat(amounts(statement, "REVERSAL", "credit")).as("kur farkının ters kaydı").containsExactly(500.0);
        assertThat(balance(customer)).isEqualTo(3600.0);
        openInvoices().andExpect(jsonPath("$.data[0].openAmount").value(120.0));

        // Müşteri dolar nakit öderse fatura bu kez gerçekten kapanır
        Map<String, Object> dollars = usd(payment("COLLECTION", "CASH", customer, usdCash, 120), 32);
        dollars.put("autoAllocate", true);
        create(dollars);
        openInvoices().andExpect(jsonPath("$.data", empty()));
        assertThat(balance(customer)).isZero();
    }

    // ------------------------------------------------------------------ fiş iptali

    @Test
    void portfoydeki_cekin_tahsilat_fisi_iptal_edilir() throws Exception {
        String created = create(document("COLLECTION", "CHEQUE", customer, 500, "IP1", 30));
        assertThat(balance(customer)).isEqualTo(-500.0);

        cancel(paymentId(created)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));

        cheque(chequeId(created)).andExpect(jsonPath("$.data.status").value("RETURNED"))
                .andExpect(jsonPath("$.data.movements[*].toStatus", contains("PORTFOLIO", "RETURNED")))
                .andExpect(jsonPath("$.data.movements[1].note").value("Fiş iptal edildi"));
        assertThat(balance(customer)).isZero();
        assertThat(number("/api/v1/parties/" + customer, "$.data.balance.chequeRisk")).isZero();
        cancel(paymentId(created)).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void fisi_iptal_edilen_veya_iade_edilen_cekin_serisi_yeniden_girilebilir() throws Exception {
        Map<String, Object> wrong = document("COLLECTION", "CHEQUE", customer, 500, "YG1", 30);
        cancel(paymentId(create(wrong))).andExpect(status().isOk());

        Map<String, Object> corrected = document("COLLECTION", "CHEQUE", customer, 550, "YG1", 30);
        long cheque = chequeId(create(corrected));
        post("/api/v1/payments", corrected).andExpect(status().isConflict());            // elimizdeyken ikinci kez girilemez
        act(cheque, "bounce", null).andExpect(status().isOk());
        post("/api/v1/payments", corrected).andExpect(status().isConflict());            // karşılıksız çek hâlâ bizde
        act(cheque, "return", null).andExpect(status().isOk());

        create(corrected);
        assertThat(balance(customer)).isEqualTo(-550.0);
    }

    @Test
    void ciro_fisi_iptal_edilince_cek_portfoye_doner_ve_yeniden_kullanilir() throws Exception {
        long cheque = chequeId(create(document("COLLECTION", "CHEQUE", customer, 300, "CR1", 30)));
        String endorsed = create(endorse(cheque, 300));
        assertThat(balance(supplier)).isEqualTo(300.0);

        cancel(paymentId(endorsed)).andExpect(status().isOk());

        cheque(cheque).andExpect(jsonPath("$.data.status").value("PORTFOLIO"))
                .andExpect(jsonPath("$.data.movements[*].toStatus", contains("PORTFOLIO", "ENDORSED", "PORTFOLIO")))
                .andExpect(jsonPath("$.data.currentHolderPartyId").doesNotExist())
                .andExpect(jsonPath("$.data.currentHolderName").doesNotExist());
        assertThat(balance(supplier)).isZero();
        assertThat(balance(customer)).as("müşterinin tahsilatı etkilenmez").isEqualTo(-300.0);
        act(cheque, "deposit", Map.of("accountId", bank)).andExpect(jsonPath("$.data.status").value("IN_BANK"));
    }

    @Test
    void kendi_cekimizin_odeme_fisi_iptal_edilince_cek_artik_odenemez() throws Exception {
        String created = create(ownCheque(400, "KC1"));
        assertThat(balance(supplier)).isEqualTo(400.0);

        cancel(paymentId(created)).andExpect(status().isOk());

        cheque(chequeId(created)).andExpect(jsonPath("$.data.status").value("RETURNED"));
        assertThat(balance(supplier)).isZero();
        rejected(chequeId(created), "pay", Map.of(), "ödenmemiş kendi çekimiz");
    }

    @Test
    void islem_gormus_cekin_fisi_iptal_edilemez() throws Exception {
        String inBank = create(document("COLLECTION", "CHEQUE", customer, 100, "IG1", 30));
        act(chequeId(inBank), "deposit", Map.of("accountId", bank)).andExpect(status().isOk());
        String given = create(document("COLLECTION", "CHEQUE", customer, 200, "IG2", 30));
        create(endorse(chequeId(given), 200));
        opening(1000);
        String paid = create(ownCheque(400, "IG3"));
        act(chequeId(paid), "pay", Map.of()).andExpect(status().isOk());

        for (String payment : List.of(inBank, given, paid)) {
            cancel(paymentId(payment)).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.message", containsString("işlem görmüş")));
            mvc.perform(get("/api/v1/payments/" + paymentId(payment)).with(MUHASEBE))
                    .andExpect(jsonPath("$.data.status").value("POSTED"));
        }
        assertThat(balance(customer)).isEqualTo(-300.0);
        assertThat(balance(supplier)).isEqualTo(600.0);
        assertThat(accountBalance(bank)).isEqualTo(600.0);
    }

    // ------------------------------------------------------------------ arama

    @Test
    void cekler_yon_durum_vade_ve_cariye_gore_suzulur() throws Exception {
        long late = chequeId(create(document("COLLECTION", "CHEQUE", customer, 10, "AR-GEC", 60)));
        long early = chequeId(create(document("COLLECTION", "CHEQUE", customer, 20, "AR-ERKEN", 10)));
        long given = chequeId(create(document("COLLECTION", "CHEQUE", customer, 30, "AR-CIRO", 30)));
        create(endorse(given, 30));
        long own = chequeId(create(ownCheque(40, "AR-BIZIM")));
        String party = "partyId=" + customer;

        search(party).andExpect(ids(early, given, late))                 // vade sırası
                .andExpect(jsonPath("$.data.items[1].currentHolderName", containsString("CS Tedarikçi")))
                .andExpect(jsonPath("$.data.items[0].currentHolderName").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].movements", empty()));
        search(party + "&status=PORTFOLIO").andExpect(ids(early, late));
        search(party + "&status=BOUNCED").andExpect(jsonPath("$.data.items", empty()));
        search(party + "&dueBefore=" + today.plusDays(30)).andExpect(ids(early, given));   // sınır günü dahil
        search(party + "&direction=ISSUED").andExpect(jsonPath("$.data.items", empty()));
        search("partyId=" + supplier + "&direction=ISSUED").andExpect(ids(own));

        // Cari verilmezse bütün carilerin çekleri gelir
        String all = body(search("direction=ISSUED&status=ISSUED&size=100"));
        assertThat(JsonPath.<List<Integer>>read(all, "$.data.items[*].id")).contains((int) own);
        assertThat(JsonPath.<List<String>>read(all, "$.data.items[*].direction")).containsOnly("ISSUED");
    }

    @Test
    void arama_sayfa_sinirlarini_duzeltir_ve_satisa_kapalidir() throws Exception {
        long first = chequeId(create(document("COLLECTION", "CHEQUE", customer, 10, "SF1", 10)));
        long second = chequeId(create(document("COLLECTION", "CHEQUE", customer, 20, "SF2", 20)));
        String party = "partyId=" + customer;

        search(party + "&page=-1&size=0").andExpect(ids(first))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(1))
                .andExpect(jsonPath("$.data.totalItems").value(2));
        search(party + "&page=1&size=1").andExpect(ids(second));
        search(party + "&size=5000").andExpect(jsonPath("$.data.size").value(100));
        mvc.perform(get("/api/v1/cheques").with(SATIS)).andExpect(status().isForbidden());
        cheque(999_999_999L).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ hesap seçimi

    @Test
    void tahsilde_hesap_secimi_denetlenir() throws Exception {
        long usdBank = account("USDB", "BANK", "USD");
        long otherBank = account("BANKA2", "BANK", "TRY");
        long byHand = chequeId(create(document("COLLECTION", "CHEQUE", customer, 100, "HS1", 30)));

        act(byHand, "deposit", Map.of()).andExpect(status().isBadRequest());
        rejected(byHand, "deposit", Map.of("accountId", usdBank), "işlem para birimi TRY");
        act(byHand, "collect", null).andExpect(status().isBadRequest());                 // portföydeki çekte hesap şart
        act(byHand, "collect", Map.of()).andExpect(status().isBadRequest());
        cheque(byHand).andExpect(jsonPath("$.data.status").value("PORTFOLIO"));

        // Elden tahsil: bankaya verilmeden kasaya girer; boş not yerine işlemin adı yazılır
        act(byHand, "collect", Map.of("accountId", cash, "note", "  "))
                .andExpect(jsonPath("$.data.status").value("COLLECTED"))
                .andExpect(jsonPath("$.data.movements[1].note").value("Tahsil edildi"));
        assertThat(accountBalance(cash)).isEqualTo(100.0);

        // Gövdesiz istek çekin verildiği bankaya, hesap yazılırsa seçilen bankaya geçer
        long sameBank = chequeId(create(document("COLLECTION", "CHEQUE", customer, 200, "HS2", 30)));
        act(sameBank, "deposit", Map.of("accountId", bank));
        act(sameBank, "collect", null).andExpect(jsonPath("$.data.status").value("COLLECTED"));
        long moved = chequeId(create(document("COLLECTION", "CHEQUE", customer, 300, "HS3", 30)));
        act(moved, "deposit", Map.of("accountId", bank));
        act(moved, "collect", Map.of("accountId", otherBank)).andExpect(jsonPath("$.data.accountId").value((int) otherBank));
        assertThat(accountBalance(bank)).isEqualTo(200.0);
        assertThat(accountBalance(otherBank)).isEqualTo(300.0);
    }

    @Test
    void kendi_senedimiz_ve_cekimiz_secilen_hesaptan_odenir() throws Exception {
        opening(1000);
        post("/api/v1/treasury-accounts/transfers", Map.of("fromAccountId", bank, "toAccountId", cash,
                "movementDate", today.toString(), "amount", 500)).andExpect(status().isCreated());

        long note = chequeId(create(document("PAYMENT", "PROMISSORY_NOTE", supplier, 150, "SN1", 30)));
        act(note, "pay", null).andExpect(status().isBadRequest());                       // senedin bağlı hesabı yok
        act(note, "pay", Map.of("accountId", cash)).andExpect(jsonPath("$.data.status").value("PAID"));
        assertThat(accountBalance(cash)).isEqualTo(350.0);

        long fromCash = chequeId(create(ownCheque(50, "OC1")));
        act(fromCash, "pay", Map.of("accountId", cash)).andExpect(status().isOk());
        long fromBank = chequeId(create(ownCheque(100, "OC2")));
        act(fromBank, "pay", null).andExpect(status().isOk());
        assertThat(accountBalance(cash)).isEqualTo(300.0);
        assertThat(accountBalance(bank)).isEqualTo(400.0);
    }

    // ------------------------------------------------------------------ yanlış durumdaki işlemler

    @Test
    void sonuclanmis_cekte_hicbir_islem_yapilamaz() throws Exception {
        long collected = chequeId(create(document("COLLECTION", "CHEQUE", customer, 100, "SD1", 30)));
        act(collected, "deposit", Map.of("accountId", bank));
        act(collected, "deposit", Map.of("accountId", bank)).andExpect(status().isUnprocessableEntity());
        act(collected, "collect", Map.of()).andExpect(status().isOk());

        rejected(collected, "deposit", Map.of("accountId", bank), "PORTFOLIO durumunda olmalıdır (şu an COLLECTED)");
        rejected(collected, "collect", Map.of("accountId", bank), "tahsil edilir");
        rejected(collected, "bounce", Map.of(), "karşılıksız işaretlenir");
        rejected(collected, "return", Map.of(), "BOUNCED durumunda olmalıdır");
        rejected(collected, "pay", Map.of("accountId", bank), "kendi çekimiz");
        post("/api/v1/payments", endorse(collected, 100)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString("ciro edilebilir")));

        cheque(collected).andExpect(jsonPath("$.data.status").value("COLLECTED"))
                .andExpect(jsonPath("$.data.movements", hasSize(3)));
        assertThat(accountBalance(bank)).as("para ikinci kez girmez").isEqualTo(100.0);
        assertThat(balance(customer)).isEqualTo(-100.0);
    }

    @Test
    void kendi_cekimize_alinan_cek_islemleri_uygulanamaz() throws Exception {
        long own = chequeId(create(ownCheque(250, "KD1")));

        rejected(own, "deposit", Map.of("accountId", bank), "PORTFOLIO durumunda");
        rejected(own, "collect", Map.of("accountId", bank), "tahsil edilir");
        rejected(own, "bounce", Map.of(), "karşılıksız işaretlenir");
        rejected(own, "return", Map.of(), "BOUNCED durumunda");
        post("/api/v1/payments", endorse(own, 250)).andExpect(status().isUnprocessableEntity());

        cheque(own).andExpect(jsonPath("$.data.status").value("ISSUED"));
        assertThat(balance(supplier)).isEqualTo(250.0);
    }

    @Test
    void ciroda_para_birimi_cekle_ayni_olmalidir() throws Exception {
        long cheque = chequeId(create(document("COLLECTION", "CHEQUE", customer, 100, "PB1", 30)));

        post("/api/v1/payments", usd(endorse(cheque, 100), 35)).andExpect(status().isBadRequest());

        cheque(cheque).andExpect(jsonPath("$.data.status").value("PORTFOLIO"));
        assertThat(balance(supplier)).isZero();
    }

    // ------------------------------------------------------------------ yardımcılar

    private static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private ResultActions post(String url, Object body) throws Exception {
        return post(url, body, MUHASEBE);
    }

    private ResultActions post(String url, Object body, RequestPostProcessor as) throws Exception {
        var req = MockMvcRequestBuilders.post(url).with(as);
        return mvc.perform(body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(body(r.andExpect(status().isCreated())), "$.data.id")).longValue();
    }

    private long account(String code, String type, String currency) throws Exception {
        Map<String, Object> m = new HashMap<>(Map.of("code", "CS-" + code + n, "name", code + " " + n,
                "accountType", type, "currencyCode", currency));
        if ("BANK".equals(type)) {
            m.put("bankName", "Vakıfbank");
            m.put("iban", FinanceIntegrationTest.iban(5000 + IBAN.incrementAndGet()));
        }
        return id(post("/api/v1/treasury-accounts", m));
    }

    private long party(String code, String role, String vkn) throws Exception {
        return id(post("/api/v1/parties", Map.of("code", "CS-" + code + n, "partyRole", role, "legalType", "CORPORATE",
                "title", ("SUPPLIER".equals(role) ? "CS Tedarikçi " : "CS Müşteri ") + n, "taxId", vkn)));
    }

    private void opening(double amount) throws Exception {
        post("/api/v1/treasury-accounts/" + bank + "/movements", Map.of("movementType", "OPENING",
                "movementDate", today.toString(), "amount", amount, "description", "Açılış")).andExpect(status().isCreated());
    }

    /** 100 USD + %20 KDV = 120 USD, kur 30. */
    private long usdInvoice() throws Exception {
        String units = body(mvc.perform(get("/api/v1/definitions/units").with(MUHASEBE)));
        long adet = ((Number) JsonPath.<List<Object>>read(units, "$.data[?(@.code == 'ADET')].id").get(0)).longValue();
        long invoice = id(post("/api/v1/invoices", Map.of("partyId", customer, "issueDate", "2105-01-10",
                "dueDate", "2105-02-10", "currencyCode", "USD", "exchangeRate", 30, "lines", List.of(Map.of(
                        "description", "Hizmet", "quantity", 1, "unitId", adet, "unitPrice", 100, "vatRate", 20))), SATIS));
        post("/api/v1/invoices/" + invoice + "/approve", null).andExpect(status().isOk());
        return invoice;
    }

    private Map<String, Object> payment(String direction, String method, long party, Long account, double amount) {
        Map<String, Object> m = new HashMap<>(Map.of("direction", direction, "method", method, "partyId", party,
                "paymentDate", today.toString(), "amount", amount));
        if (account != null) {
            m.put("accountId", account);
        }
        return m;
    }

    private Map<String, Object> document(String direction, String method, long party, double amount, String serial, int dueInDays) {
        Map<String, Object> m = payment(direction, method, party, null, amount);
        m.put("document", Map.of("serialNo", "CS-" + serial + "-" + n, "bankName", "Vakıfbank",
                "dueDate", today.plusDays(dueInDays).toString()));
        return m;
    }

    private Map<String, Object> ownCheque(double amount, String serial) {
        Map<String, Object> m = document("PAYMENT", "CHEQUE", supplier, amount, serial, 30);
        m.put("accountId", bank);
        return m;
    }

    private Map<String, Object> endorse(long cheque, double amount) {
        Map<String, Object> m = payment("PAYMENT", "CHEQUE", supplier, null, amount);
        m.put("endorseChequeId", cheque);
        return m;
    }

    private static Map<String, Object> usd(Map<String, Object> payment, double rate) {
        payment.put("currencyCode", "USD");
        payment.put("exchangeRate", rate);
        return payment;
    }

    private String create(Map<String, Object> payment) throws Exception {
        return body(post("/api/v1/payments", payment).andExpect(status().isCreated()));
    }

    private static long paymentId(String created) {
        return ((Number) JsonPath.read(created, "$.data.id")).longValue();
    }

    private static long chequeId(String created) {
        return ((Number) JsonPath.read(created, "$.data.chequeId")).longValue();
    }

    private ResultActions cancel(long payment) throws Exception {
        return post("/api/v1/payments/" + payment + "/cancel", null);
    }

    private ResultActions act(long cheque, String action, Map<String, Object> body) throws Exception {
        return post("/api/v1/cheques/" + cheque + "/" + action, body);
    }

    private void rejected(long cheque, String action, Map<String, Object> body, String message) throws Exception {
        act(cheque, action, body).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.message", containsString(message)));
    }

    private ResultActions cheque(long id) throws Exception {
        return mvc.perform(get("/api/v1/cheques/" + id).with(MUHASEBE));
    }

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get("/api/v1/cheques?" + query).with(MUHASEBE)).andExpect(status().isOk());
    }

    private static ResultMatcher ids(long... expected) {
        Integer[] ids = Arrays.stream(expected).mapToObj(i -> (int) i).toArray(Integer[]::new);
        return jsonPath("$.data.items[*].id", contains(ids));
    }

    private ResultActions openInvoices() throws Exception {
        return mvc.perform(get("/api/v1/parties/" + customer + "/open-invoices").with(MUHASEBE)).andExpect(status().isOk());
    }

    private static List<Double> amounts(String statement, String source, String side) {
        return JsonPath.<List<Number>>read(statement, "$.data.lines[?(@.sourceType == '" + source + "')]." + side)
                .stream().map(Number::doubleValue).toList();
    }

    private double number(String url, String path) throws Exception {
        return ((Number) JsonPath.read(body(mvc.perform(get(url).with(MUHASEBE))), path)).doubleValue();
    }

    private double balance(long party) throws Exception {
        return number("/api/v1/parties/" + party, "$.data.balance.balance");
    }

    private double accountBalance(long account) throws Exception {
        String res = body(mvc.perform(get("/api/v1/treasury-accounts").with(MUHASEBE)));
        return ((Number) JsonPath.<List<Object>>read(res, "$.data[?(@.id == " + account + ")].balance").get(0)).doubleValue();
    }
}
