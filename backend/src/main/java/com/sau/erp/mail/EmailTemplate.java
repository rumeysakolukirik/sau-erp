package com.sau.erp.mail;

import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * E-posta gövdesi: aynı içerikten düz metin ve HTML üretir. Değerler (ör. gelen faturadaki gönderen unvanı)
 * dışarıdan gelebildiği için HTML'e her zaman kaçırılarak yazılır.
 */
public final class EmailTemplate {

    private static final String FONT = "font-family:Segoe UI,Arial,sans-serif;";

    private final StringBuilder text = new StringBuilder();
    private final StringBuilder html = new StringBuilder();

    public EmailTemplate title(String value) {
        text.append(value).append("\n\n");
        html.append("<h1 style=\"margin:0 0 16px;font-size:20px;line-height:28px;color:#12263f\">").append(esc(value)).append("</h1>");
        return this;
    }

    public EmailTemplate paragraph(String value) {
        text.append(value).append("\n\n");
        html.append("<p style=\"margin:0 0 16px;font-size:15px;line-height:23px;color:#33475b\">")
                .append(esc(value).replace("\n", "<br>")).append("</p>");
        return this;
    }

    /** Etiket: değer satırları. pairs = etiket1, değer1, etiket2, değer2 ... (değeri null olan atlanır). */
    public EmailTemplate facts(String... pairs) {
        html.append("<table role=\"presentation\" width=\"100%\" style=\"border-collapse:collapse;margin:0 0 20px\">");
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (pairs[i + 1] == null) {
                continue;
            }
            text.append(pairs[i]).append(": ").append(pairs[i + 1]).append('\n');
            html.append("<tr><td style=\"padding:8px 12px 8px 0;border-bottom:1px solid #e6eaf0;font-size:14px;color:#66788a\">")
                    .append(esc(pairs[i])).append("</td><td align=\"right\" style=\"padding:8px 0;border-bottom:1px solid #e6eaf0;"
                            + "font-size:14px;color:#12263f;font-weight:600\">")
                    .append(esc(pairs[i + 1])).append("</td></tr>");
        }
        text.append('\n');
        html.append("</table>");
        return this;
    }

    /** Bağlantılı liste öğesi (günlük özet). */
    public EmailTemplate item(String heading, String detail, String url) {
        text.append("- ").append(heading).append("\n  ").append(detail).append("\n  ").append(url).append("\n\n");
        html.append("<div style=\"padding:12px 0;border-bottom:1px solid #e6eaf0\"><a href=\"").append(esc(url))
                .append("\" style=\"font-size:15px;font-weight:600;color:#1657c4;text-decoration:none\">").append(esc(heading))
                .append("</a><div style=\"font-size:13px;line-height:20px;color:#66788a\">").append(esc(detail)).append("</div></div>");
        return this;
    }

    public EmailTemplate button(String label, String url) {
        text.append(label).append(": ").append(url).append("\n\n");
        html.append("<p style=\"margin:20px 0\"><a href=\"").append(esc(url))
                .append("\" style=\"display:inline-block;padding:11px 20px;border-radius:6px;background:#1657c4;color:#ffffff;"
                        + "font-size:15px;font-weight:600;text-decoration:none\">").append(esc(label)).append("</a></p>");
        return this;
    }

    public String text() {
        return text.toString().strip();
    }

    public String html() {
        return wrap(html.toString());
    }

    /** Kullanıcının düzenlediği düz metni (hatırlatma taslağı) aynı görünümde HTML'e çevirir. */
    static String htmlFromText(String value) {
        List<String> parts = new ArrayList<>();
        for (String p : value.strip().split("\\R{2,}")) {
            parts.add(p.strip());
        }
        EmailTemplate t = new EmailTemplate();
        parts.forEach(t::paragraph);
        return t.html();
    }

    private static String wrap(String content) {
        return "<!DOCTYPE html><html lang=\"tr\"><head><meta charset=\"utf-8\"></head><body style=\"margin:0;background:#f3f5f8;" + FONT
                + "\"><table role=\"presentation\" width=\"100%\"><tr><td align=\"center\" style=\"padding:24px 12px\">"
                + "<table role=\"presentation\" width=\"100%\" style=\"max-width:560px;background:#ffffff;border-radius:10px\">"
                + "<tr><td style=\"padding:28px;" + FONT + "\">" + content + "</td></tr></table>"
                + "<p style=\"font-size:12px;color:#8494a5;margin:16px 0 0\">Bu e-posta SAÜ ERP tarafından gönderildi.</p>"
                + "</td></tr></table></body></html>";
    }

    private static String esc(String v) {
        return HtmlUtils.htmlEscape(v == null ? "" : v, "UTF-8");
    }
}
