package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.*;
import com.nameapp.service.WrappedService.Award;
import com.nameapp.service.WrappedService.Place;
import com.nameapp.service.WrappedService.Standings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Wrapped's hall of fame: who spent the most, ate the most broilers and fries, overall and per location. */
class WrappedHallOfFameTest {

    private final List<FoodOrder> orders = new ArrayList<>();
    private WrappedService service;
    private long nextId = 100;

    private AppUser paula;
    private AppUser nik;
    private AppUser lea;
    private AppUser otto;

    @BeforeEach
    void setUp() {
        FoodOrderRepository orderRepo = mock(FoodOrderRepository.class);
        when(orderRepo.findByOrderDateBetweenAndStatusInOrderByOrderDateAscIdAsc(any(), any(), any()))
                .thenReturn(orders);
        UserOrderSelectionRepository selectionRepo = mock(UserOrderSelectionRepository.class);
        when(selectionRepo.findByOrder(any())).thenAnswer(inv -> ((FoodOrder) inv.getArgument(0)).getSelections());
        OrderService orderService = new OrderService(orderRepo, mock(ItemListRepository.class),
                mock(ItemRepository.class), selectionRepo,
                mock(SelectionItemRepository.class), mock(PaymentEventRepository.class));
        service = new WrappedService(orderRepo, orderService, mock(OrderThanksRepository.class));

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

    private FoodOrder order(FoodOrder.Location location) {
        FoodOrder order = new FoodOrder();
        order.setId(nextId++);
        order.setOrderDate(LocalDate.of(2026, 3, 1).plusDays(orders.size()));
        order.setPlaceName("Rosmarin Grill");
        order.setLocation(location);
        order.setCreator(otto);
        order.setStatus(FoodOrder.OrderStatus.CLOSED);
        orders.add(order);
        return order;
    }

    private static void eats(FoodOrder order, AppUser user, String dish, String price, int quantity) {
        UserOrderSelection sel = order.getSelections().stream()
                .filter(s -> s.getUser() == user).findFirst().orElse(null);
        if (sel == null) {
            sel = new UserOrderSelection();
            sel.setOrder(order);
            sel.setUser(user);
            order.getSelections().add(sel);
        }
        Item item = new Item();
        item.setName(dish);
        item.setPrice(new BigDecimal(price));
        SelectionItem si = new SelectionItem();
        si.setItem(item);
        si.setQuantity(quantity);
        si.setSelection(sel);
        sel.getItems().add(si);
    }

    private Award award(List<Award> awards, String key) {
        return awards.stream().filter(a -> a.getKey().equals(key)).findFirst().orElse(null);
    }

    private static List<String> names(Standings standings) {
        return standings.getPlaces().stream().map(Place::getName).collect(Collectors.toList());
    }

    @Test
    void everyAwardForEveryoneAndPerLocation() {
        FoodOrder kassel = order(FoodOrder.Location.KASSEL);
        eats(kassel, nik, "1/2 Hähnchen", "6.50", 3);
        eats(kassel, nik, "Pommes", "3.00", 1);
        eats(kassel, paula, "Halbes Hähnchen mit Pommes", "9.00", 1);
        eats(kassel, lea, "Pommes", "3.00", 2);
        kassel.setTipAmount(new BigDecimal("3.00"));
        FoodOrder frankfurt = order(FoodOrder.Location.FRANKFURT);
        eats(frankfurt, lea, "Grillhähnchen", "7.00", 1);
        eats(frankfurt, otto, "Pizza Margherita", "40.00", 1);

        List<Award> awards = service.build(2026, paula).getHallOfFame();

        assertEquals(List.of("spent", "broiler", "fries"), awards.stream().map(Award::getKey).collect(Collectors.toList()));

        Award spent = award(awards, "spent");
        assertTrue(spent.isMoney());
        // Own dishes plus tip share: Otto 40.00, Nik 22.50 + 1.00, Lea 6.00 + 1.00 + 7.00
        assertEquals(List.of("Otto", "Nik", "Lea"), names(spent.getOverall()));
        assertEquals(new BigDecimal("23.50"), spent.getOverall().getPlaces().get(1).getValue());

        Award broiler = award(awards, "broiler");
        assertEquals("🍗", broiler.getEmoji());
        assertEquals(List.of("Nik", "Lea", "Paula"), names(broiler.getOverall()));
        assertEquals(List.of(1, 2, 2), broiler.getOverall().getPlaces().stream().map(Place::getRank).collect(Collectors.toList()));
        assertEquals(new BigDecimal("3"), broiler.getOverall().getPlaces().get(0).getValue());
        // The user is marked
        assertTrue(broiler.getOverall().getPlaces().get(2).isMe());

        // Per location: Kassel and Frankfurt, each on their own
        List<Standings> locations = broiler.getLocations();
        assertEquals(2, locations.size());
        Standings kasselStandings = locations.stream().filter(s -> s.getName().equals("Kassel")).findFirst().orElseThrow();
        Standings frankfurtStandings = locations.stream().filter(s -> s.getName().equals("Frankfurt")).findFirst().orElseThrow();
        assertEquals(List.of("Nik", "Paula"), names(kasselStandings));
        assertEquals(List.of("Lea"), names(frankfurtStandings));

        Award fries = award(awards, "fries");
        assertEquals(List.of("Lea", "Nik", "Paula"), names(fries.getOverall()));
        Standings friesFrankfurt = fries.getLocations().stream().filter(s -> s.getName().equals("Frankfurt")).findFirst().orElseThrow();
        assertTrue(friesFrankfurt.isEmpty());
    }

    @Test
    void theUsersOwnLocationComesFirst() {
        FoodOrder kassel = order(FoodOrder.Location.KASSEL);
        eats(kassel, nik, "Pommes", "3.00", 1);
        FoodOrder frankfurt = order(FoodOrder.Location.FRANKFURT);
        eats(frankfurt, paula, "Pommes", "3.00", 1);
        FoodOrder frankfurt2 = order(FoodOrder.Location.FRANKFURT);
        eats(frankfurt2, paula, "Pommes", "3.00", 1);

        Award fries = award(service.build(2026, paula).getHallOfFame(), "fries");

        assertEquals(List.of("Frankfurt", "Kassel"),
                fries.getLocations().stream().map(Standings::getName).collect(Collectors.toList()));
    }

    @Test
    void anAwardNobodyWonIsLeftOut() {
        FoodOrder o = order(FoodOrder.Location.KASSEL);
        eats(o, nik, "Pizza Margherita", "9.00", 1);

        List<Award> awards = service.build(2026, paula).getHallOfFame();

        assertEquals(List.of("spent"), awards.stream().map(Award::getKey).collect(Collectors.toList()));
    }

    @Test
    void ordersWithoutLocationCountOnlyForEveryone() {
        FoodOrder o = order(null);
        eats(o, nik, "Broiler", "6.00", 1);

        Award broiler = award(service.build(2026, paula).getHallOfFame(), "broiler");

        assertEquals(List.of("Nik"), names(broiler.getOverall()));
        assertTrue(broiler.getLocations().isEmpty());
    }

    @Test
    void thePodiumHasThreePlacesAndTiesShareOne() {
        FoodOrder o = order(FoodOrder.Location.KASSEL);
        eats(o, paula, "Pommes", "3.00", 2);
        eats(o, nik, "Pommes", "3.00", 2);
        eats(o, lea, "Pommes", "3.00", 1);
        eats(o, otto, "Pommes", "3.00", 1);
        AppUser max = user(5L, "Max");
        eats(o, max, "Pommes", "3.00", 1);
        AppUser zoe = user(6L, "Zoe");
        eats(o, zoe, "Bratwurst", "3.00", 1);

        Standings fries = award(service.build(2026, paula).getHallOfFame(), "fries").getOverall();

        // Two share place 1, three share place 3, nobody without fries
        assertEquals(List.of("Nik", "Paula", "Lea", "Max", "Otto"), names(fries));
        assertEquals(List.of(1, 1, 3, 3, 3), fries.getPlaces().stream().map(Place::getRank).collect(Collectors.toList()));
        List<List<Place>> steps = fries.getSteps();
        assertEquals(2, steps.size());
        assertEquals(2, steps.get(0).size());
        assertEquals(3, steps.get(1).size());
        assertEquals("🥉", steps.get(1).get(0).getMedal());
    }
}
