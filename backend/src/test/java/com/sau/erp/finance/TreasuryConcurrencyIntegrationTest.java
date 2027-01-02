package com.sau.erp.finance;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Aynı kasadan aynı anda yapılan çıkışlar sıraya girer; bakiye eksiye düşemez. Fatura kullanmaz. */
class TreasuryConcurrencyIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor MUHASEBE = user("kk-muhasebe", "MUHASEBE");
    private static final AtomicInteger SEQ = new AtomicInteger();
    /** Eşzamanlılık hatası her seferinde çıkmaz; bu yüzden senaryolar birkaç tur çalışır. */
    private static final int ROUNDS = 5;

    private long cash;
    private long other;

    @BeforeEach
    void setUp() throws Exception {
        int n = SEQ.incrementAndGet();
        cash = account("KK-KASA" + n);
        other = account("KK-DIGER" + n);
    }

    @Test
    void ayni_anda_iki_masraf_kasayi_eksiye_dusuremez() throws Exception {
        for (int i = 0; i < ROUNDS; i++) {
            movement("INCOME", 100);
            List<MockHttpServletResponse> responses = together(() -> movement("EXPENSE", 100), () -> movement("EXPENSE", 100));
            assertOneRejected(responses);
        }
    }

    @Test
    void ayni_anda_masraf_ve_virman_kasayi_eksiye_dusuremez() throws Exception {
        for (int i = 0; i < ROUNDS; i++) {
            movement("INCOME", 100);
            List<MockHttpServletResponse> responses = together(() -> movement("EXPENSE", 100), () -> transfer(cash, other, 100));
            assertOneRejected(responses);
        }
    }

    @Test
    void karsilikli_virmanlar_birbirini_kilitlemez() throws Exception {
        movement("INCOME", 100);
        assertThat(transfer(cash, other, 50).getStatus()).isEqualTo(201);
        for (int i = 0; i < ROUNDS; i++) {
            List<MockHttpServletResponse> responses = together(() -> transfer(cash, other, 10), () -> transfer(other, cash, 10));
            assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(201, 201);
        }
        assertThat(balance(cash)).isEqualTo(50.0);
        assertThat(balance(other)).isEqualTo(50.0);
    }

    // ------------------------------------------------------------------ yardımcılar

    private void assertOneRejected(List<MockHttpServletResponse> responses) throws Exception {
        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 422);
        for (MockHttpServletResponse r : responses) {
            if (r.getStatus() == 422) {
                assertThat(JsonPath.<String>read(text(r), "$.error.message")).contains("Kasada yeterli nakit yok", "bakiye 0");
            }
        }
        assertThat(balance(cash)).isEqualTo(0.0);
    }

    private long account(String code) throws Exception {
        return ((Number) JsonPath.read(text(post("/api/v1/treasury-accounts",
                Map.of("code", code, "name", code, "accountType", "CASH"))), "$.data.id")).longValue();
    }

    private MockHttpServletResponse movement(String type, int amount) throws Exception {
        return post("/api/v1/treasury-accounts/" + cash + "/movements", Map.of("movementType", type,
                "movementDate", LocalDate.now().toString(), "amount", amount, "description", "Eşzamanlı deneme"));
    }

    private MockHttpServletResponse transfer(long from, long to, int amount) throws Exception {
        return post("/api/v1/treasury-accounts/transfers", Map.of("fromAccountId", from, "toAccountId", to,
                "movementDate", LocalDate.now().toString(), "amount", amount));
    }

    private double balance(long account) throws Exception {
        String res = text(mvc.perform(get("/api/v1/treasury-accounts").with(MUHASEBE)).andReturn().getResponse());
        return ((Number) JsonPath.<List<Object>>read(res, "$.data[?(@.id == " + account + ")].balance").get(0)).doubleValue();
    }

    private MockHttpServletResponse post(String url, Object body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).with(MUHASEBE).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(body))).andReturn().getResponse();
    }

    private static String text(MockHttpServletResponse r) throws Exception {
        return r.getContentAsString(StandardCharsets.UTF_8);
    }

    /** İki işi aynı anda başlatır. */
    @SafeVarargs
    private static List<MockHttpServletResponse> together(Callable<MockHttpServletResponse>... jobs) throws Exception {
        CyclicBarrier start = new CyclicBarrier(jobs.length);
        try (ExecutorService pool = Executors.newFixedThreadPool(jobs.length)) {
            List<Future<MockHttpServletResponse>> running = new ArrayList<>();
            for (var job : jobs) {
                running.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return job.call();
                }));
            }
            List<MockHttpServletResponse> done = new ArrayList<>();
            for (var f : running) {
                done.add(f.get(30, TimeUnit.SECONDS));
            }
            return done;
        }
    }
}
