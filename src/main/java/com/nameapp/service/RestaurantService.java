package com.nameapp.service;

import com.nameapp.model.Contact;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.ItemList;
import com.nameapp.model.OpeningHours;
import com.nameapp.model.Restaurant;
import com.nameapp.repository.ContactRepository;
import com.nameapp.repository.FoodOrderRepository;
import com.nameapp.repository.ItemListRepository;
import com.nameapp.repository.RestaurantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Restaurants: where orders are placed. One restaurant per name and location, so
 * "Pizza Palace" and "pizza  palace" can't become two. Address and phone numbers
 * live in the linked phone book entry (Contact). Item lists belong to a restaurant,
 * which can have several (e.g. a new one after a price change).
 *
 * Orders from before restaurants existed have none and keep the place typed in by
 * hand until someone assigns a restaurant on the hidden page /restaurants/assign.
 * Lists from before lists had a restaurant get theirs on /orders/itemlists.
 */
@Service
@Transactional
public class RestaurantService {

    /** Form value of the phone book choice: create an entry from the details entered. */
    public static final String NEW_CONTACT = "new";
    /** Form value of the phone book choice: no entry (an existing one stays in the phone book). */
    public static final String NO_CONTACT = "none";

    private final RestaurantRepository restaurantRepo;
    private final FoodOrderRepository orderRepo;
    private final ContactRepository contactRepo;
    private final ItemListRepository itemListRepo;

    public RestaurantService(RestaurantRepository restaurantRepo, FoodOrderRepository orderRepo,
                             ContactRepository contactRepo, ItemListRepository itemListRepo) {
        this.restaurantRepo = restaurantRepo;
        this.orderRepo = orderRepo;
        this.contactRepo = contactRepo;
        this.itemListRepo = itemListRepo;
    }

    /** A restaurant that can't be saved like this; the message is shown to the user. */
    public static class RestaurantException extends RuntimeException {
        public RestaurantException(String message) {
            super(message);
        }
    }

    // ── Reading ───────────────────────────────────────────────────────────────

    /** All restaurants by name (case ignored). */
    public List<Restaurant> getAll() {
        List<Restaurant> all = new ArrayList<>(restaurantRepo.findAll());
        all.sort(BY_NAME);
        return all;
    }

    static final Comparator<Restaurant> BY_NAME = Comparator
            .comparing((Restaurant r) -> Restaurant.normalize(r.getName()))
            .thenComparing(r -> r.getLocation() != null ? r.getLocation().ordinal() : Integer.MAX_VALUE);

    /** All restaurants by location (Kassel, Frankfurt, then those without one), each by name. */
    public Map<String, List<Restaurant>> getAllByLocation() {
        Map<String, List<Restaurant>> groups = new LinkedHashMap<>();
        for (FoodOrder.Location location : FoodOrder.Location.values()) {
            groups.put(Restaurant.locationName(location), new ArrayList<>());
        }
        for (Restaurant r : getAll()) {
            groups.computeIfAbsent(r.getLocationName() != null ? r.getLocationName() : "Other", k -> new ArrayList<>())
                    .add(r);
        }
        groups.values().removeIf(List::isEmpty);
        return groups;
    }

    public Optional<Restaurant> find(Long id) {
        return id == null ? Optional.empty() : restaurantRepo.findById(id);
    }

    /** The restaurant with this name at this location, case and spaces ignored. */
    public Optional<Restaurant> findByName(String name, FoodOrder.Location location) {
        String key = Restaurant.normalize(name);
        return restaurantRepo.findAll().stream()
                .filter(r -> r.getLocation() == location && Restaurant.normalize(r.getName()).equals(key))
                .findFirst();
    }

    /**
     * For an order without restaurant: the restaurant its place text stands for, if one
     * is called (nearly) the same, preferably at the order's location.
     */
    public Optional<Restaurant> suggestFor(FoodOrder order) {
        if (order.getPlaceName() == null || order.getPlaceName().isBlank()) return Optional.empty();
        String key = groupKey(order.getPlaceName().trim());
        List<Restaurant> matches = getAll().stream()
                .filter(r -> groupKey(r.getName()).equals(key))
                .collect(Collectors.toList());
        return matches.stream().filter(r -> r.getLocation() == order.getLocation()).findFirst()
                .or(() -> matches.stream().findFirst());
    }

    /** Number of orders per restaurant id; restaurants without orders are missing. */
    public Map<Long, Long> getOrderCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : orderRepo.countOrdersPerRestaurant()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    /** Restaurants per phone book entry id, for the badges in the phone book. */
    public Map<Long, List<Restaurant>> getByContact() {
        return getAll().stream()
                .filter(r -> r.getContact() != null)
                .collect(Collectors.groupingBy(r -> r.getContact().getId(), LinkedHashMap::new, Collectors.toList()));
    }

