package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.Contact;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.ItemList;
import com.nameapp.model.OpeningHours;
import com.nameapp.model.Restaurant;
import com.nameapp.repository.ContactRepository;
import com.nameapp.repository.FoodOrderRepository;
import com.nameapp.repository.ItemListRepository;
import com.nameapp.repository.RestaurantRepository;
import com.nameapp.service.RestaurantService.PlaceGroup;
import com.nameapp.service.RestaurantService.RestaurantException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static com.nameapp.model.FoodOrder.Location.FRANKFURT;
import static com.nameapp.model.FoodOrder.Location.KASSEL;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Restaurants instead of place names typed in by hand, fixing the old orders, and the restaurants' item lists. */
class RestaurantServiceTest {

    private RestaurantService service;
    private final List<Restaurant> restaurants = new ArrayList<>();
    private final List<FoodOrder> orders = new ArrayList<>();
    private final List<ItemList> lists = new ArrayList<>();
    private final Map<Long, Contact> contacts = new HashMap<>();
    private final AtomicLong ids = new AtomicLong(100);

    @BeforeEach
    void setUp() {
        // Repositories that behave like the database, backed by the lists above
        RestaurantRepository restaurantRepo = mock(RestaurantRepository.class);
        when(restaurantRepo.findAll()).thenAnswer(inv -> new ArrayList<>(restaurants));
        when(restaurantRepo.save(any())).thenAnswer(inv -> {
            Restaurant r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(ids.incrementAndGet());
                restaurants.add(r);
            }
            return r;
        });
        doAnswer(inv -> restaurants.remove(inv.<Restaurant>getArgument(0))).when(restaurantRepo).delete(any());
        when(restaurantRepo.findByContact_Id(any())).thenAnswer(inv -> restaurants.stream()
                .filter(r -> r.getContact() != null && r.getContact().getId().equals(inv.getArgument(0)))
                .collect(Collectors.toList()));

        FoodOrderRepository orderRepo = mock(FoodOrderRepository.class);
        when(orderRepo.findAll()).thenAnswer(inv -> new ArrayList<>(orders));
        when(orderRepo.findAllById(any())).thenAnswer(inv -> {
            Collection<Long> wanted = inv.getArgument(0);
            return orders.stream().filter(o -> wanted.contains(o.getId())).collect(Collectors.toList());
        });
        when(orderRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepo.findByRestaurantIsNullOrderByOrderDateDescIdDesc()).thenAnswer(inv -> orders.stream()
                .filter(o -> o.getRestaurant() == null)
                .sorted(Comparator.comparing(FoodOrder::getOrderDate).thenComparing(FoodOrder::getId).reversed())
                .collect(Collectors.toList()));
        when(orderRepo.existsByRestaurant(any())).thenAnswer(inv -> orders.stream()
                .anyMatch(o -> o.getRestaurant() == inv.getArgument(0)));
        when(orderRepo.findByItemListOrderByOrderDateDescIdDesc(any())).thenAnswer(inv -> orders.stream()
                .filter(o -> o.getItemList() == inv.getArgument(0))
                .sorted(Comparator.comparing(FoodOrder::getOrderDate).thenComparing(FoodOrder::getId).reversed())
                .collect(Collectors.toList()));

        ItemListRepository itemListRepo = mock(ItemListRepository.class);
        when(itemListRepo.findAllByOrderByIdDesc()).thenAnswer(inv -> lists.stream()
                .sorted(Comparator.comparing(ItemList::getId).reversed())
                .collect(Collectors.toList()));
        when(itemListRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(itemListRepo.existsByRestaurant(any())).thenAnswer(inv -> lists.stream()
                .anyMatch(l -> l.getRestaurant() == inv.getArgument(0)));

        ContactRepository contactRepo = mock(ContactRepository.class);
        when(contactRepo.save(any())).thenAnswer(inv -> {
            Contact c = inv.getArgument(0);
            if (c.getId() == null) c.setId(ids.incrementAndGet());
            contacts.put(c.getId(), c);
            return c;
        });
        when(contactRepo.findById(any())).thenAnswer(inv -> Optional.ofNullable(contacts.get(inv.<Long>getArgument(0))));

        service = new RestaurantService(restaurantRepo, orderRepo, contactRepo, itemListRepo);
    }

