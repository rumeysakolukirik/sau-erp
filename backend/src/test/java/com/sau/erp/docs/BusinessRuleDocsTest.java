package com.sau.erp.docs;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * İş kuralı belgeleri kodla birlikte güncel kalsın: kodda geçen her BR numarası iş analizinde tanımlıdır ve izlenebilirlik
 * tablosundaki her sınıf ve metot gerçekten vardır. Metot adı değişirse bu test hatalı satırı gösterir.
 */
class BusinessRuleDocsTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final Path TRACE = ROOT.resolve("docs/07-is-kurali-izlenebilirligi.md");
    private static final Pattern RULE = Pattern.compile("\\bBR-\\d{2}\\b");
    private static final Pattern REFERENCE = Pattern.compile("`(\\w+)\\.(\\w+)`");

    private static Set<String> rulesIn(String text) {
        Set<String> found = new TreeSet<>();
        Matcher m = RULE.matcher(text);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    /** Tablo satırları: ilk sütunu BR numarası olanlar. */
    private static List<String[]> rows(Path doc) throws IOException {
        return Files.readAllLines(doc).stream().filter(l -> l.startsWith("| BR-")).map(l -> l.split("\\|")).toList();
    }

    private static Set<String> ids(Path doc) throws IOException {
        Set<String> ids = new TreeSet<>();
        for (String[] row : rows(doc)) {
            assertThat(ids.add(row[1].trim())).as("%s: %s iki kez yazılmış", doc.getFileName(), row[1].trim()).isTrue();
        }
        return ids;
    }

    private static List<Path> sources(String folder) throws IOException {
        try (Stream<Path> files = Files.walk(ROOT.resolve(folder))) {
            return files.filter(Files::isRegularFile).filter(p -> p.toString().matches(".*\\.(java|sql|jsx?)")).toList();
        }
    }

    @Test
    void kodda_gecen_her_kural_is_analizinde_tanimlidir() throws IOException {
        Set<String> used = new TreeSet<>();
        for (String folder : List.of("backend/src", "frontend/src", "mobile/src")) {
            for (Path p : sources(folder)) {
                used.addAll(rulesIn(Files.readString(p)));
            }
        }
        Set<String> defined = ids(ROOT.resolve("docs/01-is-analiz-dokumani.md"));
        assertThat(used).isNotEmpty();
        assertThat(defined).containsAll(used);
        assertThat(ids(TRACE)).isEqualTo(defined);
    }

    @Test
    void izlenebilirlik_tablosundaki_kod_ve_testler_vardir() throws IOException {
        List<Path> java = sources("backend/src");
        List<String> missing = new ArrayList<>();
        for (String[] row : rows(TRACE)) {
            assertThat(row).as("Sütun sayısı: %s", String.join("|", row)).hasSize(5);
            check(row[1].trim(), row[3], "main", java, missing);
            check(row[1].trim(), row[4], "test", java, missing);
        }
        assertThat(missing).isEmpty();
    }

    private static void check(String rule, String cell, String sourceSet, List<Path> java, List<String> missing)
            throws IOException {
        Matcher m = REFERENCE.matcher(cell);
        int count = 0;
        while (m.find()) {
            count++;
            String file = m.group(1) + ".java";
            Pattern method = Pattern.compile("\\b" + m.group(2) + "\\(");
            boolean found = false;
            for (Path p : java) {
                if (p.getFileName().toString().equals(file) && p.startsWith(ROOT.resolve("backend/src/" + sourceSet))
                        && method.matcher(Files.readString(p)).find()) {
                    found = true;
                }
            }
            if (!found) {
                missing.add(rule + " → " + m.group());
            }
        }
        if (count == 0) {
            missing.add(rule + ": " + sourceSet + " sütunu boş");
        }
    }
}
