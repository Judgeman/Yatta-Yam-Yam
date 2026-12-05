package com.nameapp.service;

import com.nameapp.model.Item;
import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.service.OrderService.Dish;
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

    private static Dish dish(Long... optionIds) {
        return new Dish(Set.of(optionIds), null);
    }

    private static Dish dish(String comment, Long... optionIds) {
        return new Dish(Set.of(optionIds), comment);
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
                List.of(dish(chicken.getId()), dish(beef.getId()), dish(chicken.getId())));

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
                () -> OrderService.linesFor(curry, List.of(dish(chicken.getId()), dish())));
        assertThrows(InvalidSelectionException.class,
                () -> OrderService.linesFor(curry, List.of(dish(chicken.getId(), beef.getId()))));
    }

    @Test
    void extrasAreOptionalAndCanBeCombined() {
        ItemOption chicken = option("Chicken", "3.00");
        ItemOption salmon = option("Salmon", "5.00");
        Item salad = item("Mixed salad", "7.00", chicken, salmon);

        List<SelectionItem> lines = OrderService.linesFor(salad,
                List.of(dish(), dish(salmon.getId(), chicken.getId()), dish()));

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

        List<SelectionItem> lines = OrderService.linesFor(salad, List.of(dish(foreign.getId())));
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).getOptions().isEmpty());
        assertEquals(new BigDecimal("7.00"), lines.get(0).getUnitPrice());
    }

    @Test
    void everyDishCanHaveItsOwnComment() {
        // Three kebabs with veal: no onions, no tomatoes, and one just as it comes
        ItemOption veal = option("Veal", "7.50");
        ItemOption chicken = option("Chicken", "7.00");
        Item kebab = item("Döner", null, veal, chicken);

        List<SelectionItem> lines = OrderService.linesFor(kebab, List.of(
                dish("no onions", veal.getId()), dish(" no   tomatoes ", veal.getId()), dish("", veal.getId())));

        assertEquals(3, lines.size());
        assertEquals("no onions", lines.get(0).getComment());
        assertEquals("no tomatoes", lines.get(1).getComment());
        assertNull(lines.get(2).getComment());
        lines.forEach(line -> assertEquals(1, line.getQuantity()));
        lines.forEach(line -> assertEquals("Döner (Veal)", line.getDisplayName()));
    }

    @Test
    void sameDishWithTheSameCommentIsOneLine() {
        Item pizza = item("Pizza", "8.00");
        List<SelectionItem> lines = OrderService.linesFor(pizza, List.of(
                dish("no olives"), dish(), dish("No olives"), dish("no olives"), dish()));

        assertEquals(3, lines.size());
        assertEquals("no olives", lines.get(0).getComment());
        assertEquals(2, lines.get(0).getQuantity());
        assertNull(lines.get(1).getComment());
        assertEquals(2, lines.get(1).getQuantity());
        // Comments are kept as written, so a different spelling is a line of its own
        assertEquals("No olives", lines.get(2).getComment());
    }

    @Test
    void commentsAreTrimmedAndShortened() {
        assertNull(SelectionItem.normalizeComment(null));
        assertNull(SelectionItem.normalizeComment("   "));
        assertEquals("no onions, extra hot", SelectionItem.normalizeComment("  no onions,\n extra   hot "));
        assertEquals(SelectionItem.MAX_COMMENT_LENGTH, SelectionItem.normalizeComment("x".repeat(500)).length());
    }

    // ── Changing prices of ordered items ──────────────────────────────────────

    @Test
    void newPricesOfOrderedThingsAreNoticed() {
        ItemOption chicken = option("Chicken", "3.00");
        ItemOption salmon = option("Salmon", "5.00");
        Item salad = item("Mixed salad", "7.00", chicken, salmon);
        Set<Long> ordered = Set.of(chicken.getId());
        List<OptionInput> same = List.of(new OptionInput(chicken.getId(), "Chicken", new BigDecimal("3")),
                new OptionInput(salmon.getId(), "Salmon", new BigDecimal("5.00")));

        assertFalse(OrderService.changesOrderedPrices(salad, new BigDecimal("7"), same, ordered));
        assertTrue(OrderService.changesOrderedPrices(salad, new BigDecimal("7.50"), same, ordered));
        // The ordered option costs more
        assertTrue(OrderService.changesOrderedPrices(salad, new BigDecimal("7.00"),
                List.of(new OptionInput(chicken.getId(), "Chicken", new BigDecimal("3.50"))), ordered));
        // Options nobody ordered, new options and renames don't touch any order
        assertFalse(OrderService.changesOrderedPrices(salad, new BigDecimal("7.00"),
                List.of(new OptionInput(chicken.getId(), "Grilled chicken", new BigDecimal("3.00")),
                        new OptionInput(salmon.getId(), "Salmon", new BigDecimal("6.00")),
                        new OptionInput(null, "Feta", new BigDecimal("2.00"))), ordered));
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
                OrderService.linesFor(curry, List.of(dish(chicken.getId()), dish(tofu.getId()))));
        UserOrderSelection ben = selection(
                OrderService.linesFor(curry, List.of(dish(chicken.getId()))));
        ben.getItems().addAll(OrderService.linesFor(pizza, List.of(dish())));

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

    @Test
    void orderLinesKeepCommentsApartPlainOnesFirst() {
        Item pizza = item("Pizza", "8.00");
        ItemList list = new ItemList();
        list.getItems().add(pizza);

        UserOrderSelection anna = selection(OrderService.linesFor(pizza, List.of(dish("no olives"), dish())));
        UserOrderSelection ben = selection(OrderService.linesFor(pizza, List.of(dish(), dish("no olives"))));

        List<OrderLine> lines = OrderService.getOrderLines(list, List.of(anna, ben));

        assertEquals(2, lines.size());
        assertNull(lines.get(0).getComment());
        assertEquals(2, lines.get(0).getQuantity());
        assertEquals("no olives", lines.get(1).getComment());
        assertEquals(2, lines.get(1).getQuantity());
    }

    @Test
    void orderLinesFollowTheGivenOrderAndKnowTheirCategory() {
        // The order page passes the items in the order of the categories
        ItemCategory lunch = new ItemCategory();
        lunch.setName("Lunch menu");
        Item pizza = item("Pizza", "8.00");
        Item soup = item("Soup", "5.00");
        soup.setCategory(lunch);

        UserOrderSelection anna = selection(OrderService.linesFor(pizza, List.of(dish())));
        anna.getItems().addAll(OrderService.linesFor(soup, List.of(dish())));

        List<OrderLine> lines = OrderService.getOrderLines(List.of(soup, pizza), List.of(anna));

        assertEquals("Soup", lines.get(0).getName());
        assertEquals("Lunch menu", lines.get(0).getCategory());
        assertSame(soup, lines.get(0).getItem());
        assertEquals("Pizza", lines.get(1).getName());
        assertNull(lines.get(1).getCategory());
    }

    private static UserOrderSelection selection(List<SelectionItem> lines) {
        UserOrderSelection sel = new UserOrderSelection();
        sel.getItems().addAll(lines);
        return sel;
    }
}
