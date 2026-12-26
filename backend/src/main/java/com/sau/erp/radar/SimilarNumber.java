package com.sau.erp.radar;

import java.util.Locale;

/** Belge numarası benzerliği (KR-04): bir iki karakteri farklı yazılmış numaralar. */
final class SimilarNumber {

    private static final int MAX_DIFFERENCE = 2;

    private SimilarNumber() {
    }

    static boolean similar(String a, String b) {
        String x = normalize(a);
        String y = normalize(b);
        return Math.abs(x.length() - y.length()) <= MAX_DIFFERENCE && distance(x, y) <= MAX_DIFFERENCE;
    }

    private static String normalize(String s) {
        return s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /** Levenshtein uzaklığı: birini diğerine çevirmek için gereken ekleme, silme ve değiştirme sayısı. */
    static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int[] current = new int[b.length() + 1];
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int replace = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(replace, Math.min(previous[j], current[j - 1]) + 1);
            }
            previous = current;
        }
        return previous[b.length()];
    }
}