    private Restaurant restaurant(String name, FoodOrder.Location location) {
        Restaurant r = new Restaurant(name, location);
        r.setId(ids.incrementAndGet());
        restaurants.add(r);
        return r;
    }

    /** An order from before restaurants existed: only the place typed in. */
    private FoodOrder oldOrder(String place, FoodOrder.Location location, String date) {
        FoodOrder o = new FoodOrder();
        o.setId(ids.incrementAndGet());
        o.setPlaceName(place);
        o.setLocation(location);
        o.setOrderDate(LocalDate.parse(date));
        AppUser creator = new AppUser();
        creator.setName("Anna");
        o.setCreator(creator);
        orders.add(o);
        return o;
    }

    /** An order at the restaurant, with the list. */
    private FoodOrder order(Restaurant restaurant, ItemList list, String date) {
        FoodOrder o = oldOrder(null, restaurant.getLocation(), date);
        o.setRestaurant(restaurant);
        o.setItemList(list);
        return o;
    }

    private ItemList list(String name, Restaurant restaurant) {
        ItemList l = new ItemList();
        l.setId(ids.incrementAndGet());
        l.setName(name);
        l.setRestaurant(restaurant);
        lists.add(l);
        return l;
    }

    private Contact contact(String name, String address, String... phones) {
        Contact c = new Contact();
        c.setId(ids.incrementAndGet());
        c.setName(name);
        c.setLocation(KASSEL);
        c.setAddress(address);
        c.getPhoneNumbers().addAll(List.of(phones));
        contacts.put(c.getId(), c);
        return c;
    }

    // ── One restaurant per name and location ──────────────────────────────────

    @Test
    void findOrCreateReusesTheRestaurantWhateverTheSpelling() {
        Restaurant palace = service.findOrCreate("  Pizza   Palace ", KASSEL);

        assertEquals("Pizza Palace", palace.getName());
        assertSame(palace, service.findOrCreate("pizza palace", KASSEL));
        assertEquals(1, restaurants.size());
    }

    @Test
    void sameNameAtAnotherLocationIsAnotherRestaurant() {
        Restaurant kassel = service.findOrCreate("Pizza Palace", KASSEL);
        Restaurant frankfurt = service.findOrCreate("Pizza Palace", FRANKFURT);

        assertNotSame(kassel, frankfurt);
        assertEquals(2, restaurants.size());
    }

    @Test
    void refusesEmptyNames() {
        assertThrows(RestaurantException.class, () -> service.findOrCreate("   ", KASSEL));
        assertThrows(RestaurantException.class,
                () -> service.save(new Restaurant(), " ", KASSEL, null, null, null, null, OpeningHours.NONE, null));
        assertTrue(restaurants.isEmpty());
    }

    @Test
    void savingRefusesTheNameOfAnotherRestaurantButNotItsOwn() {
        restaurant("Pizza Palace", KASSEL);
        Restaurant doener = restaurant("Döner Bude", KASSEL);

        RestaurantException e = assertThrows(RestaurantException.class,
                () -> service.save(doener, "PIZZA PALACE", KASSEL, null, null, null, null, OpeningHours.NONE, null));
        assertTrue(e.getMessage().contains("already"), e.getMessage());
        assertEquals("Döner Bude", doener.getName());

        service.save(doener, "döner bude", KASSEL, null, null, null, null, OpeningHours.NONE, null);
        assertEquals("döner bude", doener.getName());
    }

    // ── Address and numbers live in the phone book ────────────────────────────

