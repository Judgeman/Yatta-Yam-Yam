package com.nameapp.service;

import com.nameapp.model.*;
import com.nameapp.repository.ItemListRepository;
import com.nameapp.repository.ItemRepository;
import com.nameapp.repository.MenuAttachmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Copying an item list, e.g. for new prices, without touching the old list and its orders. */
class ItemListCopyServiceTest {

    private static final byte[] PDF = "%PDF-1.4 the menu".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path uploads;

    private final AtomicLong ids = new AtomicLong(100);
    private ItemListCopyService service;
    private MenuAttachmentService attachments;
    private ItemList source;
    private final Restaurant palace = new Restaurant("Pizza Palace", FoodOrder.Location.KASSEL);
    private final AppUser anna = user("Anna");
    private final AppUser ben = user("Ben");

    private AppUser user(String name) {
        AppUser u = new AppUser();
        u.setId(ids.incrementAndGet());
        u.setName(name);
        return u;
    }

    @BeforeEach
    void setUp() {
        palace.setId(ids.incrementAndGet());

        // Saving gives ids, to the list's categories too, as the database does
        ItemListRepository listRepo = mock(ItemListRepository.class);
        when(listRepo.save(any())).thenAnswer(inv -> {
            ItemList l = inv.getArgument(0);
            if (l.getId() == null) l.setId(ids.incrementAndGet());
            l.getCategories().forEach(c -> { if (c.getId() == null) c.setId(ids.incrementAndGet()); });
            return l;
        });
        ItemRepository itemRepo = mock(ItemRepository.class);
        when(itemRepo.save(any())).thenAnswer(inv -> {
            Item i = inv.getArgument(0);
            i.setId(ids.incrementAndGet());
            return i;
        });
        MenuAttachmentRepository attachmentRepo = mock(MenuAttachmentRepository.class);
        when(attachmentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        attachments = new MenuAttachmentService(attachmentRepo, uploads);
        service = new ItemListCopyService(listRepo, itemRepo, attachments);

        source = new ItemList();
        source.setId(ids.incrementAndGet());
        source.setName("Pizza Menu");
        source.setCreator(anna);
        source.setRestaurant(palace);
    }

    private ItemCategory category(String name, String note, int position) {
        ItemCategory c = new ItemCategory();
        c.setId(ids.incrementAndGet());
        c.setName(name);
        c.setNote(note);
        c.setPosition(position);
        c.setItemList(source);
        source.getCategories().add(c);
        return c;
    }

    private Item item(String name, String price, ItemCategory category) {
        Item i = new Item();
        i.setId(ids.incrementAndGet());
        i.setName(name);
        i.setPrice(price != null ? new BigDecimal(price) : null);
        i.setCategory(category);
        i.setItemList(source);
        source.getItems().add(i);
        return i;
    }

    private static ItemOption option(Item item, String name, String price, int position) {
        ItemOption o = new ItemOption(name, new BigDecimal(price));
        o.setPosition(position);
        o.setItem(item);
        item.getOptions().add(o);
        return o;
    }

    @Test
    void theCopyHasEverythingOfTheListButAsItsOwn() {
        ItemCategory lunch = category("Lunch menu", "Mon–Fri 11:30–14:30", 0);
        ItemCategory pizza = category("Pizza", null, 1);
        Item margherita = item("Margherita", "8.50", pizza);
        margherita.setDescription("Tomato, mozzarella");
        margherita.setImageUrl("/uploads/margherita.jpg");
        option(margherita, "Extra cheese", "1.00", 0);
        Item curry = item("Red curry", null, lunch);
        curry.setAvailableDaySet(Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY));
        option(curry, "Chicken", "9.90", 0);
        option(curry, "Tofu", "8.90", 1);
        item("Water", "2.00", null);

        ItemList copy = service.copy(source, "  Pizza   Menu 2027 ", ben, null, false);

        assertNotEquals(source.getId(), copy.getId());
        assertEquals("Pizza Menu 2027", copy.getName());
        assertSame(ben, copy.getCreator(), "whoever copies may change the copy on the order page");
        assertSame(palace, copy.getRestaurant());
        assertTrue(copy.isVisible());

        assertEquals(List.of("Lunch menu", "Pizza"), copy.getCategories().stream().map(ItemCategory::getName).toList());
        assertEquals("Mon–Fri 11:30–14:30", copy.getCategories().get(0).getNote());
        assertEquals(1, copy.getCategories().get(1).getPosition());
        copy.getCategories().forEach(c -> assertSame(copy, c.getItemList()));

        assertEquals(3, copy.getItems().size());
        Item m = copy.getItems().get(0);
        assertNotEquals(margherita.getId(), m.getId());
        assertSame(copy, m.getItemList());
        assertEquals("Margherita", m.getName());
        assertEquals(new BigDecimal("8.50"), m.getPrice());
        assertEquals("Tomato, mozzarella", m.getDescription());
        assertEquals("/uploads/margherita.jpg", m.getImageUrl());
        assertSame(copy.getCategories().get(1), m.getCategory(), "the copy's own category");
        assertEquals("Extra cheese", m.getOptions().get(0).getName());
        assertSame(m, m.getOptions().get(0).getItem());
        assertNotSame(margherita.getOptions().get(0), m.getOptions().get(0));

        Item c = copy.getItems().get(1);
        assertNull(c.getPrice(), "still a choice without base price");
        assertEquals(Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY), c.getAvailableDaySet());
        assertEquals(List.of("Chicken", "Tofu"), c.getOptions().stream().map(ItemOption::getName).toList());
        assertEquals(List.of(0, 1), c.getOptions().stream().map(ItemOption::getPosition).toList());
        assertSame(copy.getCategories().get(0), c.getCategory());
        assertNull(copy.getItems().get(2).getCategory());
    }

    @Test
    void theOldListStaysAsItIs() {
        Item margherita = item("Margherita", "8.50", category("Pizza", null, 0));
        option(margherita, "Extra cheese", "1.00", 0);

        ItemList copy = service.copy(source, null, ben, null, false);
        Item m = copy.getItems().get(0);
        m.setPrice(new BigDecimal("9.50"));
        m.getOptions().get(0).setPrice(new BigDecimal("1.50"));

        assertEquals(new BigDecimal("8.50"), margherita.getPrice());
        assertEquals(new BigDecimal("1.00"), margherita.getOptions().get(0).getPrice());
        assertEquals(1, source.getItems().size());
        assertSame(source, margherita.getItemList());
        assertTrue(source.isVisible());
        assertEquals("Pizza Menu", copy.getName(), "without a name: the old list's");
    }

    @Test
    void theOldListCanBeTakenOffTheNewOrderForm() {
        service.copy(source, "Pizza Menu 2027", ben, null, true);

        assertFalse(source.isVisible());
    }

    @Test
    void theCopyCanGoToAnotherRestaurant() {
        Restaurant frankfurt = new Restaurant("Pizza Palace", FoodOrder.Location.FRANKFURT);
        frankfurt.setId(ids.incrementAndGet());

        assertSame(frankfurt, service.copy(source, null, ben, frankfurt, false).getRestaurant());
    }

    @Test
    void suggestionsStaySuggestionsUnlessTheyAreTheNewCreatorsOwn() {
        item("Diavolo", "9.00", null).setSuggestedBy(ben);
        item("Funghi", "8.00", null).setSuggestedBy(anna);

        ItemList copy = service.copy(source, null, ben, null, false);

        assertNull(copy.getItems().get(0).getSuggestedBy(), "Ben owns the copy: his dish is simply on it");
        assertSame(anna, copy.getItems().get(1).getSuggestedBy());
    }

    @Test
    void menuFilesAreCopiedSoDeletingOneKeepsTheOther() throws Exception {
        MenuAttachment file = attachments.addFile(source, PDF, "Speisekarte.pdf", anna).getAttachment();
        attachments.addLink(source, "https://pizza-palace.example/menu", "Website", anna);

        ItemList copy = service.copy(source, null, ben, null, false);

        assertEquals(2, copy.getAttachments().size());
        MenuAttachment copiedFile = copy.getAttachments().get(0);
        assertNotEquals(file.getUrl(), copiedFile.getUrl());
        assertEquals("Speisekarte.pdf", copiedFile.getTitle());
        assertEquals(file.getSha256(), copiedFile.getSha256());
        assertSame(anna, copiedFile.getAddedBy(), "who added the menu stays");
        assertSame(copy, copiedFile.getItemList());
        assertEquals("https://pizza-palace.example/menu", copy.getAttachments().get(1).getUrl());

        attachments.delete(copiedFile);
        Path original = uploads.resolve("menus").resolve(file.getUrl().substring("/uploads/menus/".length()));
        assertArrayEquals(PDF, Files.readAllBytes(original));
    }

    @Test
    void menuFilesThatAreGoneAreLeftOut() throws Exception {
        MenuAttachment file = attachments.addFile(source, PDF, "Speisekarte.pdf", anna).getAttachment();
        Files.delete(uploads.resolve("menus").resolve(file.getUrl().substring("/uploads/menus/".length())));

        assertTrue(service.copy(source, null, ben, null, false).getAttachments().isEmpty());
    }

    @Test
    void namesAreCleanedAndCut() {
        assertEquals("Pizza Menu", ItemListCopyService.cleanName(" ", "Pizza Menu"));
        assertEquals("a b", ItemListCopyService.cleanName(" a   b ", "x"));
        assertEquals(100, ItemListCopyService.cleanName("x".repeat(150), "y").length());
    }
}
