package com.nameapp.service.menuimport;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Reads prices as people write them: "8,50", "8.50 €", "€ 12", "1.234,50", "9,-". */
public final class MenuPrices {

    private MenuPrices() {
    }

    /** The price as a positive-or-zero amount with two decimals, or null if it isn't one. */
    public static BigDecimal parse(String text) {
        if (text == null) return null;
        String s = text.replaceAll("[^0-9.,]", "");
        if (s.isEmpty() || !s.matches(".*\\d.*")) return null;
        // "9,-" leaves "9,": drop a trailing separator
        s = s.replaceAll("[.,]+$", "");
        int lastComma = s.lastIndexOf(',');
        int lastDot = s.lastIndexOf('.');
        int decimal = Math.max(lastComma, lastDot);
        String normalized;
        if (decimal < 0) {
            normalized = s;
        } else {
            String fraction = s.substring(decimal + 1);
            String whole = s.substring(0, decimal).replaceAll("[.,]", "");
            // "1.234" (thousands, no decimals) vs. "12.5" / "12.50" (decimals)
            if (fraction.length() == 3 && (lastComma < 0 || lastDot < 0)) {
                normalized = whole + fraction;
            } else {
                normalized = (whole.isEmpty() ? "0" : whole) + "." + fraction;
            }
        }
        try {
            BigDecimal value = new BigDecimal(normalized).setScale(2, RoundingMode.HALF_UP);
            return value.signum() >= 0 && value.compareTo(new BigDecimal("100000")) < 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