    @Test
    void detailsEnteredCreateAPhoneBookEntry() {
        Restaurant r = service.save(new Restaurant(), "Pizza Palace", KASSEL, RestaurantService.NEW_CONTACT,
                RestaurantService.NEW_CONTACT, " Hauptstr. 1 ", Arrays.asList("+49 561 1", " ", null), OpeningHours.NONE, null);

        Contact c = r.getContact();
        assertNotNull(c);
        assertEquals("Pizza Palace", c.getName());
        assertEquals(KASSEL, c.getLocation());
        assertEquals("Hauptstr. 1", r.getAddress());
        assertEquals(List.of("+49 561 1"), c.getPhoneNumbers());
    }

    @Test
    void noDetailsNoPhoneBookEntry() {
        Restaurant r = service.save(new Restaurant(), "Pizza Palace", KASSEL, RestaurantService.NEW_CONTACT,
                RestaurantService.NEW_CONTACT, "  ", List.of(""), OpeningHours.NONE, null);

        assertNull(r.getContact());
        assertTrue(contacts.isEmpty());
    }

    @Test
    void linkingAnEntryWritesTheDetailsShownForIt() {
        Contact entry = contact("Pizza Palace (delivery)", "Old street 1", "111");
        String id = String.valueOf(entry.getId());

        Restaurant r = service.save(new Restaurant(), "Pizza Palace", KASSEL, id, id, "New street 2",
                List.of("111", "222"), OpeningHours.NONE, null);

        assertSame(entry, r.getContact());
        assertEquals("New street 2", entry.getAddress());
        assertEquals(List.of("111", "222"), entry.getPhoneNumbers());
        assertEquals("Pizza Palace (delivery)", entry.getName(), "the entry keeps its own name");
    }

    @Test
    void detailsMeantForAnotherEntryAreNotWrittenToTheOneLinked() {
        Contact entry = contact("Pizza Palace", "Hauptstr. 1", "111");
        String id = String.valueOf(entry.getId());

        // Picked the entry, but the fields still show what was typed for a new one (no script)
        Restaurant r = service.save(new Restaurant(), "Pizza Palace", KASSEL, id, RestaurantService.NEW_CONTACT,
                "Somewhere else", List.of("999"), OpeningHours.NONE, null);

        assertSame(entry, r.getContact());
        assertEquals("Hauptstr. 1", entry.getAddress());
        assertEquals(List.of("111"), entry.getPhoneNumbers());
    }

    @Test
    void unlinkingKeepsTheEntryInThePhoneBook() {
        Contact entry = contact("Pizza Palace", "Hauptstr. 1", "111");
        Restaurant r = restaurant("Pizza Palace", KASSEL);
        r.setContact(entry);

        service.save(r, "Pizza Palace", KASSEL, RestaurantService.NO_CONTACT, RestaurantService.NO_CONTACT,
                null, null, OpeningHours.NONE, null);

        assertNull(r.getContact());
        assertTrue(contacts.containsValue(entry));
    }

    // ── Opening hours ─────────────────────────────────────────────────────────

    @Test
    void savesOpeningHoursAndTheirNote() {
        OpeningHours hours = RestaurantService.openingHours(
                List.of("TUESDAY", "TUESDAY", "WEDNESDAY"),
                List.of("17:30", "11:30", "11:30"),
                List.of("22:00", "14:30", "14:30"));

        Restaurant r = service.save(new Restaurant(), "Pizza Palace", KASSEL, null, null, null, null,
                hours, "  Closed on   public holidays ");

        assertEquals("11:30–14:30, 17:30–22:00", r.getOpeningHours().labelOn(DayOfWeek.TUESDAY));
        assertTrue(r.isClosedOn(DayOfWeek.MONDAY));
        assertEquals("Closed on public holidays", r.getOpeningHoursNote());
    }

