package com.nameapp.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ItemOptionsTest {

    static Item item(String name, String price, ItemOption... options) {
        Item item = new Item();
        item.setName(name);
        item.setPrice(price != null ? new BigDecimal(price) : null);
        long id = 1;
        for (ItemOption o : options) {
            o.setId(id++);
            o.setItem(item);
            item.getOptions().add(o);
        }
        return item;
    }

    static ItemOption option(String name, String price) {
        return new ItemOption(name, new BigDecimal(price));
    }

    static SelectionItem line(Item item, int quantity, ItemOption... picked) {
        SelectionItem si = new SelectionItem();
        si.setItem(item);
        si.setQuantity(quantity);
        si.getOptions().addAll(List.of(picked));
        return si;
    }

    @Test
    void extrasComeOnTopOfTheBasePrice() {
        ItemOption chicken = option("Chicken", "3.00");
        ItemOption salmon = option("Salmon", "5.00");
        Item salad = item("Mixed salad", "7.00", chicken, salmon);

        assertTrue(salad.isWithExtras());
        assertFalse(salad.isChoiceRequired());
        assertEquals(new BigDecimal("7.00"), salad.getStartingPrice());
        assertFalse(salad.isStartingPriceOnly());

        assertEquals(new BigDecimal("7.00"), line(salad, 1).getUnitPrice());
        assertEquals("Mixed salad", line(salad, 1).getDisplayName());

        SelectionItem both = line(salad, 2, chicken, salmon);
        assertEquals(new BigDecimal("15.00"), both.getUnitPrice());
        assertEquals(new BigDecimal("30.00"), both.getLineTotal());
        assertEquals("Mixed salad + Chicken + Salmon", both.getDisplayName());
    }

    @Test
    void withoutBasePriceTheChosenOptionIsThePrice() {
        ItemOption chicken = option("Chicken", "11.50");
        ItemOption beef = option("Beef", "13.50");
        ItemOption tofu = option("Tofu", "10.50");
        Item curry = item("Red curry", null, chicken, beef, tofu);

        assertTrue(curry.isChoiceRequired());
        assertFalse(curry.isWithExtras());
        assertEquals(new BigDecimal("10.50"), curry.getStartingPrice());
        assertTrue(curry.isStartingPriceOnly());

        SelectionItem twoBeef = line(curry, 2, beef);
        assertEquals(new BigDecimal("13.50"), twoBeef.getUnitPrice());
        assertEquals(new BigDecimal("27.00"), twoBeef.getLineTotal());
        assertEquals("Red curry (Beef)", twoBeef.getDisplayName());
    }

    @Test
    void choicesAtOnePriceAreNotShownAsFrom() {
        Item bowl = item("Bowl", null, option("Rice", "9.00"), option("Noodles", "9.00"));
        assertTrue(bowl.isChoiceRequired());
        assertFalse(bowl.isStartingPriceOnly());
        assertEquals(new BigDecimal("9.00"), bowl.getStartingPrice());
    }

    @Test
    void itemsWithoutOptionsWorkAsBefore() {
        Item pizza = item("Pizza", "8.50");
        assertFalse(pizza.hasOptions());
        assertFalse(pizza.isChoiceRequired());
        assertFalse(pizza.isWithExtras());

        UserOrderSelection sel = new UserOrderSelection();
        sel.getItems().add(line(pizza, 3));
        assertEquals(new BigDecimal("25.50"), sel.getSubtotal());
    }

    @Test
    void subtotalAddsUpAllLinesWithTheirOptions() {
        ItemOption chicken = option("Chicken", "11.50");
        ItemOption tofu = option("Tofu", "10.50");
        Item curry = item("Red curry", null, chicken, tofu);
        ItemOption salmon = option("Salmon", "5.00");
        Item salad = item("Mixed salad", "7.00", salmon);

        UserOrderSelection sel = new UserOrderSelection();
        sel.getItems().add(line(curry, 2, chicken));
        sel.getItems().add(line(curry, 1, tofu));
        sel.getItems().add(line(salad, 1, salmon));
        // 2 × 11.50 + 10.50 + (7 + 5)
        assertEquals(new BigDecimal("45.50"), sel.getSubtotal());
    }
}
