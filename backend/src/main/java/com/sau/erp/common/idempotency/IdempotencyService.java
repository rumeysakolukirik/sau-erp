package com.sau.erp.common.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Aynı kaydetme isteğinin iki kez işlenmesini önler (çift tıklama, bağlantı kopunca yeniden gönderme).
 *
 * <p>Anahtar, oluşan kayıtla aynı transaction'da yazılır. Böylece ayrı bir "işleniyor" durumu gerekmez: aynı anda gelen
 * ikinci istek tekil anahtarda bekler; birinci tamamlanırsa onun sonucunu okur, geri alınırsa kendisi işler.
 */
@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";

    private static final Logger log = LogManager.getLogger(IdempotencyService.class);
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{16,100}");

    /**
     * @param name   metot ve uç nokta
     * @param status başarılı yanıtın HTTP kodu
     */
    public record Operation(String name, int status) {
    }

    private record Stored(String operation, String requestHash, Long userId, Long resourceId) {
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final CurrentUserService currentUser;

    public IdempotencyService(JdbcTemplate jdbc, ObjectMapper json, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.json = json;
        this.currentUser = currentUser;
    }

    /**
     * @param key    istemcinin ürettiği anahtar; null ise koruma olmadan çalışır
     * @param action kaydı oluşturan iş
     * @param idOf   oluşan kaydın kimliği
     * @param replay anahtar daha önce kullanıldıysa ilk kaydı okuyan iş
     */
    @Transactional
    public <T> T execute(String key, Operation operation, Object request, Supplier<T> action, Function<T, Long> idOf,
                         LongFunction<T> replay) {
        if (key == null) {
            return action.get();
        }
        if (!KEY.matcher(key).matches()) {
            throw ValidationFailedException.of(HEADER, "Anahtar 16-100 karakter olmalı; harf, rakam, tire ve alt çizgi içerebilir");
        }
        String hash = hash(request);
        Long userId = currentUser.currentUserId();
        int inserted = jdbc.update("""
                insert into idempotency_key (idempotency_key, operation, request_hash, response_status, created_by)
                values (?, ?, ?, ?, ?) on conflict (idempotency_key) do nothing
                """, key, operation.name(), hash, operation.status(), userId);
        if (inserted == 0) {
            return replay.apply(firstResult(key, operation, hash, userId));
        }
        T result = action.get();
        jdbc.update("update idempotency_key set resource_id = ? where idempotency_key = ?", idOf.apply(result), key);
        return result;
    }

    private long firstResult(String key, Operation operation, String hash, Long userId) {
        Stored s = jdbc.queryForObject("""
                select operation, request_hash, created_by, resource_id from idempotency_key where idempotency_key = ?
                """, (rs, n) -> new Stored(rs.getString("operation"), rs.getString("request_hash"),
                rs.getObject("created_by", Long.class), rs.getObject("resource_id", Long.class)), key);
        if (!s.operation().equals(operation.name()) || !s.requestHash().equals(hash) || !Objects.equals(s.userId(), userId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu form daha önce farklı bilgilerle kaydedildi. "
                    + "Listeden ilk kaydı kontrol edin; yeni bir kayıt için formu yeniden açın");
        }
        log.info("Tekrarlanan istek: {} için ilk kayıt döndü, id={}", operation.name(), s.resourceId());
        return s.resourceId();
    }

    private String hash(Object request) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(request)));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("İstek özeti hesaplanamadı", e);
        }
    }
}