    @Test
    void clearingTheHoursForgetsThem() {
        Restaurant r = restaurant("Pizza Palace", KASSEL);
        r.setOpeningHours(OpeningHours.parse("MONDAY=11:30-14:30"));
        r.setOpeningHoursNote("Lunch only");

        service.save(r, "Pizza Palace", KASSEL, null, null, null, null, OpeningHours.NONE, " ");

        assertFalse(r.getOpeningHours().isKnown());
        assertFalse(r.isClosedOn(DayOfWeek.MONDAY), "unknown hours don't make it closed");
        assertNull(r.getOpeningHoursNote());
        assertFalse(r.hasOpeningHoursInfo());
    }

    @Test
    void hoursWithOnlyOneTimeAreRefusedWithAMessage() {
        RestaurantException e = assertThrows(RestaurantException.class, () -> RestaurantService.openingHours(
                List.of("FRIDAY"), List.of("11:30"), List.of("")));
        assertTrue(e.getMessage().contains("Friday"), e.getMessage());
    }

    @Test
    void deletingAPhoneBookEntryUnlinksItsRestaurants() {
        Contact entry = contact("Pizza Palace", "Hauptstr. 1", "111");
        Restaurant r = restaurant("Pizza Palace", KASSEL);
        r.setContact(entry);

        service.unlinkContact(entry.getId());

        assertNull(r.getContact());
    }

    @Test
    void restaurantsWithOrdersCantBeDeleted() {
        Restaurant used = restaurant("Pizza Palace", KASSEL);
        Restaurant unused = restaurant("Sushi Bar", KASSEL);
        oldOrder("Pizza Palace", KASSEL, "2025-03-03").setRestaurant(used);

        assertThrows(RestaurantException.class, () -> service.delete(used));
        service.delete(unused);

        assertEquals(List.of(used), restaurants);
    }

    @Test
    void restaurantsWithItemListsCantBeDeleted() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        list("Pizza", palace);

