package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.OrderThanks;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.*;
import com.nameapp.service.WrappedService.Helper;
import com.nameapp.service.WrappedService.PersonalStats;
import com.nameapp.service.WrappedService.SharedDish;
import com.nameapp.service.WrappedService.Tally;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Wrapped's lunch buddy, the dish two people share and "a little thank you". */
class WrappedBuddyTest {

    private FoodOrderRepository orderRepo;
    private OrderThanksRepository thanksRepo;
    private WrappedService service;
    private final List<FoodOrder> orders = new ArrayList<>();

    private AppUser paula;
    private AppUser nik;
    private AppUser lea;
    private AppUser otto;
    private long nextId = 100;

    @BeforeEach
    void setUp() {
        orderRepo = mock(FoodOrderRepository.class);
        when(orderRepo.findByOrderDateBetweenAndStatusInOrderByOrderDateAscIdAsc(any(), any(), any()))
                .thenReturn(orders);
        thanksRepo = mock(OrderThanksRepository.class);
        OrderService orderService = new OrderService(orderRepo, mock(ItemListRepository.class),
                mock(ItemRepository.class), mock(UserOrderSelectionRepository.class),
                mock(SelectionItemRepository.class), mock(PaymentEventRepository.class));
        service = new WrappedService(orderRepo, orderService, thanksRepo);

        paula = user(1L, "Paula");
        nik = user(2L, "Nik");
        lea = user(3L, "Lea");
        otto = user(4L, "Otto");
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser(name);
        user.setId(id);
        return user;
    }

    private FoodOrder order(String place, AppUser creator, String paidBy) {
        FoodOrder order = new FoodOrder();
        order.setId(nextId++);
        order.setOrderDate(LocalDate.of(2026, 3, 1).plusDays(orders.size()));
        order.setPlaceName(place);
        order.setCreator(creator);
        order.setPaidByName(paidBy);
        order.setStatus(FoodOrder.OrderStatus.CLOSED);
        orders.add(order);
        return order;
    }

    private static void eats(FoodOrder order, AppUser user, String dish, String price, int quantity) {
        UserOrderSelection sel = new UserOrderSelection();
        sel.setOrder(order);
        sel.setUser(user);
        Item item = new Item();
        item.setName(dish);
        item.setPrice(new BigDecimal(price));
        SelectionItem si = new SelectionItem();
        si.setItem(item);
        si.setQuantity(quantity);
        si.setSelection(sel);
        sel.getItems().add(si);
        order.getSelections().add(sel);
    }

    private PersonalStats wrappedOf(AppUser user) {
        return service.build(2026, user).getMe();
    }

    @Test
    void theLunchBuddyIsWhoTheUserAteWithMostOften() {
        for (int i = 0; i < 3; i++) {
            FoodOrder o = order("Pizzeria Roma", otto, null);
            eats(o, paula, "Pizza Margherita", "8.50", 1);
            eats(o, nik, i == 0 ? "Pizza Diavolo" : "pizza margherita", "8.50", 1);
        }
        FoodOrder sushi = order("Sushi Bar", otto, null);
        eats(sushi, paula, "Maki", "6.00", 1);
        eats(sushi, lea, "Maki", "6.00", 1);
        eats(sushi, nik, "Nigiri", "7.00", 1);
        // An order without Paula doesn't count for her
        FoodOrder without = order("Sushi Bar", otto, null);
        eats(without, lea, "Maki", "6.00", 1);
        eats(without, otto, "Maki", "6.00", 1);

        PersonalStats me = wrappedOf(paula);

        assertEquals("Nik", me.getLunchBuddy().getName());
        assertEquals(4, me.getLunchBuddy().getCount());
        assertEquals("Pizzeria Roma", me.getLunchBuddy().getDetail());
        assertEquals(2, me.getCompanionCount());
        SharedDish shared = me.getSharedDish();
        assertEquals("Pizza Margherita", shared.getName());
        assertEquals(3, shared.getMine());
        assertEquals(2, shared.getTheirs());
    }

