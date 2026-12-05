package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.*;
import com.nameapp.service.OrderService.InvalidItemException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** "Suggest a dish": someone who orders along puts a dish the list is missing on it. */
class OrderServiceSuggestionTest {

    // A Tuesday
    private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 8);

    private final AtomicLong ids = new AtomicLong(100);
    private ItemRepository itemRepo;
    private UserOrderSelectionRepository selectionRepo;
    private SelectionItemRepository selectionItemRepo;
    private OrderService service;

    private AppUser listCreator;
    private AppUser orderCreator;
    private AppUser anna;
    private AppUser ben;
    private ItemList list;
    private FoodOrder order;

    @BeforeEach
    void setUp() {
        itemRepo = mock(ItemRepository.class);
        // Like the database: saving gives the item an id
        when(itemRepo.save(any())).thenAnswer(inv -> {
            Item item = inv.getArgument(0);
            if (item.getId() == null) item.setId(ids.incrementAndGet());
            return item;
        });
        selectionRepo = mock(UserOrderSelectionRepository.class);
        when(selectionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        selectionItemRepo = mock(SelectionItemRepository.class);
        service = new OrderService(mock(FoodOrderRepository.class), mock(ItemListRepository.class), itemRepo,
                selectionRepo, selectionItemRepo, mock(PaymentEventRepository.class));

        listCreator = user(1L, "Lena");
        orderCreator = user(2L, "Otto");
        anna = user(3L, "Anna");
        ben = user(4L, "Ben");

        list = new ItemList();
        list.setId(10L);
        list.setName("Pizzeria Roma");
        list.setCreator(listCreator);

        order = new FoodOrder();
        order.setId(20L);
        order.setCreator(orderCreator);
        order.setItemList(list);
        order.setOrderDate(TUESDAY);
        order.setStatus(FoodOrder.OrderStatus.OPEN);
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser(name);
        user.setId(id);
        return user;
    }

    private Item listItem(String name, String price, DayOfWeek... days) {
        Item item = new Item();
        item.setId(ids.incrementAndGet());
        item.setName(name);
        item.setPrice(new BigDecimal(price));
        item.setAvailableDaySet(List.of(days));
        item.setItemList(list);
        list.getItems().add(item);
        return item;
    }

    // ── Suggesting ────────────────────────────────────────────────────────────

    @Test
    void aSuggestionGoesOnTheListMarkedWithWhoSuggestedIt() {
        ItemCategory pizza = new ItemCategory();
        pizza.setId(7L);
        pizza.setName("Pizza");
        list.getCategories().add(pizza);

        Item item = service.suggestItem(order, anna, "  Pizza   Diavolo ", new BigDecimal("9.5"),
                "  salami, chili ", 7L);

        assertNotNull(item.getId());
        assertEquals("Pizza Diavolo", item.getName());
        assertEquals(new BigDecimal("9.50"), item.getPrice());
        assertEquals("salami, chili", item.getDescription());
        assertSame(pizza, item.getCategory());
        assertSame(list, item.getItemList());
        assertTrue(list.getItems().contains(item));
        // Every day, no options: the list's creator can refine it later
        assertTrue(item.isEveryDay());
        assertFalse(item.hasOptions());
        assertTrue(item.isSuggested());
        assertTrue(item.isSuggestedBy(anna));
        assertFalse(item.isSuggestedBy(ben));
    }

    @Test
    void theListsCreatorAddsAnOrdinaryItem() {
        Item item = service.suggestItem(order, listCreator, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        assertFalse(item.isSuggested());
    }

    @Test
    void aCategoryOfAnotherListIsIgnored() {
        Item item = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, 999L);
        assertNull(item.getCategory());
    }

    @Test
    void nameAndPriceAreNeeded() {
        assertNull(OrderService.checkSuggestion("Pizza Diavolo", new BigDecimal("9.50")));
        // Free things exist (tap water, extra cutlery)
        assertNull(OrderService.checkSuggestion("Tap water", BigDecimal.ZERO));

        assertNotNull(OrderService.checkSuggestion("", new BigDecimal("9.50")));
        assertNotNull(OrderService.checkSuggestion("Pizza Diavolo", null));
        assertNotNull(OrderService.checkSuggestion("Pizza Diavolo", new BigDecimal("-1")));
        assertNotNull(OrderService.checkSuggestion("Pizza Diavolo", new BigDecimal("10000")));

        assertThrows(InvalidItemException.class,
                () -> service.suggestItem(order, anna, "   ", new BigDecimal("9.50"), null, null));
        assertThrows(InvalidItemException.class,
                () -> service.suggestItem(order, anna, "Pizza Diavolo", null, null, null));
        assertTrue(list.getItems().isEmpty());
    }

    @Test
    void longNamesAreCut() {
        String name = OrderService.cleanSuggestionName("x".repeat(150));
        assertEquals(OrderService.SUGGESTION_MAX_NAME_LENGTH, name.length());
        assertEquals("", OrderService.cleanSuggestionName(null));
    }

    @Test
    void aDishAlreadyOnTheDaysMenuIsNotAddedTwice() {
        listItem("Pizza Margherita", "8.00");

        InvalidItemException e = assertThrows(InvalidItemException.class,
                () -> service.suggestItem(order, anna, " pizza  MARGHERITA", new BigDecimal("8.00"), null, null));
        assertTrue(e.getMessage().contains("Pizza Margherita"), e.getMessage());
        assertEquals(1, list.getItems().size());
    }

    @Test
    void aDishOnlyOnOtherDaysMayBeSuggestedForToday() {
        // Monday's special, but the restaurant has it on this Tuesday, too
        listItem("Schnitzel", "12.00", DayOfWeek.MONDAY);

        assertTrue(OrderService.findOnMenu(list.getItems(), "Schnitzel", TUESDAY).isEmpty());
        assertTrue(OrderService.findOnMenu(list.getItems(), "Schnitzel", TUESDAY.minusDays(1)).isPresent());
        Item item = service.suggestItem(order, anna, "Schnitzel", new BigDecimal("12.00"), null, null);
        assertTrue(item.isAvailableOn(TUESDAY));
    }

    @Test
    void onlyWhileTheOrderIsOpen() {
        for (FoodOrder.OrderStatus status : List.of(FoodOrder.OrderStatus.ORDERED, FoodOrder.OrderStatus.CLOSED,
                FoodOrder.OrderStatus.ARCHIVED)) {
            order.setStatus(status);
            assertThrows(InvalidItemException.class,
                    () -> service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null),
                    status.name());
        }
        assertTrue(list.getItems().isEmpty());
    }

    @Test
    void notOnCostSplitsOrOrdersWithoutAList() {
        order.setOrderType(FoodOrder.OrderType.SPLIT);
        assertThrows(InvalidItemException.class,
                () -> service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null));

        order.setOrderType(FoodOrder.OrderType.ITEMS);
        order.setItemList(null);
        assertThrows(InvalidItemException.class,
                () -> service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null));
    }

    // ── Taking it off again, keeping it ───────────────────────────────────────

    @Test
    void theOrdersCreatorAndTheSuggesterMayTakeASuggestionOff() {
        Item suggested = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);

        assertTrue(OrderService.mayRemoveSuggestion(suggested, order, orderCreator));
        assertTrue(OrderService.mayRemoveSuggestion(suggested, order, anna));
        assertFalse(OrderService.mayRemoveSuggestion(suggested, order, ben));
        // The list's creator deletes items the usual way
        assertFalse(OrderService.mayRemoveSuggestion(suggested, order, listCreator));
        assertFalse(OrderService.mayRemoveSuggestion(suggested, order, null));
    }

    @Test
    void theListsOwnItemsCantBeTakenOffBySomeoneElse() {
        Item regular = listItem("Pizza Margherita", "8.00");
        assertFalse(OrderService.mayRemoveSuggestion(regular, order, orderCreator));

        Item suggested = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        when(itemRepo.findById(suggested.getId())).thenReturn(Optional.of(suggested));
        service.acceptSuggestion(suggested.getId());

        // Kept by the list's creator: one of the list's own items now
        assertFalse(suggested.isSuggested());
        assertFalse(OrderService.mayRemoveSuggestion(suggested, order, anna));
        assertFalse(OrderService.mayRemoveSuggestion(suggested, order, orderCreator));
    }

    @Test
    void onlyThroughAnOrderWithTheSameList() {
        Item suggested = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);

        ItemList otherList = new ItemList();
        otherList.setId(11L);
        FoodOrder otherOrder = new FoodOrder();
        otherOrder.setCreator(ben);
        otherOrder.setItemList(otherList);
        assertFalse(OrderService.mayRemoveSuggestion(suggested, otherOrder, ben));
    }

    /** A selection of the user in the order with these dishes, one each. */
    private static UserOrderSelection selection(FoodOrder order, AppUser user, Item... items) {
        UserOrderSelection selection = new UserOrderSelection();
        selection.setOrder(order);
        selection.setUser(user);
        for (Item item : items) {
            SelectionItem line = new SelectionItem();
            line.setItem(item);
            line.setSelection(selection);
            selection.getItems().add(line);
        }
        return selection;
    }

    private static SelectionItem lineOf(UserOrderSelection selection, Item item) {
        return selection.getItems().stream().filter(si -> si.getItem() == item).findFirst().orElseThrow();
    }

    @Test
    void ownPicksInThisOrderGoWithTheSuggestion() {
        Item margherita = listItem("Pizza Margherita", "8.00");
        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        UserOrderSelection annas = selection(order, anna, margherita, diavolo);
        when(selectionItemRepo.findByItem_Id(diavolo.getId())).thenReturn(List.of(lineOf(annas, diavolo)));

        service.removeSuggestion(diavolo, order, anna);

        assertEquals(1, annas.getItems().size());
        assertSame(margherita, annas.getItems().get(0).getItem());
        verify(selectionRepo).save(annas);
        verify(itemRepo).delete(diavolo);
        assertFalse(list.getItems().contains(diavolo));
    }

    @Test
    void anOrderWithNothingElseInItIsLeft() {
        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        UserOrderSelection annas = selection(order, anna, diavolo);
        when(selectionItemRepo.findByItem_Id(diavolo.getId())).thenReturn(List.of(lineOf(annas, diavolo)));

        service.removeSuggestion(diavolo, order, anna);

        verify(selectionRepo).delete(annas);
        verify(itemRepo).delete(diavolo);
    }

    @Test
    void pickedBySomeoneElseItStays() {
        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        UserOrderSelection bens = selection(order, ben, diavolo);
        when(selectionItemRepo.findByItem_Id(diavolo.getId())).thenReturn(List.of(lineOf(bens, diavolo)));

        // Not by the suggester, nor by the order's creator
        assertThrows(IllegalStateException.class, () -> service.removeSuggestion(diavolo, order, anna));
        assertThrows(IllegalStateException.class, () -> service.removeSuggestion(diavolo, order, orderCreator));
        assertEquals(1, bens.getItems().size());
        verify(itemRepo, never()).delete(any());
        assertTrue(list.getItems().contains(diavolo));
    }

    @Test
    void ownPicksStayOnceTheOrderWasPlaced() {
        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        UserOrderSelection annas = selection(order, anna, diavolo);
        when(selectionItemRepo.findByItem_Id(diavolo.getId())).thenReturn(List.of(lineOf(annas, diavolo)));
        order.setStatus(FoodOrder.OrderStatus.ORDERED);

        assertThrows(IllegalStateException.class, () -> service.removeSuggestion(diavolo, order, anna));
        assertEquals(1, annas.getItems().size());
        verify(itemRepo, never()).delete(any());
    }

    @Test
    void notPickedItCanGoAfterTheOrderWasPlaced() {
        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        order.setStatus(FoodOrder.OrderStatus.ORDERED);

        service.removeSuggestion(diavolo, order, orderCreator);

        verify(itemRepo).delete(diavolo);
    }

    @Test
    void pickedInAnotherOrderItStays() {
        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        FoodOrder lastWeek = new FoodOrder();
        lastWeek.setId(19L);
        lastWeek.setItemList(list);
        UserOrderSelection annasLastWeek = selection(lastWeek, anna, diavolo);
        when(selectionItemRepo.findByItem_Id(diavolo.getId())).thenReturn(List.of(lineOf(annasLastWeek, diavolo)));

        assertThrows(IllegalStateException.class, () -> service.removeSuggestion(diavolo, order, anna));
        verify(itemRepo, never()).delete(any());
    }

    // ── Putting one in the order ──────────────────────────────────────────────

    @Test
    void oneGoesIntoTheOrderNextToWhatWasPickedBefore() {
        Item margherita = listItem("Pizza Margherita", "8.00");
        UserOrderSelection selection = new UserOrderSelection();
        selection.setOrder(order);
        selection.setUser(anna);
        SelectionItem picked = new SelectionItem();
        picked.setItem(margherita);
        picked.setQuantity(2);
        picked.setSelection(selection);
        selection.getItems().add(picked);
        when(selectionRepo.findByOrderAndUser(order, anna)).thenReturn(Optional.of(selection));

        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        service.addDish(order, anna, diavolo);

        assertEquals(2, selection.getItems().size());
        assertEquals(2, selection.getItems().get(0).getQuantity());
        SelectionItem added = selection.getItems().get(1);
        assertSame(diavolo, added.getItem());
        assertEquals(1, added.getQuantity());
        assertSame(selection, added.getSelection());

        // Once more: the same line counts up
        service.addDish(order, anna, diavolo);
        assertEquals(2, selection.getItems().size());
        assertEquals(2, added.getQuantity());
    }

    @Test
    void aDishWithACommentIsNotCountedUp() {
        Item diavolo = service.suggestItem(order, anna, "Pizza Diavolo", new BigDecimal("9.50"), null, null);
        UserOrderSelection selection = new UserOrderSelection();
        SelectionItem spicy = new SelectionItem();
        spicy.setItem(diavolo);
        spicy.setQuantity(1);
        spicy.setComment("extra hot");
        selection.getItems().add(spicy);
        when(selectionRepo.findByOrderAndUser(order, anna)).thenReturn(Optional.of(selection));

        service.addDish(order, anna, diavolo);

        assertEquals(2, selection.getItems().size());
        assertEquals(1, spicy.getQuantity());
    }

    @Test
    void itemsWhereAChoiceIsNeededAreNotPutInTheOrder() {
        Item curry = listItem("Red curry", "0");
        curry.setPrice(null);
        ItemOption chicken = new ItemOption("Chicken", new BigDecimal("11.50"));
        chicken.setId(ids.incrementAndGet());
        chicken.setItem(curry);
        curry.getOptions().add(chicken);

        service.addDish(order, anna, curry);

        verify(selectionRepo, never()).save(any());
    }
}
