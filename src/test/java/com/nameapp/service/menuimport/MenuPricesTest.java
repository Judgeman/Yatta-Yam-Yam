package com.nameapp.service.menuimport;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class MenuPricesTest {

    private static void assertPrice(String expected, String input) {
        assertEquals(new BigDecimal(expected), MenuPrices.parse(input), input);
    }

    @Test
    void readsCommonNotations() {
        assertPrice("8.50", "8,50");
        assertPrice("8.50", "8.50");
        assertPrice("8.50", "8,50 €");
        assertPrice("12.00", "€ 12");
        assertPrice("9.00", "9,-");
        assertPrice("1234.50", "1.234,50");
        assertPrice("1234.00", "1.234");
        assertPrice("12.50", "12.5");
    }

    @Test
    void rejectsNonPrices() {
        assertNull(MenuPrices.parse(null));
        assertNull(MenuPrices.parse(""));
        assertNull(MenuPrices.parse("auf Anfrage"));
        assertNull(MenuPrices.parse("-"));
    }
}
