package com.sau.erp.definition.tcmb;

import com.sau.erp.definition.service.ExchangeRateSource.DailyRates;
import com.sau.erp.definition.service.ExchangeRateSource.Rate;
import com.sau.erp.definition.service.ExchangeRateSource.UnreadableException;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/** TCMB'nin günlük kur XML'ini okur. Döviz (ForexBuying/ForexSelling) kurları alınır, efektif kurlar alınmaz. */
final class TcmbRateParser {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final int SCALE = 6;

    private TcmbRateParser() {
    }

    static DailyRates parse(byte[] xml) {
        try {
            Element root = factory().newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getDocumentElement();
            if (!"Tarih_Date".equals(root.getTagName())) {
                throw new UnreadableException("Beklenmeyen kök eleman: " + root.getTagName(), null);
            }
            LocalDate date = LocalDate.parse(root.getAttribute("Tarih"), DATE);
            Map<String, Rate> rates = new HashMap<>();
            NodeList list = root.getElementsByTagName("Currency");
            for (int i = 0; i < list.getLength(); i++) {
                Element c = (Element) list.item(i);
                BigDecimal unit = positive(c, "Unit");
                BigDecimal buying = positive(c, "ForexBuying");
                BigDecimal selling = positive(c, "ForexSelling");
                if (unit != null && buying != null && selling != null) {
                    // Japon yeni gibi birimler 100'lük açıklanır; tabloda 1 birimin karşılığı durur
                    rates.put(c.getAttribute("CurrencyCode"), new Rate(buying.divide(unit, SCALE, RoundingMode.HALF_UP),
                            selling.divide(unit, SCALE, RoundingMode.HALF_UP)));
                }
            }
            return new DailyRates(date, rates);
        } catch (SAXException | IOException | DateTimeException | NumberFormatException e) {
            throw new UnreadableException("TCMB kur dosyası okunamadı: " + e.getMessage(), e);
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Boş veya sıfır kur yok sayılır. */
    private static BigDecimal positive(Element parent, String tag) {
        NodeList found = parent.getElementsByTagName(tag);
        String text = found.getLength() == 0 ? "" : found.item(0).getTextContent().trim();
        BigDecimal value = text.isEmpty() ? BigDecimal.ZERO : new BigDecimal(text);
        return value.signum() > 0 ? value : null;
    }

    private static DocumentBuilderFactory factory() throws ParserConfigurationException {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        return f;
    }
}
