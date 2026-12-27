package com.sau.erp.inbox.mail;

import com.sau.erp.mail.EmailDispatcher;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.FolderNotFoundException;
import jakarta.mail.Address;
import jakarta.mail.FetchProfile;
import jakarta.mail.Folder;
import jakarta.mail.FolderClosedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.StoreClosedException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.search.ComparisonTerm;
import jakarta.mail.search.ReceivedDateTerm;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Predicate;

/**
 * Fatura posta kutusunu IMAP ile okur. Kutu salt okunur açılır: e-postalar okundu sayılmaz, taşınmaz, silinmez.
 * Bu yüzden hangi e-postanın işlendiğini posta kutusu değil veritabanı bilir.
 */
@Component
class ImapMailbox {

    private static final Logger log = LogManager.getLogger(ImapMailbox.class);
    private static final String TIMEOUT_MS = "15000";
    /** Sağlık adresi yavaş posta sunucusunu beklemesin. */
    private static final String CHECK_TIMEOUT_MS = "3000";
    private static final int MAX_FILES = 20;
    private static final int MAX_DEPTH = 10;

    interface Handler {
        /** @return e-posta sorunsuz işlendiyse true */
        boolean handle(IncomingMail mail);
    }

    private final MailInboxProperties properties;
    private final int maxBytes;

    ImapMailbox(MailInboxProperties properties, @Value("${erp.storage.max-bytes:10485760}") int maxBytes) {
        this.properties = properties;
        this.maxBytes = maxBytes;
    }

    /**
     * Verilen andan sonra gelen, daha önce alınmamış e-postaları eskiden yeniye işler.
     *
     * @param known daha önce alınmış e-postanın anahtarı mı
     * @return okunamayan veya işlenemeyen e-posta sayısı
     */
    int read(Instant since, Predicate<String> known, Handler handler) throws MessagingException {
        int failed = 0;
        try (Store store = connect(TIMEOUT_MS)) {
            try (Folder folder = store.getFolder(properties.folder())) {
                folder.open(Folder.READ_ONLY);
                Message[] messages = folder.search(new ReceivedDateTerm(ComparisonTerm.GE, Date.from(since)));
                FetchProfile profile = new FetchProfile();
                profile.add(FetchProfile.Item.ENVELOPE);
                profile.add(FetchProfile.Item.CONTENT_INFO);
                profile.add("Message-ID");
                profile.add(EmailDispatcher.ERP_HEADER);
                folder.fetch(messages, profile);
                for (Message m : messages) {
                    try {
                        String key = key(m);
                        if (m.getHeader(EmailDispatcher.ERP_HEADER) != null || known.test(key)) {
                            continue;
                        }
                        IncomingMail mail = toMail(key, m);
                        if (!mail.files().isEmpty() && !handler.handle(mail)) {
                            failed++;
                        }
                    } catch (FolderClosedException | StoreClosedException e) {
                        throw e;
                    } catch (MessagingException | IOException e) {
                        failed++;
                        log.warn("E-posta okunamadı: sıra={}", m.getMessageNumber(), e);
                    }
                }
            }
        }
        return failed;
    }

    /** Sunucuya giriş yapar ve klasörün varlığına bakar; e-posta okumaz. */
    void checkConnection() throws MessagingException {
        try (Store store = connect(CHECK_TIMEOUT_MS)) {
            if (!store.getFolder(properties.folder()).exists()) {
                throw new FolderNotFoundException();
            }
        }
    }

    /** Kullanıcıya gösterilecek neden. */
    String reason(MessagingException e) {
        if (e instanceof AuthenticationFailedException) {
            return "Posta sunucusu kullanıcı adını veya şifreyi kabul etmedi (MAIL_INBOX_USERNAME / MAIL_INBOX_PASSWORD)";
        }
        if (e instanceof FolderNotFoundException) {
            return "Posta kutusunda \"" + properties.folder() + "\" klasörü yok (MAIL_INBOX_FOLDER)";
        }
        return "Posta sunucusuna bağlanılamadı (" + properties.host() + ":" + properties.port() + ")";
    }