    // ── Creating and changing ─────────────────────────────────────────────────

    /**
     * The restaurant with this name at this location, created if there is none yet.
     * Used where a restaurant is named on the fly: the order form and the hidden page.
     */
    public Restaurant findOrCreate(String name, FoodOrder.Location location) {
        String clean = Restaurant.clean(name);
        if (clean.isEmpty()) throw new RestaurantException("Enter the restaurant's name.");
        return findByName(clean, location)
                .orElseGet(() -> restaurantRepo.save(new Restaurant(clean, location)));
    }

    /**
     * Saves the restaurant form. contactChoice says where address and phone numbers go:
     * NEW_CONTACT creates a phone book entry from them (only if something was entered),
     * NO_CONTACT unlinks the entry (it stays in the phone book), and the id of an entry
     * links that one. detailsFor is the choice the address and phone fields were filled
     * for (the form's script sets it): only then are they written to the entry, so
     * picking another entry can't overwrite it with the details of the previous one.
     * Opening hours (see {@link #openingHours}) and their note belong to the restaurant itself.
     */
    public Restaurant save(Restaurant restaurant, String name, FoodOrder.Location location,
                           String contactChoice, String detailsFor, String address, List<String> phoneNumbers,
                           OpeningHours openingHours, String openingHoursNote) {
        String clean = Restaurant.clean(name);
        if (clean.isEmpty()) throw new RestaurantException("Enter the restaurant's name.");
        if (location == null) throw new RestaurantException("Choose the restaurant's location.");
        findByName(clean, location)
                .filter(other -> !other.getId().equals(restaurant.getId()))
                .ifPresent(other -> {
                    throw new RestaurantException("There already is a restaurant called \"" + other.getName()
                            + "\" in " + other.getLocationName() + ".");
                });

        restaurant.setName(clean);
        restaurant.setLocation(location);
        restaurant.setOpeningHours(openingHours);
        restaurant.setOpeningHoursNote(Restaurant.cleanHoursNote(openingHoursNote));

        String choice = contactChoice == null || contactChoice.isBlank() ? NEW_CONTACT : contactChoice.trim();
        String cleanAddress = address != null && !address.isBlank() ? address.trim() : null;
        List<String> numbers = phoneNumbers == null ? List.of() : phoneNumbers.stream()
                .filter(p -> p != null && !p.isBlank())
                .map(String::trim)
                .collect(Collectors.toList());
        boolean detailsMatch = choice.equals(detailsFor);

        if (choice.equals(NO_CONTACT)) {
            restaurant.setContact(null);
        } else if (choice.equals(NEW_CONTACT)) {
            if (detailsMatch && (cleanAddress != null || !numbers.isEmpty())) {
                Contact contact = new Contact();
                contact.setName(clean);
                contact.setLocation(location);
                contact.setAddress(cleanAddress);
                contact.getPhoneNumbers().addAll(numbers);
                restaurant.setContact(contactRepo.save(contact));
            } else {
                restaurant.setContact(null);
            }
        } else {
            Contact contact = parseId(choice).flatMap(contactRepo::findById)
                    .orElseThrow(() -> new RestaurantException("That phone book entry doesn't exist any more."));
            if (detailsMatch) {
                contact.setAddress(cleanAddress);
                contact.getPhoneNumbers().clear();
                contact.getPhoneNumbers().addAll(numbers);
                contactRepo.save(contact);
            }
            restaurant.setContact(contact);
        }
        return restaurantRepo.save(restaurant);
    }

    /**
     * The opening hours from the form: per time range its day ("MONDAY"), when it opens and
     * when it closes ("11:30"), in the same order. See {@link OpeningHours#fromForm}.
     */
    public static OpeningHours openingHours(List<String> days, List<String> opens, List<String> closes) {
        try {
            return OpeningHours.fromForm(days, opens, closes);
        } catch (IllegalArgumentException e) {
            throw new RestaurantException(e.getMessage());
        }
    }

