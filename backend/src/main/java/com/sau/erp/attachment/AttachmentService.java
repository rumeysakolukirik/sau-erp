package com.sau.erp.attachment;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.user.service.CurrentUserService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

/**
 * Dosya saklama: erp.storage.dir altında yıl/ay klasörleri. Dosya adı rastgele UUID'dir
 * (kullanıcının verdiği ad yalnızca üst bilgi olarak tutulur; yol enjeksiyonu yok).
 */
@Service
public class AttachmentService {

    private static final Logger log = LogManager.getLogger(AttachmentService.class);
    private static final Set<String> ALLOWED = Set.of(
            "application/pdf", "application/xml", "text/xml", "image/png", "image/jpeg");

    private final AttachmentRepository repository;
    private final CurrentUserService currentUser;
    private final Path root;
    private final long maxBytes;

    public AttachmentService(AttachmentRepository repository, CurrentUserService currentUser,
                             @Value("${erp.storage.dir}") String dir,
                             @Value("${erp.storage.max-bytes:10485760}") long maxBytes) {
        this.repository = repository;
        this.currentUser = currentUser;
        this.root = Path.of(dir).toAbsolutePath().normalize();
        this.maxBytes = maxBytes;
    }

    @Transactional
    public AttachmentDto store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ValidationFailedException.of("file", "Dosya seçilmedi");
        }
        if (file.getSize() > maxBytes) {
            throw ValidationFailedException.of("file", "Dosya en fazla " + (maxBytes / 1024 / 1024) + " MB olabilir");
        }
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ALLOWED.contains(type)) {
            throw ValidationFailedException.of("file", "İzin verilen türler: PDF, XML, PNG, JPEG");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Dosya okunamadı", e);
        }
        return store(baseName(file.getOriginalFilename()), type, content);
    }

    /**
     * Adın klasör kısmını atar. {@code Path.of} kullanılmaz: sunucunun dil ayarı UTF-8 değilse Türkçe harfli adda
     * hata verir ve yükleme 500 dönerdi.
     */
    static String baseName(String original) {
        if (original == null) {
            return "dosya";
        }
        String name = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1).trim();
        return name.isEmpty() ? "dosya" : name;
    }

    /** Başka bir kanaldan (ör. e-posta eki) gelen dosyayı saklar; içerik türüyle uyuşmalıdır. */
    @Transactional
    public AttachmentDto store(String name, String type, byte[] content) {
        if (!matchesType(content, type)) {
            throw ValidationFailedException.of("file", "Dosya içeriği bildirilen türle (" + type + ") uyuşmuyor");
        }
        LocalDate today = LocalDate.now();
        Path dir = root.resolve(String.valueOf(today.getYear())).resolve(String.format("%02d", today.getMonthValue()));
        Path target = dir.resolve(UUID.randomUUID().toString());
        try {
            Files.createDirectories(dir);
            Files.write(target, content);
            String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
            Attachment a = repository.save(new Attachment(name.length() > 255 ? name.substring(0, 255) : name, type,
                    content.length, sha, root.relativize(target).toString(), currentUser.currentUserId()));
            log.info("Dosya yüklendi: id={} ad={} boyut={} sha256={}", a.getId(), name, content.length, sha);
            return AttachmentDto.from(a);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Dosya kaydedilemedi", e);
        }
    }

    @Transactional(readOnly = true)
    public Attachment find(Long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Dosya", id));
    }

    public byte[] content(Attachment a) {
        Path path = root.resolve(a.getStoragePath()).normalize();
        if (!path.startsWith(root)) {
            throw new BusinessException("Geçersiz dosya yolu");
        }
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new NotFoundException("Dosya içeriği", a.getId());
        }
    }

    /**
     * Tarayıcının bildirdiği türe güvenilmez: dosyanın ilk baytları türle uyuşmalı (PDF "%PDF", PNG imzası,
     * JPEG FFD8FF, XML "<"). Aksi halde ör. "fatura.pdf" adıyla HTML/script yüklenebilirdi.
     */
    public static boolean matchesType(byte[] content, String type) {
        byte[] head = Arrays.copyOf(content, Math.min(content.length, 8));
        int n = head.length;
        return switch (type) {
            case "application/pdf" -> startsWith(head, n, '%', 'P', 'D', 'F');
            case "image/png" -> startsWith(head, n, 0x89, 'P', 'N', 'G');
            case "image/jpeg" -> startsWith(head, n, 0xFF, 0xD8, 0xFF);
            default -> isXml(head, n);
        };
    }

    private static boolean startsWith(byte[] head, int n, int... sig) {
        if (n < sig.length) return false;
        for (int i = 0; i < sig.length; i++) {
            if ((head[i] & 0xFF) != sig[i]) return false;
        }
        return true;
    }

    private static boolean isXml(byte[] head, int n) {
        int i = 0;
        if (n >= 3 && (head[0] & 0xFF) == 0xEF && (head[1] & 0xFF) == 0xBB && (head[2] & 0xFF) == 0xBF) i = 3;  // UTF-8 BOM
        while (i < n && (head[i] == ' ' || head[i] == '\n' || head[i] == '\r' || head[i] == '\t')) i++;
        return i < n && head[i] == '<';
    }
}
