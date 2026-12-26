package com.sau.erp.definition.tcmb;

import com.sau.erp.definition.service.ExchangeRateSource.DailyRates;
import com.sau.erp.definition.service.ExchangeRateSource.UnavailableException;
import com.sau.erp.definition.service.ExchangeRateSource.UnreadableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Gerçek TCMB'ye bağlanmaz: örnek dosya ve bu bilgisayarda açılan küçük bir HTTP sunucusu kullanılır. */
class TcmbRateSourceTest {

    private static final LocalDate FRIDAY = LocalDate.of(2026, 8, 28);

    private final CountDownLatch release = new CountDownLatch(1);
    private HttpServer server;

    @BeforeEach
    void sunucuyu_ac() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    @AfterEach
    void sunucuyu_kapat() {
        release.countDown();
        server.stop(0);
    }

    private static byte[] sample() throws IOException {
        try (InputStream in = TcmbRateSourceTest.class.getResourceAsStream("/tcmb/28082026.xml")) {
            return in.readAllBytes();
        }
    }

    private void answer(String path, int status, byte[] body) {
        server.createContext(path, ex -> {
            ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
    }

    private TcmbRateSource source() {
        return new TcmbRateSource("http://localhost:" + server.getAddress().getPort() + "/kurlar",
                Duration.ofSeconds(1), Duration.ofMillis(300));
    }

    @Test
    void ornek_dosyadan_doviz_alis_ve_satis_kuru_okunur() throws Exception {
        DailyRates daily = TcmbRateParser.parse(sample());

        assertThat(daily.date()).isEqualTo(FRIDAY);
        assertThat(daily.rates().get("USD").buying()).isEqualByComparingTo("48.0732");
        assertThat(daily.rates().get("USD").selling()).isEqualByComparingTo("48.1598");
        assertThat(daily.rates().get("EUR").buying()).isEqualByComparingTo("55.9845");
    }

    @Test
    void yuzluk_aciklanan_birim_bire_bolunur_kuru_bos_olan_atlanir() throws Exception {
        DailyRates daily = TcmbRateParser.parse(sample());

        assertThat(daily.rates().get("JPY").buying()).isEqualByComparingTo("0.300523");
        assertThat(daily.rates()).doesNotContainKey("XXX");
    }

    @Test
    void bozuk_baska_ve_dis_varlikli_xml_reddedilir() {
        for (String xml : new String[]{"", "bakımdayız", "<html/>", "<Tarih_Date Tarih=\"yok\"/>",
                "<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><Tarih_Date Tarih=\"28.08.2026\">&x;</Tarih_Date>"}) {
            assertThatThrownBy(() -> TcmbRateParser.parse(xml.getBytes(StandardCharsets.UTF_8)))
                    .as(xml).isInstanceOf(UnreadableException.class);
        }
    }

    @Test
    void gunun_dosyasi_arsiv_adresinden_istenir() throws Exception {
        answer("/kurlar/202608/28082026.xml", 200, sample());

        assertThat(source().fetch(FRIDAY)).hasValueSatisfying(d -> assertThat(d.rates()).containsKeys("USD", "EUR"));
    }

    @Test
    void kur_aciklanmayan_gun_bos_doner() {
        answer("/", 404, "yok".getBytes(StandardCharsets.UTF_8));

        assertThat(source().fetch(FRIDAY)).isEmpty();
    }

    @Test
    void sunucu_hatasi_ulasilamadi_sayilir() {
        answer("/", 503, new byte[0]);

        assertThatThrownBy(() -> source().fetch(FRIDAY)).isInstanceOf(UnavailableException.class);
    }

    @RepeatedTest(5) // zaman aşımı yarışa bağlı olarak iki farklı istisna türüyle gelebilir
    void yanit_vermeyen_sunucu_sure_sinirinda_birakilir() {
        server.createContext("/", ex -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ex.close();
        });

        long start = System.nanoTime();
        assertThatThrownBy(() -> source().fetch(FRIDAY)).isInstanceOf(UnavailableException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void kapali_sunucu_ulasilamadi_sayilir() {
        TcmbRateSource closed = source();
        server.stop(0);

        assertThatThrownBy(() -> closed.fetch(FRIDAY)).isInstanceOf(UnavailableException.class);
    }
}
