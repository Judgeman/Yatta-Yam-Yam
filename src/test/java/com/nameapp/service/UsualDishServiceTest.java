package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.ItemList;
import com.nameapp.model.ItemOption;
import com.nameapp.model.Restaurant;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.UserOrderSelectionRepository;
import com.nameapp.service.UsualDishService.Usual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** "The usual?": the dish someone ordered most often from a place, offered with one click. */
class UsualDishServiceTest {

    // A Tuesday
    private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 8);

    private UserOrderSelectionRepository selectionRepo;
    private UsualDishService service;
    private AppUser paula;
    private Restaurant roma;
    private ItemList menu;
    private long nextId = 100;

    @BeforeEach
    void setUp() {
        selectionRepo = mock(UserOrderSelectionRepository.class);
        service = new UsualDishService(selectionRepo);
        paula = new AppUser("Paula");
        paula.setId(3L);
        roma = new Restaurant();
        roma.setId(7L);
        roma.setName("Pizzeria Roma");
        menu = new ItemList();
        menu.setId(10L);
    }

    private Item item(String name, String price, String... options) {
        Item item = new Item();
        item.setId(nextId++);
        item.setName(name);
        item.setPrice(price != null ? new BigDecimal(price) : null);
        for (String o : options) {
            ItemOption option = new ItemOption(o, new BigDecimal("1.50"));
            option.setId(nextId++);
            option.setItem(item);
            item.getOptions().add(option);
        }
        return item;
    }

    private FoodOrder order(LocalDate date, Restaurant restaurant, ItemList list) {
        FoodOrder order = new FoodOrder();
        order.setId(nextId++);
        order.setOrderDate(date);
        order.setRestaurant(restaurant);
        order.setItemList(list);
        order.setStatus(FoodOrder.OrderStatus.CLOSED);
        return order;
    }

    private UserOrderSelection had(LocalDate date, Item item, String comment, String... options) {
        return had(order(date, roma, menu), item, comment, options);
    }

    private static UserOrderSelection had(FoodOrder order, Item item, String comment, String... options) {
        UserOrderSelection sel = new UserOrderSelection();
        sel.setOrder(order);
        sel.setUser(new AppUser("Paula"));
        add(sel, item, comment, options);
        return sel;
    }

    private static void add(UserOrderSelection sel, Item item, String comment, String... options) {
        SelectionItem si = new SelectionItem();
        si.setItem(item);
        si.setQuantity(1);
        si.setComment(comment);
        si.setSelection(sel);
        for (String name : options) {
            si.getOptions().add(item.getOptions().stream().filter(o -> o.getName().equals(name)).findFirst()
                    .orElseThrow());
        }
        sel.getItems().add(si);
    }

    // ── Picking the dish ──────────────────────────────────────────────────────

    @Test
    void theDishHadMostOftenWins() {
        Item margherita = item("Pizza Margherita", "8.50");
        Item diavolo = item("Pizza Diavolo", "10.00");
        List<UserOrderSelection> past = List.of(
                had(LocalDate.of(2026, 10, 1), margherita, null),
                had(LocalDate.of(2026, 10, 8), margherita, null),
                had(LocalDate.of(2026, 11, 20), diavolo, null));

        Usual usual = UsualDishService.pick(past, List.of(margherita, diavolo));

        assertSame(margherita, usual.getItem());
        assertEquals(2, usual.getOrders());
        assertEquals(LocalDate.of(2026, 10, 8), usual.getLastDate());
        assertTrue(usual.isUsual());
        assertEquals("Pizza Margherita", usual.getDisplayName());
    }

    @Test
    void aDishCountsOncePerOrder() {
        Item margherita = item("Pizza Margherita", "8.50");
        Item diavolo = item("Pizza Diavolo", "10.00");
        // Two Diavolos in one order (a second line for a colleague) don't beat two orders of Margherita
        UserOrderSelection big = had(LocalDate.of(2026, 11, 1), diavolo, null);
        add(big, diavolo, "for Tom");
        add(big, diavolo, null);
        List<UserOrderSelection> past = List.of(
                big,
                had(LocalDate.of(2026, 10, 1), margherita, null),
                had(LocalDate.of(2026, 10, 8), margherita, null));

        assertSame(margherita, UsualDishService.pick(past, List.of(margherita, diavolo)).getItem());
    }

    @Test
    void onATieTheMoreRecentDishWinsAndOnceIsSameAsLastTime() {
        Item margherita = item("Pizza Margherita", "8.50");
        Item diavolo = item("Pizza Diavolo", "10.00");
        List<UserOrderSelection> past = List.of(
                had(LocalDate.of(2026, 10, 1), margherita, null),
                had(LocalDate.of(2026, 11, 3), diavolo, null));

        Usual usual = UsualDishService.pick(past, List.of(margherita, diavolo));
        assertSame(diavolo, usual.getItem());
        assertFalse(usual.isUsual());
    }

    @Test
    void optionsAndCommentMakeTheDish() {
        Item salad = item("Mixed salad", "7.00", "Chicken", "Feta");
        List<UserOrderSelection> past = List.of(
                had(LocalDate.of(2026, 9, 1), salad, null),
                had(LocalDate.of(2026, 10, 1), salad, "no onions", "Feta", "Chicken"),
                had(LocalDate.of(2026, 11, 1), salad, "No onions", "Chicken", "Feta"));

        Usual usual = UsualDishService.pick(past, List.of(salad));

        assertEquals(2, usual.getOrders());
        assertEquals("No onions", usual.getComment());
        assertEquals(2, usual.getOptions().size());
        assertEquals(new BigDecimal("10.00"), usual.getUnitPrice());
        assertEquals("Mixed salad + Chicken + Feta", usual.getDisplayName());
        assertEquals(salad.getOptions().get(0).getId() + "," + salad.getOptions().get(1).getId(),
                usual.getOptionIds());
    }

    @Test
    void aCopiedListStillFindsTheDishByName() {
        Item oldCurry = item("Red curry", null, "Chicken", "Tofu");
        List<UserOrderSelection> past = List.of(
                had(LocalDate.of(2026, 10, 1), oldCurry, null, "Tofu"),
                had(LocalDate.of(2026, 11, 1), oldCurry, null, "Tofu"));
        // New prices: the same dish on a copy of the list, with other ids
        Item newCurry = item("red curry", null, "Chicken", "tofu");

        Usual usual = UsualDishService.pick(past, List.of(newCurry));

        assertSame(newCurry, usual.getItem());
        assertSame(newCurry.getOptions().get(1), usual.getOptions().get(0));
        assertEquals("red curry (tofu)", usual.getDisplayName());
        assertEquals(new BigDecimal("1.50"), usual.getUnitPrice());
    }

    @Test
    void aDishNoLongerOnTheMenuMakesWayForTheNextOne() {
        Item margherita = item("Pizza Margherita", "8.50");
        Item diavolo = item("Pizza Diavolo", "10.00");
        Item salad = item("Mixed salad", "7.00", "Chicken");
        List<UserOrderSelection> past = List.of(
                had(LocalDate.of(2026, 9, 1), margherita, null),
                had(LocalDate.of(2026, 9, 8), margherita, null),
                had(LocalDate.of(2026, 9, 15), margherita, null),
                had(LocalDate.of(2026, 10, 1), salad, null, "Chicken"),
                had(LocalDate.of(2026, 10, 8), salad, null, "Chicken"),
                had(LocalDate.of(2026, 11, 1), diavolo, null));

        // No Margherita any more, and the salad lost its chicken
        Item saladNow = item("Mixed salad", "7.00", "Feta");
        Usual usual = UsualDishService.pick(past, List.of(diavolo, saladNow));
        assertSame(diavolo, usual.getItem());

        assertNull(UsualDishService.pick(past, List.of(saladNow)));
        assertNull(UsualDishService.pick(List.of(), List.of(diavolo)));
    }

    @Test
    void aDishWithAChoiceNeedsExactlyOneOption() {
        Item curry = item("Red curry", null, "Chicken", "Tofu");
        // From before the dish needed a choice
        List<UserOrderSelection> past = List.of(
                had(LocalDate.of(2026, 10, 1), curry, null),
                had(LocalDate.of(2026, 10, 8), curry, null));
        assertNull(UsualDishService.pick(past, List.of(curry)));
    }

    // ── Where it is offered ───────────────────────────────────────────────────

    @Test
    void onlyDishesFromThisPlaceOnTodaysMenuCount() {
        Item margherita = item("Pizza Margherita", "8.50");
        Item lunchPizza = item("Lunch pizza", "6.50");
        lunchPizza.setAvailableDaySet(List.of(DayOfWeek.MONDAY));
        menu.getItems().addAll(List.of(margherita, lunchPizza));

        Restaurant sushi = new Restaurant();
        sushi.setId(8L);
        ItemList sushiMenu = new ItemList();
        sushiMenu.setId(11L);
        Item maki = item("Maki", "6.00");

        FoodOrder today = order(TUESDAY, roma, menu);
        today.setStatus(FoodOrder.OrderStatus.OPEN);
        List<UserOrderSelection> past = new ArrayList<>(List.of(
                had(LocalDate.of(2026, 11, 2), lunchPizza, null),
                had(LocalDate.of(2026, 11, 9), lunchPizza, null),
                had(LocalDate.of(2026, 11, 16), lunchPizza, null),
                had(LocalDate.of(2026, 10, 1), margherita, null),
                had(order(LocalDate.of(2026, 11, 3), sushi, sushiMenu), maki, null),
                had(order(LocalDate.of(2026, 11, 10), sushi, sushiMenu), maki, null),
                had(order(LocalDate.of(2026, 11, 17), sushi, sushiMenu), maki, null)));
        when(selectionRepo.findByUser(paula)).thenReturn(past);

        // The lunch pizza is only on Mondays, the maki are from somewhere else
        Usual usual = service.findUsual(today, paula, List.of(margherita, lunchPizza, maki));
        assertSame(margherita, usual.getItem());
        assertFalse(usual.isUsual());
    }

    @Test
    void notOnOrdersThatAreNotOpenOrHaveNoMenu() {
        Item margherita = item("Pizza Margherita", "8.50");
        when(selectionRepo.findByUser(paula)).thenReturn(List.of(had(LocalDate.of(2026, 11, 1), margherita, null)));

        FoodOrder ordered = order(TUESDAY, roma, menu);
        ordered.setStatus(FoodOrder.OrderStatus.ORDERED);
        assertNull(service.findUsual(ordered, paula, List.of(margherita)));

        FoodOrder split = order(TUESDAY, roma, null);
        split.setStatus(FoodOrder.OrderStatus.OPEN);
        split.setOrderType(FoodOrder.OrderType.SPLIT);
        assertNull(service.findUsual(split, paula, List.of()));

        FoodOrder open = order(TUESDAY, roma, menu);
        open.setStatus(FoodOrder.OrderStatus.OPEN);
        assertNotNull(service.findUsual(open, paula, List.of(margherita)));
    }

    @Test
    void thePlaceIsTheRestaurantOrForOldOrdersTheList() {
        ItemList otherList = new ItemList();
        otherList.setId(12L);
        Restaurant other = new Restaurant();
        other.setId(9L);

        FoodOrder now = order(TUESDAY, roma, menu);
        assertTrue(UsualDishService.samePlace(order(TUESDAY, roma, otherList), now));
        assertTrue(UsualDishService.samePlace(order(TUESDAY, null, menu), now));
        assertFalse(UsualDishService.samePlace(order(TUESDAY, other, otherList), now));
        assertFalse(UsualDishService.samePlace(order(TUESDAY, null, null), now));
    }
}
