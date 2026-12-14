package com.sau.erp.finance;

import java.math.BigInteger;

/** IBAN kontrol hanesi doğrulaması (ISO 13616, mod 97). TR IBAN'ı 26 karakterdir. */
public final class IbanValidator {

    private IbanValidator() {
    }

    public static String normalize(String iban) {
        return iban == null ? null : iban.replaceAll("\\s", "").toUpperCase();
    }

    public static boolean isValid(String raw) {
        String iban = normalize(raw);
        if (iban == null || !iban.matches("[A-Z]{2}\\d{2}[A-Z0-9]{10,30}")) {
            return false;
        }
        if (iban.startsWith("TR") && iban.length() != 26) {
            return false;
        }
        String rearranged = iban.substring(4) + iban.substring(0, 4);
        StringBuilder digits = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            digits.append(Character.getNumericValue(c));
        }
        return new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
    }
}
