package com.nameapp.service;

import com.nameapp.model.Item;
import com.nameapp.model.ItemList;
import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.service.OrderService.InvalidSelectionException;
import com.nameapp.service.OrderService.OptionInput;
import com.nameapp.service.OrderService.OrderLine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OrderServiceOptionsTest {

    private static long nextId = 1;

    private static Item item(String name, String price, ItemOption... options) {
        Item item = new Item();
        item.setId(nextId++);
        item.setName(name);
        item.setPrice(price != null ? new BigDecimal(price) : null);
        for (ItemOption o : options) {
            o.setId(nextId++);
            o.setItem(item);
            item.getOptions().add(o);
        }
        return item;
    }

    private static ItemOption option(String name, String price) {
        return new ItemOption(name, new BigDecimal(price));
    }

    private static OptionInput input(String name, String price) {
        return new OptionInput(null, name, price != null ? new BigDecimal(price) : null);
    }

    // ── Saving an item ────────────────────────────────────────────────────────

    @Test
    void anItemNeedsAPriceOrOptionsToChooseFrom() {
        assertNull(OrderService.checkItem(new BigDecimal("7.00"), List.of()));
        assertNull(OrderService.checkItem(new BigDecimal("7.00"), List.of(input("Chicken", "3.00"))));
        assertNull(OrderService.checkItem(null, List.of(input("Chicken", "11.50"), input("Tofu", "10.50"))));
        // An extra for nothing is fine, e.g. "no onions"
        assertNull(OrderService.checkItem(new BigDecimal("7.00"), List.of(input("No onions", "0"))));

        assertNotNull(OrderService.checkItem(null, List.of()));
        assertNotNull(OrderService.checkItem(new BigDecimal("-1"), List.of()));
        assertNotNull(OrderService.checkItem(null, List.of(input("Chicken", null))));
        assertNotNull(OrderService.checkItem(null, List.of(input(" ", "3.00"))));
        assertNotNull(OrderService.checkItem(new BigDecimal("7.00"), List.of(input("Chicken", "-3"))));
    }

    // ── Saving a selection ────────────────────────────────────────────────────

    @Test
    void dishesWithTheSameChoiceBecomeOneLine() {
        ItemOption chicken = option("Chicken", "11.50");
        ItemOption beef = option("Beef", "13.50");
        Item curry = item("Red curry", null, chicken, beef);

        List<SelectionItem> lines = OrderService.linesFor(curry,
                List.of(Set.of(chicken.getId()), Set.of(beef.getId()), Set.of(chicken.getId())));

        assertEquals(2, lines.size());
        assertEquals("Red curry (Chicken)", lines.get(0).getDisplayName());
        assertEquals(2, lines.get(0).getQuantity());
        assertEquals("Red curry (Beef)", lines.get(1).getDisplayName());
        assertEquals(1, lines.get(1).getQuantity());
    }

    @Test
    void everyDishOfAnItemWithoutPriceNeedsExactlyOneChoice() {
        ItemOption chicken = option("Chicken", "11.50");
        ItemOption beef = option("Beef", "13.50");
        Item curry = item("Red curry", null, chicken, beef);

        assertThrows(InvalidSelectionException.class,
                () -> OrderService.linesFor(curry, List.of(Set.of(chicken.getId()), Set.of())));
        assertThrows(InvalidSelectionException.class,
                () -> OrderService.linesFor(curry, List.of(Set.of(chicken.getId(), beef.getId()))));
    }

    @Test
    void extrasAreOptionalAndCanBeCombined() {
        ItemOption chicken = option("Chicken", "3.00");
        ItemOption salmon = option("Salmon", "5.00");
        Item salad = item("Mixed salad", "7.00", chicken, salmon);

        List<SelectionItem> lines = OrderService.linesFor(salad,
                List.of(Set.of(), Set.of(salmon.getId(), chicken.getId()), Set.of()));

        assertEquals(2, lines.size());
        assertEquals("Mixed salad", lines.get(0).getDisplayName());
        assertEquals(2, lines.get(0).getQuantity());
        assertEquals("Mixed salad + Chicken + Salmon", lines.get(1).getDisplayName());
        assertEquals(new BigDecimal("15.00"), lines.get(1).getUnitPrice());
    }

    @Test
    void optionsOfOtherItemsAreIgnored() {
        ItemOption salmon = option("Salmon", "5.00");
        Item salad = item("Mixed salad", "7.00", salmon);
        ItemOption foreign = option("Gold leaf", "99.00");
        item("Dessert", "4.00", foreign);

        List<SelectionItem> lines = OrderService.linesFor(salad, List.of(Set.of(foreign.getId())));
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).getOptions().isEmpty());
        assertEquals(new BigDecimal("7.00"), lines.get(0).getUnitPrice());
    }

    // ── Phone order: everything added up ──────────────────────────────────────

    @Test
    void orderLinesAddUpTheSameDishAcrossParticipants() {
        ItemOption chicken = option("Chicken", "11.50");
        ItemOption tofu = option("Tofu", "10.50");
        Item curry = item("Red curry", null, chicken, tofu);
        Item pizza = item("Pizza", "8.00");
        ItemList list = new ItemList();
        list.getItems().add(curry);
        list.getItems().add(pizza);

        UserOrderSelection anna = selection(
                OrderService.linesFor(curry, List.of(Set.of(chicken.getId()), Set.of(tofu.getId()))));
        UserOrderSelection ben = selection(
                OrderService.linesFor(curry, List.of(Set.of(chicken.getId()))));
        ben.getItems().addAll(OrderService.linesFor(pizza, List.of(Set.of())));

        List<OrderLine> lines = OrderService.getOrderLines(list, List.of(anna, ben));

        assertEquals(3, lines.size());
        assertEquals("Red curry (Chicken)", lines.get(0).getName());
        assertEquals(2, lines.get(0).getQuantity());
        assertEquals(new BigDecimal("23.00"), lines.get(0).getTotal());
        assertEquals("Red curry (Tofu)", lines.get(1).getName());
        assertEquals(1, lines.get(1).getQuantity());
        assertEquals("Pizza", lines.get(2).getName());
        assertEquals(new BigDecimal("8.00"), lines.get(2).getUnitPrice());
    }

    private static UserOrderSelection selection(List<SelectionItem> lines) {
        UserOrderSelection sel = new UserOrderSelection();
        sel.getItems().addAll(lines);
        return sel;
    }
}
