package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.ItemOption;
import com.nameapp.model.Restaurant;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.*;
import com.nameapp.service.LeaderboardService.Entry;
import com.nameapp.service.LeaderboardService.Filter;
import com.nameapp.service.LeaderboardService.Leaderboard;
import com.nameapp.service.LeaderboardService.Metric;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** The hidden leaderboard: filters from the link, what counts, ranking and the start of the data. */
class LeaderboardServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    private FoodOrderRepository orderRepo;
    private LeaderboardService service;
    private final List<FoodOrder> orders = new ArrayList<>();
    private long nextId = 100;

    private AppUser paula;
    private AppUser nik;
    private AppUser lea;

    @BeforeEach
    void setUp() {
        orderRepo = mock(FoodOrderRepository.class);
        // Like the database: only orders from..to, both days included, oldest first
        when(orderRepo.findByOrderDateBetweenAndStatusInOrderByOrderDateAscIdAsc(any(), any(), any()))
                .thenAnswer(inv -> {
                    LocalDate from = inv.getArgument(0);
                    LocalDate to = inv.getArgument(1);
                    return orders.stream()
                            .filter(o -> !o.getOrderDate().isBefore(from) && !o.getOrderDate().isAfter(to))
                            .filter(o -> o.getStatus() == FoodOrder.OrderStatus.CLOSED
                                    || o.getStatus() == FoodOrder.OrderStatus.ARCHIVED)
                            .collect(Collectors.toList());
                });
        UserOrderSelectionRepository selectionRepo = mock(UserOrderSelectionRepository.class);
        when(selectionRepo.findByOrder(any())).thenAnswer(inv -> ((FoodOrder) inv.getArgument(0)).getSelections());
        OrderService orderService = new OrderService(orderRepo, mock(ItemListRepository.class),
                mock(ItemRepository.class), selectionRepo,
                mock(SelectionItemRepository.class), mock(PaymentEventRepository.class));
        Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.of("Europe/Berlin")).toInstant(), ZoneId.of("Europe/Berlin"));
        service = new LeaderboardService(orderRepo, orderService, clock);

        paula = user(1L, "Paula");
        nik = user(2L, "Nik");
        lea = user(3L, "Lea");
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser(name);
        user.setId(id);
        return user;
    }

    private FoodOrder order(LocalDate date, String restaurant, FoodOrder.Location location) {
        FoodOrder order = new FoodOrder();
        order.setId(nextId++);
        order.setOrderDate(date);
        Restaurant r = new Restaurant(restaurant, location);
        order.setRestaurant(r);
        order.setLocation(location);
        order.setCreator(paula);
        order.setStatus(FoodOrder.OrderStatus.CLOSED);
        orders.add(order);
        return order;
    }

    private static UserOrderSelection eats(FoodOrder order, AppUser user, String dish, String price, int quantity,
                                           String... options) {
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
        for (String o : options) {
            ItemOption option = new ItemOption();
            option.setName(o);
            option.setPrice(BigDecimal.ZERO);
            si.getOptions().add(option);
        }
        sel.getItems().add(si);
        return sel;
    }

    private Filter filter(String from, String to, String location, List<String> restaurants, List<String> dishes,
                          List<String> groups, String sort, String dir) {
        return Filter.parse(from, to, location, restaurants, dishes, groups, sort, dir, TODAY);
    }

    private Leaderboard build(Filter filter) {
        return service.build(filter, paula.getId());
    }

    private static List<String> names(Leaderboard board) {
        return board.getEntries().stream().map(Entry::getName).collect(Collectors.toList());
    }

    // ── The filter from the link ──────────────────────────────────────────────

    @Test
    void withoutParametersItIsTheRunningYearWithoutFilters() {
        Filter f = Filter.defaults(TODAY);

        assertEquals(LocalDate.of(2026, 1, 1), f.getFrom());
        assertEquals(LocalDate.of(2026, 12, 31), f.getTo());
        assertNull(f.getLocation());
        assertTrue(f.getRestaurants().isEmpty());
        assertFalse(f.isDishFilter());
        assertFalse(f.isAnyFilter());
        assertTrue(f.isDefaultPeriod());
        assertEquals(Metric.SPENT, f.getSort());
        assertFalse(f.isAscending());
        // The period is always in the link, so it shows the same days later on
        assertEquals("from=2026-01-01&to=2026-12-31", f.getQuery());
    }

    @Test
    void theLinkHoldsEveryFilterAndReadsBackTheSame() {
        Filter f = filter("2026-03-01", "2026-06-30", "Kassel", List.of("Rosmarin Grill", "Pizza Palace"),
                List.of("Pommes rot-weiß"), List.of("broiler"), "orders", "asc");

        String query = f.getQuery();
        assertEquals("from=2026-03-01&to=2026-06-30&location=kassel&restaurant=Rosmarin+Grill"
                + "&restaurant=Pizza+Palace&group=broiler&dish=Pommes+rot-wei%C3%9F&sort=orders&dir=asc", query);

        Filter back = filter("2026-03-01", "2026-06-30", "kassel", List.of("Rosmarin Grill", "Pizza Palace"),
                List.of("Pommes rot-weiß"), List.of("broiler"), "orders", "asc");
        assertEquals(query, back.getQuery());
    }

    @Test
    void invalidValuesFallBackAndSwappedDatesAreTurnedAround() {
        Filter f = filter("31.12.2026", "1.3.2026", "Berlin", List.of(" ", "Pizza  Palace", "pizza palace"),
                null, List.of("pizza"), "nonsense", null);

        assertEquals(LocalDate.of(2026, 3, 1), f.getFrom());
        assertEquals(LocalDate.of(2026, 12, 31), f.getTo());
        assertTrue(f.isDatesSwapped());
        assertNull(f.getLocation());
        assertEquals(List.of("Pizza Palace"), f.getRestaurants());
        assertTrue(f.getGroups().isEmpty());
        assertEquals(Metric.SPENT, f.getSort());

        Filter broken = filter("yesterday", "", null, null, null, null, null, null);
        assertTrue(broken.isDefaultPeriod());
    }

    @Test
    void aDishFilterRanksByDishesAndHasNoTip() {
        Filter dishes = filter(null, null, null, null, null, List.of("fries"), null, null);
        assertEquals(Metric.DISHES, dishes.getSort());
        assertFalse(dishes.getQuery().contains("sort="));

        Filter tip = filter(null, null, null, null, List.of("Pommes"), null, "tip", null);
        assertEquals(Metric.DISHES, tip.getSort());
        assertFalse(Metric.TIP.isAvailable(tip));

        Filter money = filter(null, null, null, null, List.of("Pommes"), null, "spent", null);
        assertEquals(Metric.SPENT, money.getSort());
        assertTrue(money.getQuery().endsWith("&sort=spent"));
    }

    @Test
    void linksOnThePageChangeOneThingAndKeepTheRest() {
        Filter f = filter("2026-01-01", "2026-12-31", "frankfurt", List.of("Rosmarin Grill"), List.of("Pommes"),
                List.of("broiler"), null, null);

        assertEquals("from=2026-01-01&to=2026-12-31&restaurant=Rosmarin+Grill&group=broiler&dish=Pommes",
                f.withoutLocation().getQuery());
        assertEquals("from=2026-01-01&to=2026-12-31&location=frankfurt&group=broiler&dish=Pommes",
                f.withoutRestaurant("rosmarin grill").getQuery());
        assertEquals("from=2026-01-01&to=2026-12-31&location=frankfurt&restaurant=Rosmarin+Grill&dish=Pommes",
                f.withoutGroup(DishGroup.BROILER).getQuery());
        assertEquals("from=2025-01-01&to=2025-12-31&location=frankfurt&restaurant=Rosmarin+Grill&group=broiler&dish=Pommes",
                f.withPeriod(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31)).getQuery());

        // A column header ranks by it, most first; a second click turns it round
        Filter byOrders = f.sortedBy(Metric.ORDERS);
        assertTrue(byOrders.getQuery().endsWith("&sort=orders"));
        assertTrue(byOrders.sortedBy(Metric.ORDERS).getQuery().endsWith("&sort=orders&dir=asc"));
        assertTrue(f.sortedBy(Metric.DISHES).getQuery().endsWith("&dir=asc"));
    }

    @Test
    void removingTheLastDishGoesBackToRankingByMoney() {
        Filter f = filter(null, null, null, null, List.of("Pommes"), null, null, null);
        assertEquals(Metric.DISHES, f.getSort());

        Filter without = f.withoutDish("Pommes");
        assertFalse(without.isDishFilter());
        assertEquals(Metric.SPENT, without.getSort());
    }

    // ── What counts ───────────────────────────────────────────────────────────

    @Test
    void moneySpentIsTheOwnDishesPlusTheTipShare() {
        FoodOrder grill = order(LocalDate.of(2026, 3, 6), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(grill, paula, "1/2 Hähnchen", "6.50", 1);
        eats(grill, nik, "1/2 Hähnchen", "6.50", 2);
        grill.setTipAmount(new BigDecimal("2.00"));
        FoodOrder pizza = order(LocalDate.of(2026, 5, 8), "Pizza Palace", FoodOrder.Location.FRANKFURT);
        eats(pizza, lea, "Pizza Margherita", "9.00", 1);
        eats(pizza, paula, "Pizza Salami", "10.00", 1);

        Leaderboard board = build(Filter.defaults(TODAY));

        assertEquals(List.of("Paula", "Nik", "Lea"), names(board));
        Entry paulaRow = board.getEntries().get(0);
        assertEquals(1, paulaRow.getRank());
        assertEquals(new BigDecimal("17.50"), paulaRow.getSpent());
        assertEquals(2, paulaRow.getOrders());
        assertEquals(new BigDecimal("8.75"), paulaRow.getAverage());
        assertEquals(new BigDecimal("1.00"), paulaRow.getTip());
        assertTrue(paulaRow.isMe());
        assertEquals(new BigDecimal("14.00"), board.getEntries().get(1).getSpent());
        assertEquals(2, board.getOrderCount());
        assertEquals(3, board.getPeopleCount());
        assertEquals(5, board.getDishCount());
        assertEquals(100.0, paulaRow.getBarPercent());
    }

    @Test
    void equalValuesShareAPlace() {
        FoodOrder o = order(LocalDate.of(2026, 3, 6), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(o, paula, "Pommes", "3.00", 1);
        eats(o, nik, "Pommes", "3.00", 1);
        eats(o, lea, "Pommes", "2.00", 1);

        Leaderboard board = build(Filter.defaults(TODAY));

        assertEquals(List.of("Nik", "Paula", "Lea"), names(board));
        assertEquals(List.of(1, 1, 3), board.getEntries().stream().map(Entry::getRank).collect(Collectors.toList()));
    }

    @Test
    void fewestFirstTurnsTheRankingRound() {
        FoodOrder o = order(LocalDate.of(2026, 3, 6), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(o, paula, "Pommes", "3.00", 3);
        eats(o, nik, "Pommes", "3.00", 1);

        Leaderboard board = build(filter(null, null, null, null, null, null, "dishes", "asc"));

        assertEquals(List.of("Nik", "Paula"), names(board));
        assertEquals(1, board.getEntries().get(0).getRank());
    }

    @Test
    void theBroilerFilterCountsOnlyBroilersWithoutTip() {
        FoodOrder grill = order(LocalDate.of(2026, 3, 6), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(grill, paula, "1/2 Hähnchen", "6.50", 1);
        eats(grill, paula, "Pommes", "3.00", 1);
        eats(grill, nik, "Hähnchen", "6.00", 1, "ganz");
        eats(grill, nik, "Grillhähnchen", "6.50", 2);
        eats(grill, lea, "Pommes", "3.00", 2);
        grill.setTipAmount(new BigDecimal("3.00"));

        Leaderboard board = build(filter(null, null, null, null, null, List.of("broiler"), null, null));

        assertEquals(Metric.DISHES, board.getFilter().getSort());
        assertEquals(List.of("Nik", "Paula"), names(board));
        Entry nikRow = board.getEntries().get(0);
        assertEquals(3, nikRow.getDishes());
        assertEquals(new BigDecimal("19.00"), nikRow.getSpent());
        assertEquals(BigDecimal.ZERO, nikRow.getTip());
        assertEquals("Grillhähnchen", nikRow.getFavouriteDish());
        assertEquals(new BigDecimal("6.50"), board.getEntries().get(1).getSpent());
        // Every counted line, each marked as broiler
        assertEquals(3, board.getLines().size());
        assertTrue(board.getLines().stream().allMatch(LeaderboardService.Line::isBroiler));
        assertEquals(2, board.getParticipations().size());
    }

    @Test
    void dishesByNameCountAcrossRestaurantsAndSpellings() {
        FoodOrder a = order(LocalDate.of(2026, 3, 6), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(a, paula, "Pommes", "3.00", 1);
        FoodOrder b = order(LocalDate.of(2026, 4, 6), "Imbiss Eck", FoodOrder.Location.KASSEL);
        eats(b, paula, "pommes ", "2.50", 2);
        eats(b, nik, "Currywurst", "4.00", 1);

        Leaderboard board = build(filter(null, null, null, null, List.of("POMMES"), null, null, null));

        assertEquals(List.of("Paula"), names(board));
        assertEquals(3, board.getEntries().get(0).getDishes());
        LeaderboardService.Option pommes = board.getDishOptions().stream()
                .filter(o -> o.getName().equalsIgnoreCase("pommes")).findFirst().orElseThrow();
        assertEquals(3, pommes.getCount());
        assertTrue(pommes.isSelected());
        assertEquals("Imbiss Eck, Rosmarin Grill", pommes.getDetail());
    }

    @Test
    void locationAndRestaurantNarrowItDown() {
        FoodOrder kassel = order(LocalDate.of(2026, 3, 6), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(kassel, paula, "Pommes", "3.00", 1);
        FoodOrder frankfurt = order(LocalDate.of(2026, 3, 7), "Pizza Palace", FoodOrder.Location.FRANKFURT);
        eats(frankfurt, nik, "Pizza", "9.00", 1);
        FoodOrder nowhere = order(LocalDate.of(2026, 3, 8), "Pizza Palace", null);
        eats(nowhere, lea, "Pizza", "9.00", 1);

        assertEquals(List.of("Nik"), names(build(filter(null, null, "frankfurt", null, null, null, null, null))));
        assertEquals(List.of("Lea", "Nik"), names(build(filter(null, null, null, List.of("pizza palace"), null, null, null, null))));
        // Orders without location count only under all locations
        assertEquals(3, build(Filter.defaults(TODAY)).getPeopleCount());

        Leaderboard frankfurtOnly = build(filter(null, null, "frankfurt", List.of("Rosmarin Grill"), null, null, null, null));
        assertTrue(frankfurtOnly.isEmpty());
        // The restaurant picked still shows in the list, with nothing in it
        LeaderboardService.Option grill = frankfurtOnly.getRestaurantOptions().stream()
                .filter(o -> o.getName().equals("Rosmarin Grill")).findFirst().orElseThrow();
        assertEquals(0, grill.getCount());
        assertTrue(grill.isSelected());
    }

    @Test
    void costSplitsCountWithTheirShareButHaveNoDishes() {
        FoodOrder split = order(LocalDate.of(2026, 3, 6), "Bakery", FoodOrder.Location.KASSEL);
        split.setOrderType(FoodOrder.OrderType.SPLIT);
        split.setSplitTotal(new BigDecimal("10.00"));
        for (AppUser u : List.of(paula, nik)) {
            UserOrderSelection sel = new UserOrderSelection();
            sel.setOrder(split);
            sel.setUser(u);
            split.getSelections().add(sel);
        }

        Leaderboard all = build(Filter.defaults(TODAY));
        assertEquals(new BigDecimal("5.00"), all.getEntries().get(0).getSpent());
        assertEquals(new BigDecimal("5.00"), all.getParticipations().get(0).getCostShare());
        assertEquals(0, all.getEntries().get(0).getDishes());

        assertTrue(build(filter(null, null, null, null, null, List.of("fries"), null, null)).isEmpty());
    }

    @Test
    void onlyClosedAndArchivedOrdersCount() {
        FoodOrder open = order(LocalDate.of(2026, 3, 6), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        open.setStatus(FoodOrder.OrderStatus.ORDERED);
        eats(open, paula, "Pommes", "3.00", 1);
        FoodOrder archived = order(LocalDate.of(2026, 3, 7), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        archived.setStatus(FoodOrder.OrderStatus.ARCHIVED);
        eats(archived, nik, "Pommes", "3.00", 1);

        assertEquals(List.of("Nik"), names(build(Filter.defaults(TODAY))));
    }

    // ── The period ────────────────────────────────────────────────────────────

    @Test
    void theEndDateIsIncluded() {
        FoodOrder first = order(LocalDate.of(2026, 3, 1), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(first, paula, "Pommes", "3.00", 1);
        FoodOrder last = order(LocalDate.of(2026, 3, 31), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(last, nik, "Pommes", "3.00", 1);
        FoodOrder after = order(LocalDate.of(2026, 4, 1), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(after, lea, "Pommes", "3.00", 1);

        Leaderboard board = build(filter("2026-03-01", "2026-03-31", null, null, null, null, null, null));

        assertEquals(List.of("Nik", "Paula"), names(board));
        verify(orderRepo).findByOrderDateBetweenAndStatusInOrderByOrderDateAscIdAsc(
                eq(LocalDate.of(2026, 3, 1)), eq(LocalDate.of(2026, 3, 31)), any());
    }

    @Test
    void itSaysWhenTheDataStartsLaterThanThePeriod() {
        FoodOrder march = order(LocalDate.of(2026, 3, 3), "Rosmarin Grill", FoodOrder.Location.KASSEL);
        eats(march, paula, "Pommes", "3.00", 1);
        FoodOrder may = order(LocalDate.of(2026, 5, 8), "Pizza Palace", FoodOrder.Location.FRANKFURT);
        eats(may, nik, "1/2 Hähnchen", "6.50", 1);

        Leaderboard all = build(Filter.defaults(TODAY));
        assertTrue(all.isStartsLater());
        assertEquals(LocalDate.of(2026, 3, 3), all.getFirstOrderDate());
        assertEquals(LocalDate.of(2026, 5, 8), all.getLastOrderDate());

        // With the broiler filter the first order that counts is in May
        Leaderboard broilers = build(filter(null, null, null, null, null, List.of("broiler"), null, null));
        assertEquals(LocalDate.of(2026, 5, 8), broilers.getFirstOrderDate());

        Leaderboard fromMarch = build(filter("2026-03-03", "2026-12-31", null, null, null, null, null, null));
        assertFalse(fromMarch.isStartsLater());

        Leaderboard nothing = build(filter("2025-01-01", "2025-12-31", null, null, null, null, null, null));
        assertTrue(nothing.isEmpty());
        assertFalse(nothing.isStartsLater());
        assertNull(nothing.getFirstOrderDate());
    }
}
