package com.sau.erp.definition;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.definition.service.ExchangeRateService;
import com.sau.erp.definition.service.ExchangeRateSource;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Günlük kurun kaydı ve belge tarihine göre önerilmesi. */
class ExchangeRateIntegrationTest extends IntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2106, 3, 8);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);

    @Autowired JdbcTemplate jdbc;

    /** Açıklanan günleri bellekte tutan sahte TCMB. */
    private static final class FakeSource implements ExchangeRateSource {
        final Map<LocalDate, String> published = new HashMap<>();
        final List<LocalDate> asked = new ArrayList<>();
        RuntimeException failure;

        @Override
        public synchronized Optional<DailyRates> fetch(LocalDate day) {
            asked.add(day);
            if (failure != null) {
                throw failure;
            }
            return Optional.ofNullable(published.get(day)).map(BigDecimal::new).map(usd -> new DailyRates(day, Map.of(
                    "USD", new Rate(usd, usd.add(BigDecimal.ONE)),
                    "EUR", new Rate(usd.add(BigDecimal.TEN), usd.add(BigDecimal.valueOf(11))),
                    "JPY", new Rate(BigDecimal.ONE, BigDecimal.ONE))));
        }
    }

    private final FakeSource tcmb = new FakeSource();
    private ExchangeRateService service;

    @BeforeEach
    void kurlari_temizle() {
        jdbc.update("DELETE FROM exchange_rate");
        service = new ExchangeRateService(jdbc, tcmb);
    }

    private int rows() {
        return jdbc.queryForObject("SELECT count(*) FROM exchange_rate", Integer.class);
    }

    private ResultActions suggestion(String currency, LocalDate date) throws Exception {
        return mvc.perform(get("/api/v1/definitions/exchange-rates/suggestion").param("currency", currency)
                .param("date", date.toString()).with(user("satis", "SATIS"))).andExpect(status().isOk());
    }

    @Test
    void ayni_gun_ikinci_kez_cekilince_yeni_satir_yazilmaz() {
        tcmb.published.put(FRIDAY, "42.10");

        assertThat(service.refresh(FRIDAY)).isEqualTo(2); // USD ve EUR; tanımlı olmayan JPY yazılmaz
        assertThat(service.refresh(FRIDAY)).isZero();

        assertThat(rows()).isEqualTo(2);
        assertThat(tcmb.asked.stream().filter(FRIDAY::equals)).as("kuru olan gün yeniden sorulmaz").hasSize(1);
    }

    @Test
    void iki_kopya_ayni_anda_yazarsa_tek_kayit_olur() throws Exception {
        CyclicBarrier together = new CyclicBarrier(2);
        ExchangeRateSource source = day -> {
            if (!day.equals(FRIDAY)) {
                return Optional.empty();
            }
            try {
                together.await(); // ikisi de "kur yok" dedikten sonra birlikte yazar
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return tcmb.fetch(day);
        };
        tcmb.published.put(FRIDAY, "42.10");
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> runs = List.of(
                    pool.submit(() -> new ExchangeRateService(jdbc, source).refresh(FRIDAY)),
                    pool.submit(() -> new ExchangeRateService(jdbc, source).refresh(FRIDAY)));
            assertThat(runs.get(0).get() + runs.get(1).get()).isEqualTo(2);
        }
        assertThat(rows()).isEqualTo(2);
    }

    @Test
    void kacan_gunler_tamamlanir_hafta_sonu_sorulmaz() {
        for (LocalDate d = MONDAY; !d.isAfter(FRIDAY); d = d.plusDays(1)) {
            tcmb.published.put(d, "42");
        }
        assertThat(service.refresh(FRIDAY)).isEqualTo(10);
        assertThat(tcmb.asked).doesNotContain(MONDAY.minusDays(1), MONDAY.minusDays(2)).contains(MONDAY.minusDays(3));
    }

    @Test
    void belge_tarihinden_once_aciklanan_son_alis_kuru_onerilir() throws Exception {
        tcmb.published.put(FRIDAY.minusDays(1), "42.10");
        tcmb.published.put(FRIDAY, "43.05");
        service.refresh(FRIDAY);

        suggestion("USD", FRIDAY).andExpect(jsonPath("$.data.rate").value(42.10))
                .andExpect(jsonPath("$.data.rateDate").value(FRIDAY.minusDays(1).toString()));
        for (int weekend = 1; weekend <= 3; weekend++) { // cumartesi, pazar, pazartesi
            suggestion("USD", FRIDAY.plusDays(weekend)).andExpect(jsonPath("$.data.rate").value(43.05));
        }
        suggestion("EUR", FRIDAY.plusDays(1)).andExpect(jsonPath("$.data.rate").value(53.05));
    }

    @Test
    void eski_kur_tl_ve_bilinmeyen_birim_icin_oneri_yapilmaz() throws Exception {
        tcmb.published.put(FRIDAY, "43.05");
        service.refresh(FRIDAY);

        suggestion("USD", FRIDAY.plusDays(10)).andExpect(jsonPath("$.data.rate").value(43.05));
        suggestion("USD", FRIDAY.plusDays(11)).andExpect(jsonPath("$.data").doesNotExist());
        suggestion("TRY", FRIDAY.plusDays(1)).andExpect(jsonPath("$.data").doesNotExist());
        suggestion("ABC", FRIDAY.plusDays(1)).andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void tcmb_kapaliyken_uygulama_calisir_son_kur_onerilir_ve_elle_kur_kaydedilir() throws Exception {
        tcmb.published.put(MONDAY, "42.10");
        service.refresh(MONDAY);
        tcmb.failure = new ExchangeRateSource.UnavailableException("bağlantı yok", null);
        tcmb.asked.clear();

        assertThat(service.refresh(FRIDAY)).isZero();
        assertThat(tcmb.asked).as("ulaşılamayınca öteki günler denenmez").hasSize(1);
        suggestion("USD", FRIDAY).andExpect(jsonPath("$.data.rate").value(42.10));

        jdbc.update("DELETE FROM exchange_rate");
        suggestion("USD", FRIDAY).andExpect(jsonPath("$.data").doesNotExist());
        var muhasebe = user("muhasebe", "MUHASEBE");
        String party = mvc.perform(post("/api/v1/parties").with(muhasebe).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "KUR-M1", "partyRole", "CUSTOMER", "legalType", "CORPORATE",
                                "title", "Kur Deneme Müşterisi", "taxId", "6412517298"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String units = mvc.perform(get("/api/v1/definitions/units").with(muhasebe)).andReturn().getResponse().getContentAsString();
        mvc.perform(post("/api/v1/invoices").with(user("satis", "SATIS")).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("partyId", JsonPath.<Integer>read(party, "$.data.id"),
                                "issueDate", FRIDAY.toString(), "currencyCode", "USD", "exchangeRate", 44.4444,
                                "lines", List.of(Map.of("description", "Hizmet", "quantity", 1,
                                        "unitId", JsonPath.<Integer>read(units, "$.data[0].id"), "unitPrice", 100, "vatRate", 20))))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.exchangeRate").value(44.4444));
    }

    @Test
    void okunamayan_gun_atlanir_digerleri_yazilir() {
        ExchangeRateSource source = day -> {
            if (day.equals(MONDAY)) {
                throw new ExchangeRateSource.UnreadableException("bozuk dosya", null);
            }
            return tcmb.fetch(day);
        };
        tcmb.published.put(FRIDAY, "43.05");

        assertThat(new ExchangeRateService(jdbc, source).refresh(FRIDAY)).isEqualTo(2);
    }
}
