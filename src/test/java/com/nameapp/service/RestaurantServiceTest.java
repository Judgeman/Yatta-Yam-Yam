package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.Contact;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Restaurant;
import com.nameapp.repository.ContactRepository;
import com.nameapp.repository.FoodOrderRepository;
import com.nameapp.repository.RestaurantRepository;
import com.nameapp.service.RestaurantService.PlaceGroup;
import com.nameapp.service.RestaurantService.RestaurantException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static com.nameapp.model.FoodOrder.Location.FRANKFURT;
import static com.nameapp.model.FoodOrder.Location.KASSEL;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Restaurants instead of place names typed in by hand, and fixing the old orders. */
class RestaurantServiceTest {

    private RestaurantService service;
    private final List<Restaurant> restaurants = new ArrayList<>();
    private final List<FoodOrder> orders = new ArrayList<>();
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

        ContactRepository contactRepo = mock(ContactRepository.class);
        when(contactRepo.save(any())).thenAnswer(inv -> {
            Contact c = inv.getArgument(0);
            if (c.getId() == null) c.setId(ids.incrementAndGet());
            contacts.put(c.getId(), c);
            return c;
        });
        when(contactRepo.findById(any())).thenAnswer(inv -> Optional.ofNullable(contacts.get(inv.<Long>getArgument(0))));

        service = new RestaurantService(restaurantRepo, orderRepo, contactRepo);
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
                () -> service.save(new Restaurant(), " ", KASSEL, null, null, null, null));
        assertTrue(restaurants.isEmpty());
    }

    @Test
    void savingRefusesTheNameOfAnotherRestaurantButNotItsOwn() {
        restaurant("Pizza Palace", KASSEL);
        Restaurant doener = restaurant("Döner Bude", KASSEL);

        RestaurantException e = assertThrows(RestaurantException.class,
                () -> service.save(doener, "PIZZA PALACE", KASSEL, null, null, null, null));
        assertTrue(e.getMessage().contains("already"), e.getMessage());
        assertEquals("Döner Bude", doener.getName());

        service.save(doener, "döner bude", KASSEL, null, null, null, null);
        assertEquals("döner bude", doener.getName());
    }

    // ── Address and numbers live in the phone book ────────────────────────────

    @Test
    void detailsEnteredCreateAPhoneBookEntry() {
        Restaurant r = service.save(new Restaurant(), "Pizza Palace", KASSEL, RestaurantService.NEW_CONTACT,
                RestaurantService.NEW_CONTACT, " Hauptstr. 1 ", Arrays.asList("+49 561 1", " ", null));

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
                RestaurantService.NEW_CONTACT, "  ", List.of(""));

        assertNull(r.getContact());
        assertTrue(contacts.isEmpty());
    }

    @Test
    void linkingAnEntryWritesTheDetailsShownForIt() {
        Contact entry = contact("Pizza Palace (delivery)", "Old street 1", "111");
        String id = String.valueOf(entry.getId());

        Restaurant r = service.save(new Restaurant(), "Pizza Palace", KASSEL, id, id, "New street 2",
                List.of("111", "222"));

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
                "Somewhere else", List.of("999"));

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
                null, null);

        assertNull(r.getContact());
        assertTrue(contacts.containsValue(entry));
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

        assertEquals(1, service.assign(List.of(plain.getId()), palace, false));
        assertEquals(1, service.assign(List.of(christmas.getId()), palace, true));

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

        assertEquals(1, service.assign(List.of(order.getId()), right, false));
        assertEquals(0, service.assign(List.of(order.getId()), right, false), "already there");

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
