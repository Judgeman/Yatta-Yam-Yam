package com.nameapp.service;

import com.nameapp.model.Item;
import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;
import com.nameapp.service.WrappedService.Ranked;
import com.nameapp.service.WrappedService.Tally;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Wrapped's top dishes: all variants count for the dish, the one picked most is shown. */
class WrappedVariantTest {

    private static SelectionItem dish(String item, String price, String... options) {
        Item i = new Item();
        i.setName(item);
        i.setPrice(price != null ? new BigDecimal(price) : null);
        SelectionItem si = new SelectionItem();
        si.setItem(i);
        for (String o : options) {
            ItemOption opt = new ItemOption(o, new BigDecimal("1.00"));
            opt.setItem(i);
            si.getOptions().add(opt);
        }
        return si;
    }

    @Test
    void variantNamesReadLikeASentence() {
        assertEquals("", WrappedService.variantOf(dish("Pizza", "8.00")));
        assertEquals("Kalbfleisch", WrappedService.variantOf(dish("Döner", null, "Kalbfleisch")));
        assertEquals("Chicken and Salmon", WrappedService.variantOf(dish("Mixed salad", "7.00", "Chicken", "Salmon")));
        assertEquals("Chicken, Feta and Salmon",
                WrappedService.variantOf(dish("Mixed salad", "7.00", "Chicken", "Feta", "Salmon")));
    }

    @Test
    void theDishCountsAllVariantsAndShowsTheMostCommonOne() {
        Tally tally = new Tally();
        tally.add("Döner", 1, "Döner Haus", "Hähnchen");
        tally.add("Döner", 2, "Döner Haus", "Kalbfleisch");
        tally.add("döner", 1, "Kebab Point", "kalbfleisch");
        tally.add("Pizza", 3, "Luigi", "");

        List<Ranked> top = tally.top(3);
        assertEquals("Döner", top.get(0).getName());
        assertEquals(4, top.get(0).getCount());
        assertEquals("Kalbfleisch", top.get(0).getVariant());
        assertEquals("Döner Haus", top.get(0).getDetail());
        // A dish without options has no variant
        assertNull(top.get(1).getVariant());
    }

    @Test
    void noVariantWhenTheDishWasMostlyOrderedPlain() {
        Tally tally = new Tally();
        tally.add("Mixed salad", 2, "Salad Bar", "");
        tally.add("Mixed salad", 1, "Salad Bar", "Chicken");
        assertNull(tally.first().getVariant());

        tally.add("Mixed salad", 2, "Salad Bar", "Chicken");
        assertEquals("Chicken", tally.first().getVariant());
    }

    @Test
    void placesAndDaysHaveNoVariant() {
        Tally tally = new Tally();
        tally.add("Döner Haus", 1, null);
        assertNull(tally.first().getVariant());
    }
}