    private Store connect(String timeoutMs) throws MessagingException {
        String protocol = properties.ssl() ? "imaps" : "imap";
        Properties p = new Properties();
        p.setProperty("mail." + protocol + ".connectiontimeout", timeoutMs);
        p.setProperty("mail." + protocol + ".timeout", timeoutMs);
        p.setProperty("mail." + protocol + ".writetimeout", timeoutMs);
        p.setProperty("mail." + protocol + ".ssl.checkserveridentity", "true");
        p.setProperty("mail." + protocol + ".peek", "true");
        Store store = Session.getInstance(p).getStore(protocol);
        store.connect(properties.host(), properties.port(), properties.username(), properties.password());
        return store;
    }

    private IncomingMail toMail(String key, Message m) throws MessagingException, IOException {
        List<IncomingMail.File> files = new ArrayList<>();
        collect(m, files, 0);
        InternetAddress from = sender(m);
        Date sent = m.getReceivedDate() != null ? m.getReceivedDate() : m.getSentDate();
        return new IncomingMail(key, address(from), from == null ? null : from.getPersonal(), m.getSubject(),
                sent == null ? Instant.now() : sent.toInstant(), forged(m), files);
    }

    private void collect(Part part, List<IncomingMail.File> files, int depth) throws MessagingException, IOException {
        if (depth > MAX_DEPTH || files.size() >= MAX_FILES) {
            return;
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                collect(multipart.getBodyPart(i), files, depth + 1);
            }
            return;
        }
        if (part.isMimeType("message/rfc822")) {          // "ek olarak ilet" ile gelen e-posta
            if (part.getContent() instanceof Part inner) {
                collect(inner, files, depth + 1);
            }
            return;
        }
        String name = fileName(part);
        if (name == null) {
            return;
        }
        // İmzadaki logolar gibi gövdeye gömülü resimler ek sayılmaz
        boolean attached = Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition());
        if (!attached && MailFileType.of(name) == MailFileType.OTHER) {
            return;
        }
        try (InputStream in = part.getInputStream()) {
            byte[] content = in.readNBytes(maxBytes + 1);
            files.add(new IncomingMail.File(name, content.length > maxBytes ? null : content));
        }
    }

    private static String fileName(Part part) throws MessagingException {
        String raw = part.getFileName();
        if (raw == null) {
            return null;
        }
        String name;
        try {
            name = MimeUtility.decodeText(raw);
        } catch (UnsupportedEncodingException e) {
            name = raw;
        }
        name = name.replaceAll("\\p{Cntrl}", "").replaceAll("^.*[/\\\\]", "").strip();
        if (name.isEmpty()) {
            return null;
        }
        return name.length() <= 255 ? name : name.substring(name.length() - 255);   // uzantı sonda kalsın
    }

    /** Message-ID'yi gönderen yazar: başkasının kimliğini taklit eden e-posta asıl faturayı engellemesin diye adres de katılır. */
    private static String key(Message m) throws MessagingException {
        String[] id = m.getHeader("Message-ID");
        String text = address(sender(m)) + "|" + (id != null && id.length > 0 ? id[0].strip()
                : m.getSentDate() + "|" + m.getSubject() + "|" + m.getSize());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static InternetAddress sender(Message m) throws MessagingException {
        Address[] from = m.getFrom();
        return from != null && from.length > 0 && from[0] instanceof InternetAddress a ? a : null;
    }

    private static String address(InternetAddress a) {
        return a == null || a.getAddress() == null ? "" : a.getAddress().strip().toLowerCase(Locale.ROOT);
    }

    /** En üstteki Authentication-Results başlığını kendi posta sunucumuz yazar; alttakileri gönderen uydurmuş olabilir. */
    private static boolean forged(Message m) throws MessagingException {
        String[] results = m.getHeader("Authentication-Results");
        return results != null && results.length > 0 && results[0].toLowerCase(Locale.ROOT).contains("dmarc=fail");
    }
}