        RestaurantException e = assertThrows(RestaurantException.class, () -> service.delete(palace));
        assertTrue(e.getMessage().contains("item lists"), e.getMessage());
        assertEquals(List.of(palace), restaurants);
    }

    // ── Item lists ────────────────────────────────────────────────────────────

    @Test
    void listsAreGroupedByRestaurantNewestFirstWithoutTheUnassignedOnes() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        Restaurant sushi = restaurant("Sushi Bar", KASSEL);
        ItemList oldPrices = list("Pizza", palace);
        ItemList sushiList = list("Sushi", sushi);
        ItemList newPrices = list("Pizza 2027", palace);
        list("Somewhere", null);

        Map<Long, List<ItemList>> byRestaurant = service.getItemListsByRestaurant();

        assertEquals(List.of(newPrices, oldPrices), byRestaurant.get(palace.getId()));
        assertEquals(List.of(sushiList), byRestaurant.get(sushi.getId()));
        assertEquals(2, byRestaurant.size());
    }

    @Test
    void aListMovesAlongWhenAllItsOrdersMovedToAnotherRestaurant() {
        Restaurant wrong = restaurant("Pizza Palast", KASSEL);
        Restaurant right = restaurant("Pizza Palace", KASSEL);
        ItemList pizza = list("Pizza", wrong);
        FoodOrder first = order(wrong, pizza, "2026-11-02");
        FoodOrder second = order(wrong, pizza, "2026-11-09");

        RestaurantService.Assigned one = service.assign(List.of(first.getId()), right, false);
        assertEquals(List.of(), one.movedLists(), "the second order still uses it at the old restaurant");
        assertSame(wrong, pizza.getRestaurant());

        RestaurantService.Assigned both = service.assign(List.of(second.getId()), right, false);
        assertEquals(List.of(pizza), both.movedLists());
        assertSame(right, pizza.getRestaurant());
        assertFalse(first.isListOfOtherRestaurant());
    }

    @Test
    void aListOtherOrdersStillUseStaysWhereItIs() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        Restaurant sushi = restaurant("Sushi Bar", KASSEL);
        ItemList pizza = list("Pizza", palace);
        order(palace, pizza, "2026-11-02");
        FoodOrder moved = order(palace, pizza, "2026-11-09");
        moved.setRestaurant(sushi);   // as the order's edit form does

        assertFalse(service.moveListAlong(pizza));
        assertSame(palace, pizza.getRestaurant());
        assertTrue(moved.isListOfOtherRestaurant());
    }

    @Test
    void aListUsedOnlyByOneOrderFollowsIt() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        Restaurant sushi = restaurant("Sushi Bar", KASSEL);
        ItemList list = list("Sushi", palace);   // made with an order at the wrong restaurant
        order(palace, list, "2026-11-02").setRestaurant(sushi);

        assertTrue(service.moveListAlong(list));
        assertSame(sushi, list.getRestaurant());
        assertFalse(service.moveListAlong(list), "already there");
    }

    @Test
    void listsWithoutRestaurantAreLeftToBeAssignedByHand() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        ItemList list = list("Pizza", null);
        order(palace, list, "2026-11-02");

        assertFalse(service.moveListAlong(list));
        assertNull(list.getRestaurant());
        assertEquals(List.of(), service.assign(List.of(orders.get(0).getId()), restaurant("Other", KASSEL), false).movedLists());
        assertNull(list.getRestaurant());
    }

    @Test
    void aListWithoutRestaurantIsSuggestedTheOneItsOrdersWereAt() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        Restaurant sushi = restaurant("Sushi Bar", KASSEL);
        ItemList pizza = list("Pizza", null);
        order(palace, pizza, "2026-11-02");
        order(palace, pizza, "2026-11-09");
        oldOrder("Pizza Palace", KASSEL, "2025-03-03").setItemList(pizza);

        assertSame(palace, service.suggestFor(pizza).orElseThrow());

        ItemList mixed = list("Mixed", null);
        order(palace, mixed, "2026-11-03");
        order(sushi, mixed, "2026-11-04");
        assertTrue(service.suggestFor(mixed).isEmpty(), "two restaurants: unclear");

        assertTrue(service.suggestFor(list("Never used", null)).isEmpty());
    }

    @Test
    void aListOnlyOldOrdersUsedIsSuggestedTheRestaurantTheirPlaceStandsFor() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        ItemList pizza = list("Pizza", null);
        oldOrder("pizza palace", KASSEL, "2025-03-03").setItemList(pizza);
        oldOrder("PizzaPalace", KASSEL, "2025-04-07").setItemList(pizza);

        assertSame(palace, service.suggestFor(pizza).orElseThrow());

        oldOrder("Sushi", KASSEL, "2025-05-12").setItemList(pizza);
        assertSame(palace, service.suggestFor(pizza).orElseThrow(), "a place without restaurant doesn't count");
    }

    // ── Fixing the old orders ─────────────────────────────────────────────────

    @Test
    void oldOrdersAreGroupedAcrossSpellings() {
        oldOrder("Pizza Palace", KASSEL, "2025-03-03");
        oldOrder("pizza  palace", KASSEL, "2025-04-07");
        oldOrder("Pizza-Palace", KASSEL, "2025-05-12");
        oldOrder("Pizza Palace", FRANKFURT, "2025-06-02");
        oldOrder("Döner Bude", FRANKFURT, "2025-06-20");
        oldOrder("Doener Bude", FRANKFURT, "2025-07-01");
        oldOrder("Weihnachtsessen Pizza Palace", KASSEL, "2025-12-18");

        List<PlaceGroup> groups = service.getOrdersWithoutRestaurant();

        assertEquals(List.of("Pizza Palace", "Doener Bude", "Weihnachtsessen Pizza Palace"),
                groups.stream().map(PlaceGroup::getLabel).collect(Collectors.toList()), "biggest first");
        PlaceGroup palace = groups.get(0);
        assertEquals(4, palace.getOrders().size());
        assertEquals("Pizza Palace", palace.getSpellings().get(0), "most used spelling first");
        assertEquals(2, palace.getSpellingCount("Pizza Palace"));
        assertEquals(KASSEL, palace.getLocation(), "where most of them were");
        assertEquals(2, groups.get(1).getOrders().size());
    }

    @Test
    void aRestaurantWithAMatchingNameIsSuggestedPreferablyAtTheGroupsLocation() {
        restaurant("Pizza Palace", FRANKFURT);
        Restaurant kassel = restaurant("Pizza Palace", KASSEL);
        oldOrder("PizzaPalace", KASSEL, "2025-03-03");
        oldOrder("Sushi", KASSEL, "2025-03-04");

        List<PlaceGroup> groups = service.getOrdersWithoutRestaurant();
        PlaceGroup palace = groups.stream().filter(g -> g.getLabel().equals("PizzaPalace")).findFirst().orElseThrow();

        assertSame(kassel, palace.getSuggestion());
        assertNull(groups.stream().filter(g -> g.getLabel().equals("Sushi")).findFirst().orElseThrow().getSuggestion());
        assertSame(kassel, service.suggestFor(palace.getOrders().get(0)).orElseThrow());
    }

    @Test
    void assigningDropsTheOldTextUnlessItShouldBeKeptAsName() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        FoodOrder plain = oldOrder("pizza palace", KASSEL, "2025-03-03");
        FoodOrder christmas = oldOrder("Christmas at Pizza Palace", KASSEL, "2025-12-18");

        assertEquals(1, service.assign(List.of(plain.getId()), palace, false).orders());
        assertEquals(1, service.assign(List.of(christmas.getId()), palace, true).orders());

        assertSame(palace, plain.getRestaurant());
        assertNull(plain.getPlaceName());
        assertEquals("Pizza Palace", plain.getTitle());
        assertEquals("Christmas at Pizza Palace", christmas.getOrderName());
        assertEquals("Pizza Palace · Christmas at Pizza Palace", christmas.getTitle());
        assertTrue(service.getOrdersWithoutRestaurant().isEmpty());
    }

    @Test
    void keepingTextThatOnlyRepeatsTheRestaurantLeavesNoName() {
        Restaurant palace = restaurant("Pizza Palace", KASSEL);
        FoodOrder order = oldOrder(" PIZZA  palace ", KASSEL, "2025-03-03");

        service.assign(List.of(order.getId()), palace, true);

        assertNull(order.getOrderName());
    }

    @Test
    void movingAnOrderKeepsItsName() {
        Restaurant wrong = restaurant("Pizza Palast", KASSEL);
        Restaurant right = restaurant("Pizza Palace", KASSEL);
        FoodOrder order = oldOrder("Christmas order", KASSEL, "2025-12-18");
        service.assign(List.of(order.getId()), wrong, true);

        assertEquals(1, service.assign(List.of(order.getId()), right, false).orders());
        assertEquals(0, service.assign(List.of(order.getId()), right, false).orders(), "already there");

        assertSame(right, order.getRestaurant());
        assertEquals("Christmas order", order.getOrderName());
    }

    @Test
    void groupKeyIgnoresCaseSpacesDashesUmlautsAndAccents() {
        assertEquals(RestaurantService.groupKey("Pizza Palace"), RestaurantService.groupKey("pizza-PALACE "));
        assertEquals(RestaurantService.groupKey("Döner Bude"), RestaurantService.groupKey("Doener Bude"));
        assertEquals(RestaurantService.groupKey("Café Größe"), RestaurantService.groupKey("Cafe Groesse"));
        assertNotEquals(RestaurantService.groupKey("Pizza Palace"), RestaurantService.groupKey("Pizza Palast"));
    }
}
