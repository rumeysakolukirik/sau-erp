package com.sau.erp.party.service;

import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.domain.Party;

/**
 * VKN (10 hane) ve TCKN (11 hane) algoritmik kontrolü (BR-01, CAR-03).
 * Algoritmalar GİB ve NVİ'nin yayımladığı kontrol hanesi kurallarıdır.
 */
public final class TaxIdValidator {

    private TaxIdValidator() {
    }

    /** Kişi türüne göre doğrular; hata varsa kullanıcıya gösterilecek mesajı, yoksa null döner. */
    public static String validate(LegalType legalType, String taxId) {
        if (taxId == null || taxId.isBlank()) {
            return "VKN/TCKN zorunludur";
        }
        return switch (legalType) {
            case CORPORATE -> isValidVkn(taxId) ? null : "Geçerli bir VKN giriniz (10 hane, kontrol hanesi tutmalı)";
            case INDIVIDUAL -> isValidTckn(taxId) ? null : "Geçerli bir TCKN giriniz (11 hane, kontrol haneleri tutmalı)";
        };
    }

    public static boolean isValidVkn(String vkn) {
        if (vkn == null || !vkn.matches("\\d{10}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            int digit = vkn.charAt(i) - '0';
            int tmp = (digit + 9 - i) % 10;
            int value = (tmp * (1 << (9 - i))) % 9;
            if (tmp != 0 && value == 0) {
                value = 9;
            }
            sum += value;
        }
        int check = (10 - (sum % 10)) % 10;
        return check == vkn.charAt(9) - '0';
    }

    public static boolean isValidTckn(String tckn) {
        if (tckn == null || !tckn.matches("\\d{11}") || tckn.charAt(0) == '0') {
            return false;
        }
        if (Party.FINAL_CONSUMER_TAX_ID.equals(tckn)) {
            return true; // nihai tüketici (e-Arşiv) için GİB'in kabul ettiği özel değer
        }
        int[] d = new int[11];
        for (int i = 0; i < 11; i++) {
            d[i] = tckn.charAt(i) - '0';
        }
        int odd = d[0] + d[2] + d[4] + d[6] + d[8];
        int even = d[1] + d[3] + d[5] + d[7];
        int d10 = ((odd * 7 - even) % 10 + 10) % 10;
        int first10 = odd + even + d[9];
        return d10 == d[9] && first10 % 10 == d[10];
    }
}
