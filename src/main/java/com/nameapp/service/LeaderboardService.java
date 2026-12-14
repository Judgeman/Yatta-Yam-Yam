package com.nameapp.service;

import com.nameapp.model.FoodOrder;
import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.FoodOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The hidden leaderboard (/leaderboard): who spent the most, ate the most broilers,
 * joined the most orders … in a period, narrowed down by location, restaurants and
 * dishes. Nothing here changes any data.
 *
 * What counts is the same as in Wrapped: orders dated in the period (both days
 * included) that are CLOSED or ARCHIVED, and in them everyone who took part
 * (OrderService.isParticipant). Restaurants and dishes are told apart by name, ignoring
 * case and spaces, so a dish counts across restaurants and copies of a list; orders
 * from before restaurants existed count by the place typed in.
 *
 * Without a dish filter a person's amount per order is the own dishes plus the tip
 * share, or the cost share of a cost split (like Wrapped's "You spent"). With a dish
 * filter only the matching dishes count: their price without tip, and only the orders
 * with at least one of them; cost splits have no dishes and drop out.
 */
@Service
@Transactional(readOnly = true)
public class LeaderboardService {

    static final List<FoodOrder.OrderStatus> COMPLETED =
            List.of(FoodOrder.OrderStatus.CLOSED, FoodOrder.OrderStatus.ARCHIVED);

    /** Most restaurants or dishes a link may pick; anything beyond is ignored. */
    static final int MAX_PICKS = 50;
    private static final int MAX_NAME_LENGTH = 200;

    private final FoodOrderRepository orderRepo;
    private final OrderService orderService;
    private final Clock clock;

    public LeaderboardService(FoodOrderRepository orderRepo, OrderService orderService, Clock clock) {
        this.orderRepo = orderRepo;
        this.orderService = orderService;
        this.clock = clock;
    }

    /** Today where the restaurants are (yatta.time-zone), for the default period. */
    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** The time where the restaurants are, for "generated at" in the exports. */
    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    // ── What the ranking can be by ────────────────────────────────────────────

    public enum Metric {
        SPENT("spent", "Money spent", true),
        DISHES("dishes", "Dishes", false),
        ORDERS("orders", "Orders joined", false),
        AVERAGE("average", "Ø per order", true),
        TIP("tip", "Tip", true);

        private final String key;
        private final String label;
        private final boolean money;

        Metric(String key, String label, boolean money) {
            this.key = key;
            this.label = label;
            this.money = money;
        }

        public String getKey() { return key; }
        public String getLabel() { return label; }
        public boolean isMoney() { return money; }

        /** The tip is a share of the whole order: with a dish filter it doesn't apply. */
        public boolean isAvailable(Filter filter) {
            return this != TIP || !filter.isDishFilter();
        }

        /** This metric's value for one person. */
        public BigDecimal of(Entry e) {
            switch (this) {
                case DISHES: return BigDecimal.valueOf(e.dishes);
                case ORDERS: return BigDecimal.valueOf(e.orders);
                case AVERAGE: return e.getAverage();
                case TIP: return e.tip;
                default: return e.spent;
            }
        }

        static Optional<Metric> fromKey(String key) {
            if (key == null) return Optional.empty();
            String k = key.trim().toLowerCase(Locale.ROOT);
            return Arrays.stream(values()).filter(m -> m.key.equals(k)).findFirst();
        }
    }

    // ── Building the leaderboard ──────────────────────────────────────────────

    /** The leaderboard for the filter; viewerId marks the viewer's own row (may be null). */
    public Leaderboard build(Filter filter, Long viewerId) {
        List<CountedOrder> period = loadOrders(filter.from, filter.to);
        Leaderboard board = new Leaderboard(filter);

        // Choices for the filters: restaurants at the chosen location, dishes and dish
        // groups of the chosen restaurants. The dish filter doesn't narrow either list.
        List<CountedOrder> atLocation = period.stream().filter(o -> matchesLocation(o, filter)).collect(Collectors.toList());
        List<CountedOrder> atRestaurants = atLocation.stream().filter(o -> matchesRestaurant(o, filter)).collect(Collectors.toList());
        board.restaurantOptions = restaurantOptions(atLocation, filter);
        board.dishOptions = dishOptions(atRestaurants, filter);
        board.groupOptions = groupOptions(atRestaurants, filter);

        Map<Long, Entry> people = new LinkedHashMap<>();
        Set<Long> orderIds = new HashSet<>();
        for (CountedOrder co : atRestaurants) {
            FoodOrder order = co.order;
            boolean counted = false;
            for (UserOrderSelection sel : co.participants) {
                List<SelectionItem> lines = new ArrayList<>();
                for (SelectionItem si : sel.getItems()) {
                    if (filter.matchesDish(si)) lines.add(si);
                }
                if (filter.isDishFilter() && lines.isEmpty()) continue;

                BigDecimal food = lines.stream().map(SelectionItem::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
                int dishes = lines.stream().mapToInt(SelectionItem::getQuantity).sum();
                BigDecimal tip = BigDecimal.ZERO;
                BigDecimal costShare = BigDecimal.ZERO;
                if (!filter.isDishFilter()) {
                    if (order.isSplitOrder()) costShare = co.perPersonCharge;
                    else tip = co.perPersonCharge;
                }
                Participation p = new Participation(order, sel.getUser().getName(), dishes, food, tip, costShare);
                board.participations.add(p);
                for (SelectionItem si : lines) board.lines.add(new Line(order, sel.getUser().getName(), si));

                Entry e = people.computeIfAbsent(sel.getUser().getId(),
                        id -> new Entry(id, sel.getUser().getName()));
                e.add(p, lines);
                counted = true;
            }
            if (counted) {
                orderIds.add(order.getId());
                if (board.firstOrderDate == null) board.firstOrderDate = order.getOrderDate();
                board.lastOrderDate = order.getOrderDate();
            }
        }

        board.orderCount = orderIds.size();
        for (Entry e : people.values()) {
            e.finish();
            e.me = viewerId != null && viewerId.equals(e.userId);
            board.dishCount += e.dishes;
            board.totalSpent = board.totalSpent.add(e.spent);
        }

        Metric metric = filter.sort;
        List<Ranking.Placed<Entry>> ranked = Ranking.rank(people.values(), metric::of,
                Comparator.comparing((Entry e) -> e.name.toLowerCase(Locale.ROOT)), filter.ascending);
        BigDecimal max = ranked.stream().map(Ranking.Placed::value).max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO);
        for (Ranking.Placed<Entry> placed : ranked) {
            Entry e = placed.item();
            e.rank = placed.rank();
            e.value = placed.value();
            e.barPercent = max.signum() > 0
                    ? e.value.multiply(BigDecimal.valueOf(100)).divide(max, 1, RoundingMode.HALF_UP).doubleValue()
                    : 0;
            board.entries.add(e);
        }
        return board;
    }

    /** The day of the very first closed or archived order; null if there is none. */
    public LocalDate firstOrderEver() {
        return orderRepo.findOrderDatesByStatusIn(COMPLETED).stream().min(Comparator.naturalOrder()).orElse(null);
    }

    private List<CountedOrder> loadOrders(LocalDate from, LocalDate to) {
        List<FoodOrder> orders = orderRepo.findByOrderDateBetweenAndStatusInOrderByOrderDateAscIdAsc(from, to, COMPLETED);
        List<CountedOrder> counted = new ArrayList<>();
        for (FoodOrder order : orders) {
            List<UserOrderSelection> participants = order.getSelections().stream()
                    .filter(orderService::isParticipant)
                    .collect(Collectors.toList());
            if (participants.isEmpty()) continue;
            counted.add(new CountedOrder(order, participants, orderService.getPerPersonCharge(order)));
        }
        return counted;
    }

    private static boolean matchesLocation(CountedOrder co, Filter filter) {
        return filter.location == null || co.order.getLocation() == filter.location;
    }

    private static boolean matchesRestaurant(CountedOrder co, Filter filter) {
        return filter.restaurantKeys.isEmpty() || filter.restaurantKeys.contains(key(co.order.getRestaurantName()));
    }

    private static List<Option> restaurantOptions(List<CountedOrder> orders, Filter filter) {
        Map<String, Option> options = new LinkedHashMap<>();
        for (CountedOrder co : orders) {
            String name = co.order.getRestaurantName();
            Option option = options.computeIfAbsent(key(name), k -> new Option(name));
            option.count++;
            option.addDetail(co.order.getLocation() != null ? displayName(co.order.getLocation()) : null, 1);
        }
        return finishOptions(options, filter.restaurants);
    }

    private static List<Option> dishOptions(List<CountedOrder> orders, Filter filter) {
        Map<String, Option> options = new LinkedHashMap<>();
        for (CountedOrder co : orders) {
            for (UserOrderSelection sel : co.participants) {
                for (SelectionItem si : sel.getItems()) {
                    String name = si.getItem().getName();
                    if (name == null || name.isBlank()) continue;
                    Option option = options.computeIfAbsent(key(name), k -> new Option(name.trim()));
                    option.count += si.getQuantity();
                    option.addDetail(co.order.getRestaurantName(), si.getQuantity());
                }
            }
        }
        return finishOptions(options, filter.dishes);
    }

    private static List<GroupOption> groupOptions(List<CountedOrder> orders, Filter filter) {
        List<GroupOption> options = new ArrayList<>();
        for (DishGroup group : DishGroup.values()) {
            long count = 0;
            for (CountedOrder co : orders) {
                for (UserOrderSelection sel : co.participants) {
                    for (SelectionItem si : sel.getItems()) {
                        if (group.matches(si)) count += si.getQuantity();
                    }
                }
            }
            options.add(new GroupOption(group, count, filter.groups.contains(group)));
        }
        return options;
    }

    /** Most often first, then by name; picked names that don't occur are added with 0. */
    private static List<Option> finishOptions(Map<String, Option> options, List<String> picked) {
        Set<String> pickedKeys = picked.stream().map(LeaderboardService::key).collect(Collectors.toSet());
        for (String name : picked) {
            options.computeIfAbsent(key(name), k -> new Option(name));
        }
        List<Option> list = new ArrayList<>(options.values());
        for (Option o : list) o.selected = pickedKeys.contains(key(o.name));
        list.sort(Comparator.comparingLong((Option o) -> o.count).reversed()
                .thenComparing(o -> o.name.toLowerCase(Locale.ROOT)));
        return list;
    }

    /** How restaurants and dishes are told apart: "Pizza  Margherita " = "pizza margherita". */
    static String key(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    static String displayName(FoodOrder.Location location) {
        String n = location.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    /** One counted order with the tip or cost share per participant. */
    private static class CountedOrder {
        final FoodOrder order;
        final List<UserOrderSelection> participants;
        final BigDecimal perPersonCharge;

        CountedOrder(FoodOrder order, List<UserOrderSelection> participants, BigDecimal perPersonCharge) {
            this.order = order;
            this.participants = participants;
            this.perPersonCharge = perPersonCharge != null ? perPersonCharge : BigDecimal.ZERO;
        }
    }

    // ── The filter (from the link) ────────────────────────────────────────────

    /**
     * What the leaderboard shows, read from the link's parameters. Anything missing or
     * invalid falls back to the default: the running year (1 January to 31 December,
     * both included), every location, restaurant and dish, ranked by money spent (by
     * dishes once a dish filter is set), most first.
     */
    public static final class Filter {
        private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("d.M.uuuu");

        private final LocalDate today;
        private final LocalDate from;
        private final LocalDate to;
        private final boolean datesSwapped;
        private final FoodOrder.Location location;
        private final List<String> restaurants;
        private final Set<String> restaurantKeys;
        private final List<String> dishes;
        private final Set<String> dishKeys;
        private final Set<DishGroup> groups;
        private final Metric sort;
        private final boolean ascending;

        private Filter(LocalDate today, LocalDate from, LocalDate to, boolean datesSwapped,
                       FoodOrder.Location location, List<String> restaurants, List<String> dishes,
                       Set<DishGroup> groups, Metric sort, boolean ascending) {
            this.today = today;
            this.from = from;
            this.to = to;
            this.datesSwapped = datesSwapped;
            this.location = location;
            this.restaurants = List.copyOf(restaurants);
            this.restaurantKeys = restaurants.stream().map(LeaderboardService::key).collect(Collectors.toSet());
            this.dishes = List.copyOf(dishes);
            this.dishKeys = dishes.stream().map(LeaderboardService::key).collect(Collectors.toSet());
            this.groups = groups.isEmpty() ? EnumSet.noneOf(DishGroup.class) : EnumSet.copyOf(groups);
            // A metric that doesn't apply (the tip with a dish filter) falls back to the default
            Metric s = sort != null ? sort : defaultSort(!dishes.isEmpty() || !groups.isEmpty());
            this.sort = s.isAvailable(this) ? s : defaultSort(isDishFilter());
            this.ascending = ascending;
        }

        /** No filter: the running year, everything, by money spent. */
        public static Filter defaults(LocalDate today) {
            return parse(null, null, null, null, null, null, null, null, today);
        }

        public static Filter parse(String from, String to, String location, List<String> restaurants,
                                   List<String> dishes, List<String> groups, String sort, String dir,
                                   LocalDate today) {
            LocalDate start = parseDate(from).orElse(LocalDate.of(today.getYear(), 1, 1));
            LocalDate end = parseDate(to).orElse(LocalDate.of(today.getYear(), 12, 31));
            boolean swapped = start.isAfter(end);
            if (swapped) {
                LocalDate t = start;
                start = end;
                end = t;
            }
            Set<DishGroup> groupSet = EnumSet.noneOf(DishGroup.class);
            if (groups != null) {
                for (String g : groups) DishGroup.fromKey(g).ifPresent(groupSet::add);
            }
            return new Filter(today, start, end, swapped, parseLocation(location),
                    cleanNames(restaurants), cleanNames(dishes), groupSet,
                    Metric.fromKey(sort).orElse(null), "asc".equalsIgnoreCase(dir == null ? null : dir.trim()));
        }

        /** 2026-03-01 as in links, or 1.3.2026 typed by hand. */
        static Optional<LocalDate> parseDate(String text) {
            if (text == null || text.isBlank()) return Optional.empty();
            String t = text.trim();
            try {
                return Optional.of(LocalDate.parse(t));
            } catch (DateTimeParseException ignored) {}
            try {
                return Optional.of(LocalDate.parse(t, GERMAN_DATE));
            } catch (DateTimeParseException ignored) {}
            return Optional.empty();
        }

        private static FoodOrder.Location parseLocation(String text) {
            if (text == null || text.isBlank()) return null;
            try {
                return FoodOrder.Location.valueOf(text.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        /** Trimmed, without empty ones and repeats (by key), at most MAX_PICKS. */
        private static List<String> cleanNames(List<String> names) {
            if (names == null) return List.of();
            Map<String, String> byKey = new LinkedHashMap<>();
            for (String name : names) {
                if (name == null || name.isBlank()) continue;
                String n = name.trim().replaceAll("\\s+", " ");
                if (n.length() > MAX_NAME_LENGTH) n = n.substring(0, MAX_NAME_LENGTH).trim();
                byKey.putIfAbsent(key(n), n);
                if (byKey.size() >= MAX_PICKS) break;
            }
            return new ArrayList<>(byKey.values());
        }

        private static Metric defaultSort(boolean dishFilter) {
            return dishFilter ? Metric.DISHES : Metric.SPENT;
        }

        boolean matchesDish(SelectionItem si) {
            if (!isDishFilter()) return true;
            if (dishKeys.contains(key(si.getItem().getName()))) return true;
            for (DishGroup group : groups) {
                if (group.matches(si)) return true;
            }
            return false;
        }

        public LocalDate getToday() { return today; }
        public LocalDate getFrom() { return from; }
        /** The last day, included. */
        public LocalDate getTo() { return to; }
        /** The link had the end before the start: both were swapped. */
        public boolean isDatesSwapped() { return datesSwapped; }
        public FoodOrder.Location getLocation() { return location; }
        public String getLocationName() { return location != null ? displayName(location) : null; }
        public List<String> getRestaurants() { return restaurants; }
        public List<String> getDishes() { return dishes; }
        public Set<DishGroup> getGroups() { return groups; }
        public Metric getSort() { return sort; }
        public boolean isAscending() { return ascending; }
        public boolean isDishFilter() { return !dishKeys.isEmpty() || !groups.isEmpty(); }
        /** Any filter besides the period and the order of the ranking. */
        public boolean isAnyFilter() { return location != null || !restaurants.isEmpty() || isDishFilter(); }
        /** The default period: the running year, 1 January to 31 December. */
        public boolean isDefaultPeriod() {
            return from.equals(LocalDate.of(today.getYear(), 1, 1)) && to.equals(LocalDate.of(today.getYear(), 12, 31));
        }
        /** The period reaches past today: the days after it have no orders yet. */
        public boolean isEndInFuture() { return to.isAfter(today); }
        public boolean isSortedByDefault() { return sort == defaultSort(isDishFilter()) && !ascending; }

        public boolean hasRestaurant(String name) { return restaurantKeys.contains(key(name)); }
        public boolean hasDish(String name) { return dishKeys.contains(key(name)); }
        public boolean hasGroup(DishGroup group) { return groups.contains(group); }

        // Changed copies, for the links on the page (chips, presets, column headers)

        public Filter withPeriod(LocalDate newFrom, LocalDate newTo) {
            return new Filter(today, newFrom, newTo, false, location, restaurants, dishes, groups, explicitSort(), ascending);
        }

        public Filter withoutLocation() {
            return new Filter(today, from, to, false, null, restaurants, dishes, groups, explicitSort(), ascending);
        }

        public Filter withoutRestaurant(String name) {
            List<String> rest = restaurants.stream().filter(r -> !key(r).equals(key(name))).collect(Collectors.toList());
            return new Filter(today, from, to, false, location, rest, dishes, groups, explicitSort(), ascending);
        }

        public Filter withoutDish(String name) {
            List<String> rest = dishes.stream().filter(d -> !key(d).equals(key(name))).collect(Collectors.toList());
            return new Filter(today, from, to, false, location, restaurants, rest, groups, explicitSortWithDishes(!rest.isEmpty() || !groups.isEmpty()), ascending);
        }

        public Filter withoutGroup(DishGroup group) {
            Set<DishGroup> rest = groups.isEmpty() ? EnumSet.noneOf(DishGroup.class) : EnumSet.copyOf(groups);
            rest.remove(group);
            return new Filter(today, from, to, false, location, restaurants, dishes, rest, explicitSortWithDishes(!dishes.isEmpty() || !rest.isEmpty()), ascending);
        }

        /** Sorted by the metric: most first, or the other way round if it already was. */
        public Filter sortedBy(Metric metric) {
            boolean asc = metric == sort && !ascending;
            return new Filter(today, from, to, false, location, restaurants, dishes, groups, metric, asc);
        }

        /** The sort to keep in a changed copy: null (= default) if it is the default now. */
        private Metric explicitSort() {
            return sort == defaultSort(isDishFilter()) ? null : sort;
        }

        /** Like explicitSort, for a copy whose dish filter is set or not. */
        private Metric explicitSortWithDishes(boolean dishFilterAfter) {
            if (sort == defaultSort(isDishFilter())) return null;
            return sort == defaultSort(dishFilterAfter) ? null : sort;
        }

        /**
         * The query string of the link to exactly this view: the period always (so the
         * link shows the same days next year), everything else only when it isn't the
         * default. "from=2026-01-01&to=2026-12-31&location=kassel&group=broiler".
         */
        public String getQuery() {
            StringBuilder q = new StringBuilder();
            param(q, "from", from.toString());
            param(q, "to", to.toString());
            if (location != null) param(q, "location", location.name().toLowerCase(Locale.ROOT));
            for (String r : restaurants) param(q, "restaurant", r);
            for (DishGroup g : groups) param(q, "group", g.getKey());
            for (String d : dishes) param(q, "dish", d);
            if (sort != defaultSort(isDishFilter())) param(q, "sort", sort.getKey());
            if (ascending) param(q, "dir", "asc");
            return q.toString();
        }

        private static void param(StringBuilder q, String name, String value) {
            if (q.length() > 0) q.append('&');
            q.append(name).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        }

        /** Every setting in words, for the exports: "Period" → "2026-01-01 to 2026-12-31 (both included)". */
        public Map<String, String> describe() {
            Map<String, String> d = new LinkedHashMap<>();
            d.put("Period", from + " to " + to + " (both days included)");
            d.put("Location", location != null ? displayName(location) : "All locations");
            d.put("Restaurants", restaurants.isEmpty() ? "All restaurants" : String.join(", ", restaurants));
            List<String> dishNames = new ArrayList<>();
            for (DishGroup g : groups) dishNames.add("All " + g.getLabel().toLowerCase(Locale.ROOT));
            dishNames.addAll(dishes);
            d.put("Dishes", dishNames.isEmpty() ? "All dishes" : String.join(", ", dishNames));
            d.put("Ranked by", sort.getLabel() + (ascending ? ", fewest first" : ", most first"));
            return d;
        }
    }

    // ── Results (read by leaderboard.html and the exports) ────────────────────

    public static class Leaderboard {
        private final Filter filter;
        private final List<Entry> entries = new ArrayList<>();
        private final List<Participation> participations = new ArrayList<>();
        private final List<Line> lines = new ArrayList<>();
        private List<Option> restaurantOptions = new ArrayList<>();
        private List<Option> dishOptions = new ArrayList<>();
        private List<GroupOption> groupOptions = new ArrayList<>();
        private int orderCount;
        private int dishCount;
        private BigDecimal totalSpent = BigDecimal.ZERO;
        private LocalDate firstOrderDate;
        private LocalDate lastOrderDate;

        Leaderboard(Filter filter) { this.filter = filter; }

        public Filter getFilter() { return filter; }
        /** Everyone who counts, in the order of the ranking. */
        public List<Entry> getEntries() { return entries; }
        public boolean isEmpty() { return entries.isEmpty(); }
        /** The first three of the ranking, for the podium. */
        public List<Entry> getPodium() { return entries.subList(0, Math.min(3, entries.size())); }
        /** One row per person and counted order, in date order (export "Orders"). */
        public List<Participation> getParticipations() { return participations; }
        /** Every counted dish line, in date order (export "Dishes"). */
        public List<Line> getLines() { return lines; }
        public List<Option> getRestaurantOptions() { return restaurantOptions; }
        public List<Option> getDishOptions() { return dishOptions; }
        public List<GroupOption> getGroupOptions() { return groupOptions; }
        public int getOrderCount() { return orderCount; }
        public int getPeopleCount() { return entries.size(); }
        public int getDishCount() { return dishCount; }
        public BigDecimal getTotalSpent() { return totalSpent; }
        /** Day of the first order that counts; null if none does. */
        public LocalDate getFirstOrderDate() { return firstOrderDate; }
        public LocalDate getLastOrderDate() { return lastOrderDate; }
        /** The first order that counts is after the period's start: the figures only start there. */
        public boolean isStartsLater() { return firstOrderDate != null && firstOrderDate.isAfter(filter.from); }
        public boolean isEndsEarlier() { return lastOrderDate != null && lastOrderDate.isBefore(filter.to); }
        public Entry getMe() { return entries.stream().filter(Entry::isMe).findFirst().orElse(null); }
    }

    /** One person on the leaderboard. */
    public static class Entry {
        private final long userId;
        private final String name;
        private int orders;
        private int dishes;
        private BigDecimal spent = BigDecimal.ZERO;
        private BigDecimal tip = BigDecimal.ZERO;
        private LocalDate firstOrder;
        private LocalDate lastOrder;
        private final Map<String, String> dishNames = new HashMap<>();
        private final Map<String, Long> dishCounts = new LinkedHashMap<>();
        private String favouriteDish;
        private long favouriteDishCount;
        private int rank;
        private BigDecimal value = BigDecimal.ZERO;
        private double barPercent;
        private boolean me;

        Entry(long userId, String name) {
            this.userId = userId;
            this.name = name;
        }

        void add(Participation p, List<SelectionItem> lines) {
            orders++;
            dishes += p.dishes;
            spent = spent.add(p.getSpent());
            tip = tip.add(p.tip);
            if (firstOrder == null) firstOrder = p.date;
            lastOrder = p.date;
            for (SelectionItem si : lines) {
                String k = key(si.getItem().getName());
                dishNames.putIfAbsent(k, si.getItem().getName().trim());
                dishCounts.merge(k, (long) si.getQuantity(), Long::sum);
            }
        }

        /** The dish ordered most (on a tie the one ordered first). */
        void finish() {
            for (Map.Entry<String, Long> e : dishCounts.entrySet()) {
                if (e.getValue() > favouriteDishCount) {
                    favouriteDish = dishNames.get(e.getKey());
                    favouriteDishCount = e.getValue();
                }
            }
        }

        public long getUserId() { return userId; }
        public String getName() { return name; }
        public String getInitial() { return name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT); }
        public int getOrders() { return orders; }
        public int getDishes() { return dishes; }
        public BigDecimal getSpent() { return spent; }
        public BigDecimal getTip() { return tip; }
        public BigDecimal getAverage() {
            return orders == 0 ? BigDecimal.ZERO : spent.divide(BigDecimal.valueOf(orders), 2, RoundingMode.HALF_UP);
        }
        public LocalDate getFirstOrder() { return firstOrder; }
        public LocalDate getLastOrder() { return lastOrder; }
        public String getFavouriteDish() { return favouriteDish; }
        public long getFavouriteDishCount() { return favouriteDishCount; }
        /** Place in the ranking; people with the same value share it. */
        public int getRank() { return rank; }
        /** The value the ranking is by. */
        public BigDecimal getValue() { return value; }
        /** Length of the bar: the value relative to the highest one, 0 to 100. */
        public double getBarPercent() { return barPercent; }
        /** The viewer's own row. */
        public boolean isMe() { return me; }
    }

    /** One person in one counted order: what counts of it. */
    public static class Participation {
        private final LocalDate date;
        private final long orderId;
        private final String restaurant;
        private final String orderName;
        private final String location;
        private final boolean costSplit;
        private final String person;
        private final int dishes;
        private final BigDecimal food;
        private final BigDecimal tip;
        private final BigDecimal costShare;

        Participation(FoodOrder order, String person, int dishes, BigDecimal food, BigDecimal tip, BigDecimal costShare) {
            this.date = order.getOrderDate();
            this.orderId = order.getId() != null ? order.getId() : 0;
            this.restaurant = order.getRestaurantName();
            this.orderName = order.getOrderName();
            this.location = order.getLocation() != null ? displayName(order.getLocation()) : null;
            this.costSplit = order.isSplitOrder();
            this.person = person;
            this.dishes = dishes;
            this.food = food;
            this.tip = tip;
            this.costShare = costShare;
        }

        public LocalDate getDate() { return date; }
        public long getOrderId() { return orderId; }
        public String getRestaurant() { return restaurant; }
        public String getOrderName() { return orderName; }
        public String getLocation() { return location; }
        public boolean isCostSplit() { return costSplit; }
        public String getPerson() { return person; }
        public int getDishes() { return dishes; }
        /** The dishes that count (all, or the ones matching the dish filter). */
        public BigDecimal getFood() { return food; }
        /** Tip share (item orders without a dish filter, else 0). */
        public BigDecimal getTip() { return tip; }
        /** Cost share (cost splits, else 0). */
        public BigDecimal getCostShare() { return costShare; }
        public BigDecimal getSpent() { return food.add(tip).add(costShare); }
    }

    /** One counted dish line: a dish, its options and how many. */
    public static class Line {
        private final LocalDate date;
        private final long orderId;
        private final String restaurant;
        private final String location;
        private final String person;
        private final String dish;
        private final String options;
        private final int quantity;
        private final BigDecimal unitPrice;
        private final BigDecimal total;
        private final boolean broiler;
        private final boolean fries;

        Line(FoodOrder order, String person, SelectionItem si) {
            this.date = order.getOrderDate();
            this.orderId = order.getId() != null ? order.getId() : 0;
            this.restaurant = order.getRestaurantName();
            this.location = order.getLocation() != null ? displayName(order.getLocation()) : null;
            this.person = person;
            this.dish = si.getItem().getName();
            this.options = si.getOptions().stream().map(ItemOption::getName)
                    .filter(n -> n != null && !n.isBlank()).collect(Collectors.joining(", "));
            this.quantity = si.getQuantity();
            this.unitPrice = si.getUnitPrice();
            this.total = si.getLineTotal();
            this.broiler = DishGroup.BROILER.matches(si);
            this.fries = DishGroup.FRIES.matches(si);
        }

        public LocalDate getDate() { return date; }
        public long getOrderId() { return orderId; }
        public String getRestaurant() { return restaurant; }
        public String getLocation() { return location; }
        public String getPerson() { return person; }
        public String getDish() { return dish; }
        public String getOptions() { return options; }
        public int getQuantity() { return quantity; }
        public BigDecimal getUnitPrice() { return unitPrice; }
        public BigDecimal getTotal() { return total; }
        public boolean isBroiler() { return broiler; }
        public boolean isFries() { return fries; }
    }

    /** A restaurant or dish to pick: how often it occurs and where it's from. */
    public static class Option {
        private final String name;
        private long count;
        private final Map<String, Long> details = new LinkedHashMap<>();
        private boolean selected;

        Option(String name) { this.name = name; }

        void addDetail(String detail, long amount) {
            if (detail != null && !detail.isBlank()) details.merge(detail, amount, Long::sum);
        }

        public String getName() { return name; }
        /** Orders (restaurants) or portions (dishes) in the period. */
        public long getCount() { return count; }
        /** Where it's from: the location(s) of a restaurant, the restaurant(s) of a dish, most often first. */
        public String getDetail() {
            List<String> top = details.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
            if (top.isEmpty()) return null;
            if (top.size() <= 2) return String.join(", ", top);
            return top.get(0) + ", " + top.get(1) + " +" + (top.size() - 2);
        }
        public boolean isSelected() { return selected; }
    }

    /** "All broilers", "All fries" as a dish filter, with how many there are in the period. */
    public static class GroupOption {
        private final DishGroup group;
        private final long count;
        private final boolean selected;

        GroupOption(DishGroup group, long count, boolean selected) {
            this.group = group;
            this.count = count;
            this.selected = selected;
        }

        public DishGroup getGroup() { return group; }
        public long getCount() { return count; }
        public boolean isSelected() { return selected; }
    }
}
