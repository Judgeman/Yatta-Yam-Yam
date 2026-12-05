package com.nameapp.service;

import com.nameapp.model.Item;
import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.repository.ItemCategoryRepository;
import com.nameapp.service.ItemCategoryService.CategoryException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ItemCategoryServiceTest {

    private ItemCategoryService service;
    private ItemList list;
    private final AtomicLong ids = new AtomicLong(100);

    @BeforeEach
    void setUp() {
        ItemCategoryRepository repo = mock(ItemCategoryRepository.class);
        // Like the database: saving gives the category an id
        when(repo.save(any())).thenAnswer(inv -> {
            ItemCategory category = inv.getArgument(0);
            if (category.getId() == null) category.setId(ids.incrementAndGet());
            return category;
        });
        service = new ItemCategoryService(repo);
        list = new ItemList();
        list.setId(1L);
    }

    private Item item(long id, String name) {
        Item item = new Item();
        item.setId(id);
        item.setName(name);
        item.setPrice(BigDecimal.TEN);
        item.setItemList(list);
        list.getItems().add(item);
        return item;
    }

    private List<String> names() {
        return list.getCategories().stream()
                .sorted((a, b) -> Integer.compare(a.getPosition(), b.getPosition()))
                .map(ItemCategory::getName).toList();
    }

    @Test
    void addsAtTheEndWithCleanNameAndNote() {
        service.add(list, "  Lunch   menu ", "  Mon–Fri 11:30–14:30 only ");
        ItemCategory pizza = service.add(list, "Pizza", "   ");

        assertEquals(List.of("Lunch menu", "Pizza"), names());
        assertEquals("Mon–Fri 11:30–14:30 only", list.getCategories().get(0).getNote());
        assertNull(pizza.getNote());
        assertSame(list, pizza.getItemList());
        assertNotNull(pizza.getId());
    }

    @Test
    void refusesEmptyAndDuplicateNames() {
        service.add(list, "Lunch menu", null);

        assertThrows(CategoryException.class, () -> service.add(list, "   ", null));
        CategoryException e = assertThrows(CategoryException.class, () -> service.add(list, "LUNCH MENU", null));
        assertTrue(e.getMessage().contains("already"), e.getMessage());
        assertEquals(1, list.getCategories().size());
    }

    @Test
    void renamesButNotToAnotherCategorysName() {
        ItemCategory lunch = service.add(list, "Lunch menu", null);
        service.add(list, "Pizza", null);

        service.update(list, lunch.getId(), "Lunch Menu", "until 14:30");
        assertEquals("Lunch Menu", lunch.getName());
        assertEquals("until 14:30", lunch.getNote());

        assertThrows(CategoryException.class, () -> service.update(list, lunch.getId(), "pizza", null));
        assertEquals("Lunch Menu", lunch.getName());
    }

    @Test
    void movesUpAndDownAndIgnoresTheEdges() {
        ItemCategory a = service.add(list, "A", null);
        service.add(list, "B", null);
        ItemCategory c = service.add(list, "C", null);

        service.move(list, c.getId(), true);
        assertEquals(List.of("A", "C", "B"), names());
        service.move(list, a.getId(), false);
        assertEquals(List.of("C", "A", "B"), names());
        service.move(list, c.getId(), true);
        assertEquals(List.of("C", "A", "B"), names());
    }

    @Test
    void deletingKeepsTheItemsWithoutCategory() {
        ItemCategory lunch = service.add(list, "Lunch menu", null);
        ItemCategory pizza = service.add(list, "Pizza", null);
        Item schnitzel = item(1, "Schnitzel");
        Item margherita = item(2, "Margherita");
        schnitzel.setCategory(lunch);
        margherita.setCategory(pizza);

        service.delete(list, lunch.getId());

        assertEquals(List.of("Pizza"), names());
        assertEquals(2, list.getItems().size());
        assertNull(schnitzel.getCategory());
        assertSame(pizza, margherita.getCategory());
    }

    @Test
    void assignsOnlyItemsAndCategoriesOfTheList() {
        ItemCategory lunch = service.add(list, "Lunch menu", null);
        Item schnitzel = item(1, "Schnitzel");
        Item cola = item(2, "Cola");
        cola.setCategory(lunch);

        Map<Long, Long> assignment = new HashMap<>();
        assignment.put(1L, lunch.getId());
        assignment.put(2L, null);          // no category
        assignment.put(99L, lunch.getId()); // not in the list
        int changed = service.assign(list, assignment);

        assertEquals(2, changed);
        assertSame(lunch, schnitzel.getCategory());
        assertNull(cola.getCategory());

        // A category id of another list means "none"
        assertEquals(1, service.assign(list, Map.of(1L, 12345L)));
        assertNull(schnitzel.getCategory());
    }

    @Test
    void findOrCreateReusesByNameAndFillsAMissingNote() {
        ItemCategory lunch = service.add(list, "Mittagstisch", null);

        ItemCategory found = service.findOrCreate(list, " mittagstisch ", "Mo–Fr 11:30–14:30");
        assertSame(lunch, found);
        assertEquals("Mo–Fr 11:30–14:30", lunch.getNote());

        // An existing note is kept
        service.findOrCreate(list, "Mittagstisch", "something else");
        assertEquals("Mo–Fr 11:30–14:30", lunch.getNote());

        ItemCategory drinks = service.findOrCreate(list, "Getränke", null);
        assertEquals(List.of("Mittagstisch", "Getränke"), names());
        assertNull(drinks.getNote());
    }

    @Test
    void stopsAtTheLimit() {
        for (int i = 0; i < ItemCategoryService.MAX_CATEGORIES; i++) service.add(list, "C" + i, null);
        assertThrows(CategoryException.class, () -> service.add(list, "One too many", null));
        assertThrows(CategoryException.class, () -> service.findOrCreate(list, "One too many", null));
        // An existing one is still found
        assertNotNull(service.findOrCreate(list, "C0", null));
    }
}