    @Test
    void noBuddyAfterOneSharedOrderAndNoSharedDishWithoutOne() {
        FoodOrder once = order("Pizzeria Roma", otto, null);
        eats(once, paula, "Pizza Margherita", "8.50", 1);
        eats(once, nik, "Pizza Diavolo", "10.00", 1);

        PersonalStats me = wrappedOf(paula);
        assertNull(me.getLunchBuddy());
        assertNull(me.getSharedDish());
        assertEquals(1, me.getCompanionCount());

        FoodOrder again = order("Pizzeria Roma", otto, null);
        eats(again, paula, "Tiramisu", "5.00", 1);
        eats(again, nik, "Pasta", "9.00", 1);

        me = wrappedOf(paula);
        assertEquals("Nik", me.getLunchBuddy().getName());
        assertNull(me.getSharedDish());
    }

    @Test
    void theSharedDishIsTheOneBothHadMost() {
        Tally mine = new Tally();
        mine.add("Pizza Margherita", 6, null);
        mine.add("Tiramisu", 9, null);
        mine.add("Pasta", 3, null);
        Tally theirs = new Tally();
        theirs.add("pizza margherita", 3, null);
        theirs.add("Tiramisu", 1, null);
        theirs.add("Pasta", 3, null);

        // Margherita: min(6, 3) = 3 like pasta, but Paula had it more often
        SharedDish shared = WrappedService.sharedDish(mine, theirs);
        assertEquals("Pizza Margherita", shared.getName());
        assertEquals(6, shared.getMine());
        assertEquals(3, shared.getTheirs());

        Tally nothingInCommon = new Tally();
        nothingInCommon.add("Sushi", 4, null);
        assertNull(WrappedService.sharedDish(mine, nothingInCommon));
    }

    @Test
    void theThankYouSlideListsWhoAdvancedTheMoneyForTheUser() {
        // Nik paid twice for Paula, Lea once (as creator), Paula once herself
        FoodOrder a = order("Pizzeria Roma", otto, "Nik");
        eats(a, paula, "Pizza", "8.00", 1);
        FoodOrder b = order("Pizzeria Roma", lea, "nik");
        eats(b, paula, "Pizza", "9.00", 1);
        FoodOrder c = order("Sushi Bar", lea, null);
        eats(c, paula, "Maki", "20.00", 1);
        FoodOrder d = order("Sushi Bar", otto, "Paula");
        eats(d, paula, "Maki", "6.00", 1);
        eats(d, nik, "Maki", "6.00", 1);
        FoodOrder e = order("Döner Haus", otto, null);
        eats(e, paula, "Döner", "7.50", 1);

        List<Helper> helpers = wrappedOf(paula).getHelpers();

        assertEquals(3, helpers.size());
        assertEquals("Nik", helpers.get(0).getName());
        assertEquals(2, helpers.get(0).getCount());
        assertEquals(new BigDecimal("17.00"), helpers.get(0).getAmount());
        // Same count: the larger amount first
        assertEquals("Lea", helpers.get(1).getName());
        assertEquals("Otto", helpers.get(2).getName());
        assertTrue(helpers.stream().noneMatch(h -> h.getName().equals("Paula")));
    }

    @Test
    void thankYousForTheUsersWorkAreCounted() {
        FoodOrder mine = order("Pizzeria Roma", paula, null);
        eats(mine, paula, "Pizza", "8.00", 1);
        eats(mine, nik, "Pizza", "8.00", 1);
        FoodOrder notMine = order("Pizzeria Roma", otto, null);
        eats(notMine, paula, "Pizza", "8.00", 1);
        eats(notMine, nik, "Pizza", "8.00", 1);
        when(thanksRepo.findByOrder_OrderDateBetween(any(), any())).thenReturn(List.of(
                new OrderThanks(mine, nik),
                new OrderThanks(notMine, nik),
                new OrderThanks(notMine, paula)));

        assertEquals(1, wrappedOf(paula).getThanksReceived());
        assertEquals(2, wrappedOf(otto).getThanksReceived());
        assertEquals(0, wrappedOf(nik).getThanksReceived());
    }
}
