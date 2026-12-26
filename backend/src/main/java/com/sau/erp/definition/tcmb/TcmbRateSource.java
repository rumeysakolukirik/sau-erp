package com.sau.erp.definition.tcmb;

import com.sau.erp.definition.service.ExchangeRateSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.concurrent.CancellationException;

/** TCMB'nin herkese açık arşivi: /kurlar/yyyyMM/ddMMyyyy.xml. Kur açıklanmayan günün dosyası yoktur (404). */
@Component
class TcmbRateSource implements ExchangeRateSource {

    private static final DateTimeFormatter PATH = DateTimeFormatter.ofPattern("yyyyMM/ddMMyyyy");

    private final RestClient http;

    TcmbRateSource(@Value("${erp.exchange-rate.base-url}") String baseUrl,
                   @Value("${erp.exchange-rate.connect-timeout}") Duration connectTimeout,
                   @Value("${erp.exchange-rate.read-timeout}") Duration readTimeout) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(connectTimeout).followRedirects(HttpClient.Redirect.NORMAL).build());
        requests.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(requests).build();
    }

    @Override
    public Optional<DailyRates> fetch(LocalDate day) {
        byte[] body;
        try {
            body = http.get().uri("/" + PATH.format(day) + ".xml").retrieve().body(byte[].class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw new UnavailableException("TCMB isteği reddetti: " + e.getStatusCode(), e);
        } catch (RestClientException | CancellationException e) {
            // Süre dolunca JDK istemcisi isteği iptal eder; Spring bunu bazen RestClientException'a çevirmeden iletir
            throw new UnavailableException("TCMB'ye ulaşılamadı: " + e.getMessage(), e);
        }
        return Optional.of(TcmbRateParser.parse(body == null ? new byte[0] : body));
    }
}