    private static Optional<Long> parseId(String value) {
        try {
            return Optional.of(Long.parseLong(value));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public boolean hasOrders(Restaurant restaurant) {
        return orderRepo.existsByRestaurant(restaurant);
    }

    /** Deletes a restaurant without orders and item lists; its phone book entry stays. */
    public void delete(Restaurant restaurant) {
        if (hasOrders(restaurant)) {
            throw new RestaurantException("\"" + restaurant.getName()
                    + "\" still has orders. Move them to another restaurant first.");
        }
        if (itemListRepo.existsByRestaurant(restaurant)) {
            throw new RestaurantException("\"" + restaurant.getName()
                    + "\" still has item lists. Give them another restaurant first.");
        }
        restaurantRepo.delete(restaurant);
    }

    /** Called before a phone book entry is deleted: its restaurants keep going without it. */
    public void unlinkContact(Long contactId) {
        for (Restaurant r : restaurantRepo.findByContact_Id(contactId)) {
            r.setContact(null);
            restaurantRepo.save(r);
        }
    }

    // ── Assigning restaurants to orders (hidden page) ─────────────────────────

    /**
     * Gives these orders the restaurant. Orders without one so far lose the place typed
     * in by hand, unless keepOldText: then it becomes the order's name (if it says more
     * than the restaurant's name). Orders that already had a restaurant keep their name.
     * A list whose orders are now all at the restaurant moves along (see moveListAlong).
     */
    public Assigned assign(Collection<Long> orderIds, Restaurant restaurant, boolean keepOldText) {
        int changed = 0;
        Map<Long, ItemList> lists = new LinkedHashMap<>();
        for (FoodOrder order : orderRepo.findAllById(orderIds)) {
            if (order.getRestaurant() == null) {
                order.setPlaceName(keepOldText ? FoodOrder.cleanOrderName(order.getPlaceName(), restaurant) : null);
            } else if (order.getRestaurant().getId().equals(restaurant.getId())) {
                continue;
            }
            order.setRestaurant(restaurant);
            orderRepo.save(order);
            changed++;
            if (order.getItemList() != null) lists.putIfAbsent(order.getItemList().getId(), order.getItemList());
        }
        List<ItemList> moved = lists.values().stream().filter(this::moveListAlong).collect(Collectors.toList());
        return new Assigned(changed, moved);
    }

    /** How many orders got the restaurant, and the lists that moved along with them. */
    public record Assigned(int orders, List<ItemList> movedLists) {
    }

    // ── Item lists ────────────────────────────────────────────────────────────

    /** Item lists per restaurant id, newest first; lists without restaurant are missing. */
    public Map<Long, List<ItemList>> getItemListsByRestaurant() {
        return itemListRepo.findAllByOrderByIdDesc().stream()
                .filter(l -> l.getRestaurant() != null)
                .collect(Collectors.groupingBy(l -> l.getRestaurant().getId(), LinkedHashMap::new, Collectors.toList()));
    }

    /** Gives the list to this restaurant (from the hidden list pages). */
    public void setRestaurant(ItemList list, Restaurant restaurant) {
        list.setRestaurant(restaurant);
        itemListRepo.save(list);
    }

    /**
     * After orders moved to another restaurant: the list goes with them if every order
     * that uses it (and has a restaurant) is now at one other restaurant, e.g. a list
     * made for an order whose restaurant was picked wrongly. A list other orders still
     * use at its restaurant stays. Lists without restaurant are left to be assigned by
     * hand. Returns whether the list moved.
     */
    public boolean moveListAlong(ItemList list) {
        if (list == null || list.getRestaurant() == null) return false;
        Map<Long, Restaurant> restaurants = new LinkedHashMap<>();
        for (FoodOrder order : orderRepo.findByItemListOrderByOrderDateDescIdDesc(list)) {
            if (order.getRestaurant() != null) restaurants.putIfAbsent(order.getRestaurant().getId(), order.getRestaurant());
        }
        if (restaurants.size() != 1) return false;
        Restaurant target = restaurants.values().iterator().next();
        if (list.isOf(target)) return false;
        setRestaurant(list, target);
        return true;
    }

    /**
     * For a list without restaurant: the restaurant its orders were placed at, if they
     * all were at the same one. Orders from before restaurants existed count by the
     * place typed in (see suggestFor). Empty if that's unclear or the list was never used.
     */
    public Optional<Restaurant> suggestFor(ItemList list) {
        List<FoodOrder> orders = orderRepo.findByItemListOrderByOrderDateDescIdDesc(list);
        Map<Long, Restaurant> found = new LinkedHashMap<>();
        for (FoodOrder order : orders) {
            if (order.getRestaurant() != null) found.putIfAbsent(order.getRestaurant().getId(), order.getRestaurant());
        }
        if (found.isEmpty()) {
            for (FoodOrder order : orders) {
                suggestFor(order).ifPresent(r -> found.putIfAbsent(r.getId(), r));
            }
        }
        return found.size() == 1 ? Optional.of(found.values().iterator().next()) : Optional.empty();
    }

    public List<FoodOrder> getOrders(Restaurant restaurant) {
        return orderRepo.findByRestaurantOrderByOrderDateDescIdDesc(restaurant);
    }

    /**
     * Orders without restaurant, grouped by what was typed in: "Pizza Palace",
     * "pizza palace" and "PizzaPalace" form one group. Biggest groups first.
     */
    public List<PlaceGroup> getOrdersWithoutRestaurant() {
        List<Restaurant> restaurants = getAll();
        Map<String, PlaceGroup> groups = new LinkedHashMap<>();
        for (FoodOrder order : orderRepo.findByRestaurantIsNullOrderByOrderDateDescIdDesc()) {
            String text = order.getPlaceName() != null ? order.getPlaceName().trim() : "";
            groups.computeIfAbsent(groupKey(text), k -> new PlaceGroup()).add(order, text);
        }
        List<PlaceGroup> result = new ArrayList<>(groups.values());
        for (PlaceGroup group : result) {
            group.finish(restaurants);
        }
        result.sort(Comparator.comparingInt((PlaceGroup g) -> -g.getOrders().size())
                .thenComparing(g -> Restaurant.normalize(g.getLabel())));
        return result;
    }

    /**
     * The key that puts different spellings together: lower case, umlauts written out
     * ("Döner" = "Doener"), accents dropped, only letters and digits.
     */
    static String groupKey(String text) {
        String t = text.toLowerCase(Locale.ROOT)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String compact = t.replaceAll("[^\\p{L}\\p{N}]", "");
        return compact.isEmpty() ? Restaurant.normalize(text) : compact;
    }

    /** Orders without restaurant that were typed in (nearly) the same way. */
    public static class PlaceGroup {
        private final List<FoodOrder> orders = new ArrayList<>();
        private final Map<String, Integer> spellings = new LinkedHashMap<>();
        private final Map<FoodOrder.Location, Integer> locations = new EnumMap<>(FoodOrder.Location.class);
        private List<String> spellingsByCount = List.of();
        private FoodOrder.Location location;
        private Restaurant suggestion;

        void add(FoodOrder order, String text) {
            orders.add(order);
            spellings.merge(text, 1, Integer::sum);
            if (order.getLocation() != null) locations.merge(order.getLocation(), 1, Integer::sum);
        }

        // Most common spelling and location first; a restaurant that matches the text
        // (at the group's location if there is one there) is suggested
        void finish(List<Restaurant> restaurants) {
            spellingsByCount = spellings.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
            location = locations.entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .orElse(null);
            String key = groupKey(getLabel());
            List<Restaurant> matches = restaurants.stream()
                    .filter(r -> groupKey(r.getName()).equals(key))
                    .collect(Collectors.toList());
            suggestion = matches.stream().filter(r -> r.getLocation() == location).findFirst()
                    .orElse(matches.isEmpty() ? null : matches.get(0));
        }

        public List<FoodOrder> getOrders() { return orders; }
        /** The spelling used most, e.g. "Pizza Palace". */
        public String getLabel() { return spellingsByCount.isEmpty() ? "" : spellingsByCount.get(0); }
        /** Every spelling, most used first. */
        public List<String> getSpellings() { return spellingsByCount; }
        public int getSpellingCount(String spelling) { return spellings.getOrDefault(spelling, 0); }
        /** The location most of the orders were at; null if none had one. */
        public FoodOrder.Location getLocation() { return location; }
        /** A restaurant whose name matches the text, or null. */
        public Restaurant getSuggestion() { return suggestion; }
        public List<Long> getOrderIds() { return orders.stream().map(FoodOrder::getId).collect(Collectors.toList()); }
    }

    /** Restaurants with their orders (newest first), for moving orders on the hidden page. */
    public List<RestaurantOrders> getOrdersByRestaurant() {
        Map<Long, List<FoodOrder>> byRestaurant = orderRepo.findAll().stream()
                .filter(o -> o.getRestaurant() != null)
                .sorted(Comparator.comparing(FoodOrder::getOrderDate).thenComparing(FoodOrder::getId).reversed())
                .collect(Collectors.groupingBy(o -> o.getRestaurant().getId(), LinkedHashMap::new, Collectors.toList()));
        return getAll().stream()
                .map(r -> new RestaurantOrders(r, byRestaurant.getOrDefault(r.getId(), List.of())))
                .collect(Collectors.toList());
    }

    public static class RestaurantOrders {
        private final Restaurant restaurant;
        private final List<FoodOrder> orders;

        RestaurantOrders(Restaurant restaurant, List<FoodOrder> orders) {
            this.restaurant = restaurant;
            this.orders = orders;
        }

        public Restaurant getRestaurant() { return restaurant; }
        public List<FoodOrder> getOrders() { return orders; }
    }
}
