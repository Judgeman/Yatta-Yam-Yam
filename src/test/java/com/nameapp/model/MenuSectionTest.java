package com.nameapp.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MenuSectionTest {

    private static ItemCategory category(long id, String name, String note) {
        ItemCategory category = new ItemCategory();
        category.setId(id);
        category.setName(name);
        category.setNote(note);
        return category;
    }

    private static Item item(String name, ItemCategory category) {
        Item item = new Item();
        item.setName(name);
        item.setPrice(BigDecimal.ONE);
        item.setCategory(category);
        return item;
    }

    @Test
    void groupsByCategoryOrderAndPutsItemsWithoutCategoryLast() {
        ItemCategory lunch = category(1, "Lunch menu", "Mon–Fri 11:30–14:30 only");
        ItemCategory pizza = category(2, "Pizza", null);
        ItemCategory drinks = category(3, "Drinks", null);
        List<Item> items = List.of(item("Cola", null), item("Margherita", pizza),
                item("Schnitzel", lunch), item("Salami", pizza));

        List<MenuSection> sections = MenuSection.group(List.of(lunch, pizza, drinks), items);

        // "Drinks" has no items and is left out
        assertEquals(List.of("Lunch menu", "Pizza", MenuSection.OTHER_NAME),
                sections.stream().map(MenuSection::getName).toList());
        assertEquals("Mon–Fri 11:30–14:30 only", sections.get(0).getNote());
        assertEquals(List.of("Margherita", "Salami"), sections.get(1).getItems().stream().map(Item::getName).toList());
        assertNull(sections.get(2).getCategory());
        assertEquals("menu-section-1", sections.get(0).getAnchor());
        assertEquals("menu-section-other", sections.get(2).getAnchor());
        assertTrue(MenuSection.hasCategories(sections));
        assertEquals(List.of("Schnitzel", "Margherita", "Salami", "Cola"),
                MenuSection.itemsOf(sections).stream().map(Item::getName).toList());
    }

    @Test
    void listWithoutCategoriesIsOneSectionWithoutHeading() {
        List<MenuSection> sections = MenuSection.group(List.of(), List.of(item("Cola", null), item("Fanta", null)));

        assertEquals(1, sections.size());
        assertFalse(MenuSection.hasCategories(sections));
        assertTrue(MenuSection.group(List.of(), List.of()).isEmpty());
    }

    @Test
    void categoryOfAnotherListCountsAsNone() {
        ItemCategory lunch = category(1, "Lunch menu", null);
        List<MenuSection> sections = MenuSection.group(List.of(lunch), List.of(item("Stray", category(99, "Elsewhere", null))));

        assertEquals(1, sections.size());
        assertNull(sections.get(0).getCategory());
        assertFalse(MenuSection.hasCategories(sections));
    }

    @Test
    void ownPicksFromAnotherDayComeFirstWithoutHeading() {
        ItemCategory lunch = category(1, "Lunch menu", null);
        ItemCategory pizza = category(2, "Pizza", null);
        List<Item> today = List.of(item("Margherita", pizza), item("Schnitzel", lunch));
        List<Item> picks = List.of(item("Tuesday's burger", lunch));

        List<MenuSection> sections = MenuSection.dayMenu(List.of(lunch, pizza), today, picks);

        assertTrue(sections.get(0).isOffDay());
        assertEquals(List.of("Tuesday's burger"), sections.get(0).getItems().stream().map(Item::getName).toList());
        assertEquals("menu-section-offday", sections.get(0).getAnchor());
        assertEquals(List.of("Lunch menu", "Pizza"), sections.subList(1, 3).stream().map(MenuSection::getName).toList());
        assertEquals(2, MenuSection.headedCount(sections));
        assertTrue(MenuSection.hasCategories(sections));
    }

    @Test
    void withoutCategoriesOwnPicksFromAnotherDayStayInTheOneSection() {
        List<MenuSection> sections = MenuSection.dayMenu(List.of(),
                List.of(item("Cola", null)), List.of(item("Tuesday's burger", null)));

        assertEquals(1, sections.size());
        assertFalse(sections.get(0).isOffDay());
        assertFalse(MenuSection.hasCategories(sections));
        assertEquals(List.of("Tuesday's burger", "Cola"), sections.get(0).getItems().stream().map(Item::getName).toList());
        assertEquals(List.of(), MenuSection.dayMenu(List.of(), List.of(), List.of()));
    }
}
