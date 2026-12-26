package com.sau.erp.inbox.mail;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** XML dosyasını kendi bildirdiği karakter kodlamasıyla (ör. ISO-8859-9) metne çevirir. */
final class XmlBytes {

    private static final Pattern ENCODING = Pattern.compile("^(\\s*<\\?xml[^>]*?encoding\\s*=\\s*[\"'])([A-Za-z0-9._-]+)([\"'])");

    private XmlBytes() {
    }

    /** Dönen metnin bildirimi UTF-8 olarak düzeltilir; çünkü belge bundan sonra UTF-8 okunur. */
    static String decode(byte[] bytes) {
        String head = new String(bytes, 0, Math.min(bytes.length, 200), StandardCharsets.ISO_8859_1).replace("\u00EF\u00BB\u00BF", "");
        Matcher m = ENCODING.matcher(head);
        String charset = m.find() ? m.group(2) : "UTF-8";
        try {
            String text = Charset.forName(charset).newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
            return ENCODING.matcher(text).replaceFirst("$1UTF-8$3");
        } catch (CharacterCodingException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Dosyanın karakter kodlaması okunamadı (" + charset + ")", e);
        }
    }
}
