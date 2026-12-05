package com.nameapp.service.menuimport;

import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.repository.ItemCategoryRepository;
import com.nameapp.service.ItemCategoryService;
import com.nameapp.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Categories in the menu import: from the recognised sections to the list's categories. */
class MenuImportServiceTest {

    private MenuSourceLoader loader;
    private ClaudeMenuReader claude;
    private OrderService orderService;
    private ItemCategoryService categoryService;
    private MenuImportService service;
    private ItemList list;
    private final AtomicLong ids = new AtomicLong();

    @BeforeEach
    void setUp() {
        loader = mock(MenuSourceLoader.class);
        claude = mock(ClaudeMenuReader.class);
        orderService = mock(OrderService.class);
        ItemCategoryRepository repo = mock(ItemCategoryRepository.class);
        when(repo.save(any())).thenAnswer(inv -> {
            ItemCategory category = inv.getArgument(0);
            if (category.getId() == null) category.setId(ids.incrementAndGet());
            return category;
        });
        categoryService = new ItemCategoryService(repo);
        service = new MenuImportService(loader, claude, new MenuTextParser(), orderService, categoryService);

        list = new ItemList();
        list.setId(7L);
        when(orderService.findItemList(7L)).thenReturn(Optional.of(list));
        when(orderService.addItems(eq(7L), anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(1)).size());
        when(loader.fromUpload(any())).thenReturn(MenuSource.pdf("%PDF-1.4".getBytes(StandardCharsets.US_ASCII), "menu.pdf"));
        when(claude.isEnabled()).thenReturn(true);
    }

    private static ScannedMenu.ScannedItem dish(String name, String price, String category) {
        ScannedMenu.ScannedItem item = new ScannedMenu.ScannedItem(name, "", price, new ArrayList<>());
        item.category = category;
        return item;
    }

    private MenuImportService.ScanResult scan(ScannedMenu menu, List<String> existingCategories) {
        when(claude.read(any())).thenReturn(menu);
        return service.scanUpload(new MockMultipartFile("file", "menu.pdf", "application/pdf", new byte[]{1}),
                List.of(), existingCategories);
    }

    @Test
    void scanKeepsSectionsWithTheirNotesAndTheListsSpelling() {
        ScannedMenu menu = new ScannedMenu();
        menu.items.add(dish("Schnitzel", "8.90", "MITTAGSTISCH"));
        menu.items.add(dish("Margherita", "7.50", " Pizza "));
        menu.items.add(dish("Cola", "2.50", ""));
        menu.categories.add(new ScannedMenu.ScannedCategory("Mittagstisch", "Mo–Fr 11:30–14:30"));
        menu.categories.add(new ScannedMenu.ScannedCategory("Pizza", ""));
        menu.categories.add(new ScannedMenu.ScannedCategory("Desserts", "nur abends")); // no dish in it

        MenuImportService.ScanResult result = scan(menu, List.of("Mittagstisch", "Getränke"));

        List<MenuImportForm.Row> rows = result.getForm().getRows();
        assertEquals("Mittagstisch", rows.get(0).getCategory());
        assertEquals("Pizza", rows.get(1).getCategory());
        assertEquals("", rows.get(2).getCategory());

        List<MenuImportForm.Section> sections = result.getForm().getSections();
        assertEquals(List.of("Mittagstisch", "Pizza"), sections.stream().map(MenuImportForm.Section::getName).toList());
        assertEquals("Mo–Fr 11:30–14:30", sections.get(0).getNote());
        assertTrue(sections.get(0).isExisting());
        assertFalse(sections.get(1).isExisting());
        assertEquals(List.of("Mittagstisch", "Getränke", "Pizza"), result.getCategoryOptions());
    }

    @Test
    void saveCreatesMissingCategoriesWithTheirNoteAndReusesExistingOnes() {
        ItemCategory drinks = categoryService.add(list, "Getränke", null);

        MenuImportForm form = new MenuImportForm();
        form.getRows().add(row("Schnitzel", "8.90", "Mittagstisch", true));
        form.getRows().add(row("Cola", "2.50", "getränke", true));
        form.getRows().add(row("Wasser", "2.00", "", true));
        form.getRows().add(row("Tiramisu", "4.50", "Desserts", false)); // not ticked: no category either
        MenuImportForm.Section lunch = new MenuImportForm.Section();
        lunch.setName("Mittagstisch");
        lunch.setNote("Mo–Fr 11:30–14:30");
        form.getSections().add(lunch);

        assertEquals(3, service.save(7L, form));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OrderService.NewItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(orderService).addItems(eq(7L), captor.capture());
        List<OrderService.NewItem> items = captor.getValue();
        assertEquals("Mittagstisch", items.get(0).getCategory().getName());
        assertEquals("Mo–Fr 11:30–14:30", items.get(0).getCategory().getNote());
        assertSame(drinks, items.get(1).getCategory());
        assertNull(items.get(2).getCategory());
        assertEquals(List.of("Getränke", "Mittagstisch"), list.getCategories().stream().map(ItemCategory::getName).toList());
    }

    private static MenuImportForm.Row row(String name, String price, String category, boolean include) {
        MenuImportForm.Row row = new MenuImportForm.Row();
        row.setName(name);
        row.setPrice(price);
        row.setCategory(category);
        row.setInclude(include);
        return row;
    }
}
