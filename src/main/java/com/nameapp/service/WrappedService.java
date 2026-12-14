package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.FoodOrderRepository;
import com.nameapp.repository.OrderThanksRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Year-end review ("Wrapped"): what was ordered in one year, per location and for
 * one user.
 *
 * Only orders dated in that year that are CLOSED or ARCHIVED count (their amounts
 * are final), and only if somebody took part: on item orders everyone with at least
 * one item, on cost splits everyone who joined (see OrderService.isParticipant).
 *
 * Places are counted by restaurant, not by the name an order was given. Orders from
 * before restaurants existed count by the place typed in until they get a restaurant
 * on the hidden page /restaurants/assign.
 *
 * The hall of fame names who spent the most and who ate the most broilers and fries
 * (see DishGroup), for everyone and per location.
 */
@Service
@Transactional(readOnly = true)
public class WrappedService {

    private static final List<FoodOrder.OrderStatus> COMPLETED =
            List.of(FoodOrder.OrderStatus.CLOSED, FoodOrder.OrderStatus.ARCHIVED);

    private final FoodOrderRepository orderRepo;
    private final OrderService orderService;
    private final OrderThanksRepository thanksRepo;

    public WrappedService(FoodOrderRepository orderRepo, OrderService orderService,
                          OrderThanksRepository thanksRepo) {
        this.orderRepo = orderRepo;
        this.orderService = orderService;
        this.thanksRepo = thanksRepo;
    }

    // ── Season ────────────────────────────────────────────────────────────────
    // A year's review opens before Christmas: Wrapped 2026 from
    // 15 December 2026 on, with the orders so far. It stays through January,
    // when its figures are final. The season is 15 December to 31 January.

    /** Day in December from which the running year's review is offered. */
    static final int SEASON_START_DAY = 15;

    /** The day the review of this year opens: 15 December of that year. */
    public static LocalDate seasonStart(int year) {
        return LocalDate.of(year, 12, SEASON_START_DAY);
    }

    /** The newest year with a review: the running one from 15 December, else the past one. */
    public static int defaultYear(LocalDate today) {
        return today.isBefore(seasonStart(today.getYear())) ? today.getYear() - 1 : today.getYear();
    }

    /** Whether the review of this year may be shown: years that are over, the running one from 15 December. */
    public static boolean isAvailable(int year, LocalDate today) {
        return year <= defaultYear(today);
    }

    /** Whether the year is not over yet (its review shows the orders so far). */
    public static boolean isRunning(int year, LocalDate today) {
        return year >= today.getYear();
    }

    /** 15 December to 31 January: every page shows a small hint at the bottom right linking to the review. */
    public static boolean isSeason(LocalDate today) {
        return today.getMonthValue() == 1 || !today.isBefore(seasonStart(today.getYear()));
    }

    /** Whether the year has at least one closed or archived order. */
    public boolean hasOrders(int year) {
        return orderRepo.existsByOrderDateBetweenAndStatusIn(
                LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), COMPLETED);
    }

    /** Years with a review (see isAvailable) and at least one closed or archived order, newest first. */
    public List<Integer> getYearsWithOrders(LocalDate today) {
        return orderRepo.findOrderDatesByStatusIn(COMPLETED).stream()
                .map(LocalDate::getYear)
                .filter(year -> isAvailable(year, today))
                .distinct()
                .sorted(Comparator.reverseOrder())
                .collect(Collectors.toList());
    }

    /** One card per year with a review and orders for the overview on /wrapped, newest first. */
    public List<YearSummary> getYearSummaries(AppUser user, LocalDate today) {
        List<YearSummary> summaries = new ArrayList<>();
        for (int year : getYearsWithOrders(today)) {
            Wrapped wrapped = build(year, user);
            if (wrapped.overall.isEmpty()) continue;
            summaries.add(new YearSummary(year, wrapped.overall, wrapped.me));
        }
        return summaries;
    }

    // ── Building the review ───────────────────────────────────────────────────

    public Wrapped build(int year, AppUser user) {
        List<OrderFacts> facts = loadOrders(year);

        Wrapped wrapped = new Wrapped(year);
        wrapped.overall = groupStats("Yatta-Yam-Yam", facts);
        wrapped.me = personalStats(user, facts);
        wrapped.me.thanksReceived = thanksReceived(year, user, facts);

        for (FoodOrder.Location location : FoodOrder.Location.values()) {
            List<OrderFacts> atLocation = facts.stream()
                    .filter(f -> f.order.getLocation() == location)
                    .collect(Collectors.toList());
            wrapped.locations.add(groupStats(displayName(location), atLocation));
        }
        // The user's own location first
        if (wrapped.me.homeLocation != null) {
            String home = displayName(wrapped.me.homeLocation);
            wrapped.locations.sort(Comparator.comparing((GroupStats g) -> !g.name.equals(home)));
        }
        wrapped.duel = buildDuel(wrapped.getActiveLocations());
        wrapped.hallOfFame = buildHallOfFame(facts, wrapped.getActiveLocations(), user);
        return wrapped;
    }

    private List<OrderFacts> loadOrders(int year) {
        List<FoodOrder> orders = orderRepo.findByOrderDateBetweenAndStatusInOrderByOrderDateAscIdAsc(
                LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), COMPLETED);

        List<OrderFacts> facts = new ArrayList<>();
        for (FoodOrder order : orders) {
            List<UserOrderSelection> participants = order.getSelections().stream()
                    .filter(orderService::isParticipant)
                    .collect(Collectors.toList());
            if (participants.isEmpty()) continue;

            BigDecimal food;
            BigDecimal tip;
            if (order.isSplitOrder()) {
                food = order.getSplitTotal() != null ? order.getSplitTotal() : BigDecimal.ZERO;
                tip = BigDecimal.ZERO;
            } else {
                food = participants.stream()
                        .map(UserOrderSelection::getSubtotal)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                tip = order.getTipAmount() != null ? order.getTipAmount() : BigDecimal.ZERO;
            }
            facts.add(new OrderFacts(order, participants, food, tip, orderService.getPerPersonCharge(order)));
        }
        return facts;
    }

    private GroupStats groupStats(String name, List<OrderFacts> facts) {
        GroupStats stats = new GroupStats(name);
        Tally products = new Tally();
        Tally places = new Tally();
        Tally weekdays = new Tally();
        Tally months = new Tally();
        Set<Long> people = new HashSet<>();
        BigDecimal itemOrderFood = BigDecimal.ZERO;
        int itemOrders = 0;

        for (OrderFacts f : facts) {
            stats.orderCount++;
            stats.totalPaid = stats.totalPaid.add(f.food).add(f.tip);
            stats.tipTotal = stats.tipTotal.add(f.tip);
            if (!f.order.isSplitOrder()) {
                itemOrders++;
                itemOrderFood = itemOrderFood.add(f.food);
            }
            places.add(f.order.getRestaurantName(), 1, null);
            weekdays.add(weekdayName(f.order.getOrderDate()), 1, null);
            months.add(monthName(f.order.getOrderDate()), 1, null);

            for (UserOrderSelection sel : f.participants) {
                people.add(sel.getUser().getId());
                for (SelectionItem si : sel.getItems()) {
                    stats.dishCount += si.getQuantity();
                    products.add(si.getItem().getName(), si.getQuantity(), f.order.getRestaurantName(), variantOf(si));
                }
            }
            if (stats.biggestOrder == null || f.participants.size() > stats.biggestOrderPeople) {
                stats.biggestOrder = f.order;
                stats.biggestOrderPeople = f.participants.size();
            }
        }

        stats.peopleCount = people.size();
        // Average over all item orders, including those without a tip
        if (itemOrders > 0) {
            stats.avgTip = stats.tipTotal.divide(BigDecimal.valueOf(itemOrders), 2, RoundingMode.HALF_UP);
        }
        if (itemOrderFood.signum() > 0) {
            stats.tipPercent = stats.tipTotal.multiply(BigDecimal.valueOf(100))
                    .divide(itemOrderFood, 1, RoundingMode.HALF_UP);
        }
        stats.topProducts = products.top(3);
        stats.topRestaurant = places.first();
        stats.busiestWeekday = weekdays.first();
        stats.busiestMonth = months.first();
        return stats;
    }

    private PersonalStats personalStats(AppUser user, List<OrderFacts> facts) {
        PersonalStats me = new PersonalStats(user.getName());
        Tally items = new Tally();
        Tally places = new Tally();
        Tally weekdays = new Tally();
        Tally months = new Tally();
        Map<FoodOrder.Location, Integer> locationCounts = new EnumMap<>(FoodOrder.Location.class);
        Map<Long, Integer> ordersPerUser = new HashMap<>();
        // Everyone else in the user's orders (detail: the place they shared most) and
        // whoever advanced the money for the user
        Tally buddies = new Tally();
        Set<Long> companions = new HashSet<>();
        Map<String, Helper> helpers = new LinkedHashMap<>();

        for (OrderFacts f : facts) {
            FoodOrder order = f.order;
            for (UserOrderSelection sel : f.participants) {
                ordersPerUser.merge(sel.getUser().getId(), 1, Integer::sum);
            }
            if (order.getCreator().getId().equals(user.getId())) {
                me.ordersOrganised++;
            }
            // Same rule as the open payments: whoever is "Paid by", else the creator
            if (OrderService.getPayee(order).equalsIgnoreCase(user.getName())) {
                me.paidUpfrontCount++;
                me.paidUpfrontAmount = me.paidUpfrontAmount.add(f.food).add(f.tip);
            }

            UserOrderSelection mine = f.participants.stream()
                    .filter(s -> s.getUser().getId().equals(user.getId()))
                    .findFirst()
                    .orElse(null);
            if (mine == null) continue;

            BigDecimal amount = mine.getSubtotal().add(f.perPersonCharge);
            me.orderCount++;
            me.spent = me.spent.add(amount);
            if (order.isSplitOrder()) {
                me.costSplitCount++;
            } else {
                me.tipGiven = me.tipGiven.add(f.perPersonCharge);
            }
            if (me.firstOrder == null) me.firstOrder = order;
            me.lastOrder = order;
            if (me.biggestOrder == null || amount.compareTo(me.biggestOrderAmount) > 0) {
                me.biggestOrder = order;
                me.biggestOrderAmount = amount;
            }
            if (order.getLocation() != null) {
                locationCounts.merge(order.getLocation(), 1, Integer::sum);
            }
            places.add(order.getRestaurantName(), 1, null);
            weekdays.add(weekdayName(order.getOrderDate()), 1, null);
            months.add(monthName(order.getOrderDate()), 1, null);
            for (SelectionItem si : mine.getItems()) {
                me.dishCount += si.getQuantity();
                items.add(si.getItem().getName(), si.getQuantity(), order.getRestaurantName(), variantOf(si));
            }
            for (UserOrderSelection other : f.participants) {
                if (other == mine) continue;
                companions.add(other.getUser().getId());
                buddies.add(other.getUser().getName(), 1, order.getRestaurantName());
            }
            String payee = OrderService.getPayee(order);
            if (!payee.equalsIgnoreCase(user.getName())) {
                helpers.computeIfAbsent(payee.toLowerCase(Locale.ROOT), k -> new Helper(payee)).add(amount);
            }
        }

        if (me.orderCount > 0) {
            me.avgPerOrder = me.spent.divide(BigDecimal.valueOf(me.orderCount), 2, RoundingMode.HALF_UP);
            // Competition ranking: people with the same number of orders share a place
            int mineCount = me.orderCount;
            me.rank = 1 + (int) ordersPerUser.values().stream().filter(c -> c > mineCount).count();
            me.rankOf = ordersPerUser.size();
        }
        me.homeLocation = locationCounts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(null);
        me.topItems = items.top(3);
        me.favouriteRestaurant = places.first();
        me.favouriteWeekday = weekdays.first();
        me.busiestMonth = months.first();

        me.companionCount = companions.size();
        Ranked buddy = buddies.first();
        // A buddy is someone the user ate with at least twice
        if (buddy != null && buddy.getCount() >= 2) {
            me.lunchBuddy = buddy;
            me.sharedDish = sharedDish(items, itemsOf(buddy.getName(), facts));
        }
        // Most often first, then the larger amount; on a tie whoever came first
        me.helpers = helpers.values().stream()
                .sorted(Comparator.comparingInt(Helper::getCount).reversed()
                        .thenComparing(Helper::getAmount, Comparator.reverseOrder()))
                .limit(3)
                .collect(Collectors.toList());
        return me;
    }

    /** What one person ordered in the year (by name, case-insensitively). */
    private static Tally itemsOf(String name, List<OrderFacts> facts) {
        Tally items = new Tally();
        for (OrderFacts f : facts) {
            for (UserOrderSelection sel : f.participants) {
                if (!sel.getUser().getName().equalsIgnoreCase(name)) continue;
                for (SelectionItem si : sel.getItems()) {
                    items.add(si.getItem().getName(), si.getQuantity(), null);
                }
            }
        }
        return items;
    }

    /**
     * The dish two people both ordered most: the highest of the smaller of their two
     * counts, then the one the first person ordered more often; null if they have
     * none in common.
     */
    static SharedDish sharedDish(Tally mine, Tally theirs) {
        SharedDish best = null;
        for (Map.Entry<String, Long> e : mine.counts.entrySet()) {
            Long other = theirs.counts.get(e.getKey());
            if (other == null) continue;
            SharedDish candidate = new SharedDish(mine.display.get(e.getKey()), e.getValue(), other);
            if (best == null || candidate.score() > best.score()
                    || (candidate.score() == best.score() && candidate.mine > best.mine)) {
                best = candidate;
            }
        }
        return best;
    }

    /** Thanks said for the user's work on the year's counted orders (see ThanksService.isRecipient). */
    private int thanksReceived(int year, AppUser user, List<OrderFacts> facts) {
        Set<Long> counted = facts.stream().map(f -> f.order.getId()).collect(Collectors.toSet());
        return (int) thanksRepo.findByOrder_OrderDateBetween(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
                .stream()
                .filter(t -> counted.contains(t.getOrder().getId()))
                .filter(t -> !t.getUser().getId().equals(user.getId()))
                .filter(t -> ThanksService.isRecipient(t.getOrder(), user))
                .count();
    }

    /** Side-by-side comparison when at least two locations have orders. */
    private List<DuelRow> buildDuel(List<GroupStats> locations) {
        List<DuelRow> rows = new ArrayList<>();
        if (locations.size() < 2) return rows;
        rows.add(new DuelRow("Orders", false,
                locations.stream().map(g -> BigDecimal.valueOf(g.orderCount)).collect(Collectors.toList())));
        rows.add(new DuelRow("Dishes", false,
                locations.stream().map(g -> BigDecimal.valueOf(g.dishCount)).collect(Collectors.toList())));
        rows.add(new DuelRow("Paid in total", true,
                locations.stream().map(g -> g.totalPaid).collect(Collectors.toList())));
        rows.add(new DuelRow("Ø tip per order", true,
                locations.stream().map(g -> g.avgTip).collect(Collectors.toList())));
        rows.add(new DuelRow("People", false,
                locations.stream().map(g -> BigDecimal.valueOf(g.peopleCount)).collect(Collectors.toList())));
        return rows;
    }

    // ── Hall of fame ──────────────────────────────────────────────────────────
    // Who spent the most, ate the most broilers and the most fries: for everyone
    // and per location (the user's own first, like the location slides).

    /** Places shown per award and group of orders: the first three (more on a tie, at most five). */
    static final int HALL_OF_FAME_PLACES = 3;
    private static final int HALL_OF_FAME_MAX_NAMES = 5;

    private List<Award> buildHallOfFame(List<OrderFacts> facts, List<GroupStats> activeLocations, AppUser user) {
        List<String> scopeNames = new ArrayList<>();
        List<Map<Long, Feaster>> scopes = new ArrayList<>();
        scopeNames.add("Everyone");
        scopes.add(feasters(facts));
        for (GroupStats loc : activeLocations) {
            List<OrderFacts> atLocation = facts.stream()
                    .filter(f -> f.order.getLocation() != null && displayName(f.order.getLocation()).equals(loc.name))
                    .collect(Collectors.toList());
            scopeNames.add(loc.name);
            scopes.add(feasters(atLocation));
        }

        List<Award> awards = new ArrayList<>();
        awards.add(award("spent", "Big spender", "💸", "Who spent the most?", true,
                Feaster::getSpent, scopeNames, scopes, user));
        awards.add(award("broiler", "Broiler champion", DishGroup.BROILER.getEmoji(), "Who ate the most broilers?",
                false, f -> BigDecimal.valueOf(f.broilers), scopeNames, scopes, user));
        awards.add(award("fries", "Fries champion", DishGroup.FRIES.getEmoji(), "Who ate the most fries?",
                false, f -> BigDecimal.valueOf(f.fries), scopeNames, scopes, user));
        // Only awards somebody won: no broilers all year, no broiler slide
        return awards.stream().filter(a -> !a.overall.isEmpty()).collect(Collectors.toList());
    }

    private static Award award(String key, String title, String emoji, String question, boolean money,
                               Function<Feaster, BigDecimal> value,
                               List<String> scopeNames, List<Map<Long, Feaster>> scopes, AppUser user) {
        Award award = new Award(key, title, emoji, question, money);
        for (int i = 0; i < scopes.size(); i++) {
            Standings standings = standings(scopeNames.get(i), scopes.get(i).values(), value, user);
            if (i == 0) award.overall = standings;
            else award.locations.add(standings);
        }
        return award;
    }

    /** The first places by value (nobody with 0), competition ranking, ties by name. */
    static Standings standings(String name, Collection<Feaster> feasters,
                               Function<Feaster, BigDecimal> value, AppUser user) {
        List<Feaster> withValue = feasters.stream()
                .filter(f -> value.apply(f).signum() > 0)
                .collect(Collectors.toList());
        Standings standings = new Standings(name);
        for (Ranking.Placed<Feaster> placed : Ranking.rank(withValue, value,
                Comparator.comparing((Feaster f) -> f.name.toLowerCase(Locale.ROOT)), false)) {
            if (placed.rank() > HALL_OF_FAME_PLACES || standings.places.size() >= HALL_OF_FAME_MAX_NAMES) break;
            standings.places.add(new Place(placed.rank(), placed.item().name, placed.value(),
                    user != null && user.getId() != null && user.getId().equals(placed.item().userId)));
        }
        return standings;
    }

    /** Per participant of these orders: amount (own items plus tip or cost share), broilers and fries. */
    private static Map<Long, Feaster> feasters(List<OrderFacts> facts) {
        Map<Long, Feaster> feasters = new LinkedHashMap<>();
        for (OrderFacts f : facts) {
            for (UserOrderSelection sel : f.participants) {
                Feaster feaster = feasters.computeIfAbsent(sel.getUser().getId(),
                        id -> new Feaster(id, sel.getUser().getName()));
                feaster.spent = feaster.spent.add(sel.getSubtotal()).add(f.perPersonCharge);
                for (SelectionItem si : sel.getItems()) {
                    if (DishGroup.BROILER.matches(si)) feaster.broilers += si.getQuantity();
                    if (DishGroup.FRIES.matches(si)) feaster.fries += si.getQuantity();
                }
            }
        }
        return feasters;
    }

    /** One person's figures for the hall of fame. */
    static class Feaster {
        final Long userId;
        final String name;
        BigDecimal spent = BigDecimal.ZERO;
        long broilers;
        long fries;

        Feaster(Long userId, String name) {
            this.userId = userId;
            this.name = name;
        }

        BigDecimal getSpent() { return spent; }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String displayName(FoodOrder.Location location) {
        String n = location.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private static String weekdayName(LocalDate date) {
        return date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    private static String monthName(LocalDate date) {
        return date.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    /** One counted order with its final amounts. */
    private static class OrderFacts {
        final FoodOrder order;
        final List<UserOrderSelection> participants;
        // Item orders: sum of all items; cost splits: the split total
        final BigDecimal food;
        final BigDecimal tip;
        // Tip share (item orders) or cost share (cost splits) per participant
        final BigDecimal perPersonCharge;

        OrderFacts(FoodOrder order, List<UserOrderSelection> participants,
                   BigDecimal food, BigDecimal tip, BigDecimal perPersonCharge) {
            this.order = order;
            this.participants = participants;
            this.food = food;
            this.tip = tip;
            this.perPersonCharge = perPersonCharge;
        }
    }

    /**
     * Counts names case-insensitively (the first spelling seen is shown) and, per
     * name, a detail such as the restaurant and, for dishes, the variant picked most
     * ("Kalbfleisch" for a kebab). Ties keep the order of first appearance, i.e. the
     * earlier one wins.
     */
    static class Tally {
        private final Map<String, String> display = new HashMap<>();
        private final Map<String, Long> counts = new LinkedHashMap<>();
        private final Map<String, Map<String, Long>> details = new HashMap<>();
        // Per name: variant key ("" = without options) → count, and how a variant is shown
        private final Map<String, Map<String, Long>> variants = new HashMap<>();
        private final Map<String, String> variantDisplay = new HashMap<>();

        void add(String name, long amount, String detail) {
            add(name, amount, detail, null);
        }

        /** variant: the options of a dish as shown, "" for a dish without any, null if it doesn't apply. */
        void add(String name, long amount, String detail, String variant) {
            if (name == null || name.isBlank()) return;
            String key = name.trim().toLowerCase(Locale.ROOT);
            display.putIfAbsent(key, name.trim());
            counts.merge(key, amount, Long::sum);
            if (detail != null && !detail.isBlank()) {
                details.computeIfAbsent(key, k -> new LinkedHashMap<>()).merge(detail.trim(), amount, Long::sum);
            }
            if (variant != null) {
                String variantKey = variant.trim().toLowerCase(Locale.ROOT);
                variantDisplay.putIfAbsent(variantKey, variant.trim());
                variants.computeIfAbsent(key, k -> new LinkedHashMap<>()).merge(variantKey, amount, Long::sum);
            }
        }

        List<Ranked> top(int limit) {
            return counts.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .limit(limit)
                    .map(e -> new Ranked(display.get(e.getKey()), e.getValue(), topDetail(e.getKey()),
                            topVariant(e.getKey())))
                    .collect(Collectors.toList());
        }

        Ranked first() {
            List<Ranked> top = top(1);
            return top.isEmpty() ? null : top.get(0);
        }

        /** Number of different names counted. */
        int size() {
            return counts.size();
        }

        private String topDetail(String key) {
            Map<String, Long> d = details.get(key);
            if (d == null) return null;
            return d.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElse(null);
        }

        // The variant ordered most; null if that was the dish without any options
        // (also for every dish that has none)
        private String topVariant(String key) {
            Map<String, Long> v = variants.get(key);
            if (v == null) return null;
            String top = v.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElse("");
            return top.isEmpty() ? null : variantDisplay.get(top);
        }
    }

    /**
     * The options of a dish for "usually with …": "Kalbfleisch" for a choice,
     * "Chicken and Salmon" for extras; "" for a dish without options.
     */
    static String variantOf(SelectionItem si) {
        List<String> names = si.getOptions().stream()
                .map(ItemOption::getName)
                .filter(n -> n != null && !n.isBlank())
                .map(String::trim)
                .collect(Collectors.toList());
        if (names.size() <= 1) return names.isEmpty() ? "" : names.get(0);
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    // ── Results (read by wrapped.html and wrapped-years.html) ─────────────────

    /** Key figures of one year for its card on the overview. */
    public static class YearSummary {
        private final int year;
        private final GroupStats overall;
        private final PersonalStats me;

        YearSummary(int year, GroupStats overall, PersonalStats me) {
            this.year = year;
            this.overall = overall;
            this.me = me;
        }

        public int getYear() { return year; }
        public GroupStats getOverall() { return overall; }
        public PersonalStats getMe() { return me; }
    }

    public static class Wrapped {
        private final int year;
        private GroupStats overall;
        private final List<GroupStats> locations = new ArrayList<>();
        private List<DuelRow> duel = new ArrayList<>();
        private List<Award> hallOfFame = new ArrayList<>();
        private PersonalStats me;

        Wrapped(int year) { this.year = year; }

        public int getYear() { return year; }
        public GroupStats getOverall() { return overall; }
        public List<GroupStats> getLocations() { return locations; }
        public PersonalStats getMe() { return me; }
        public List<DuelRow> getDuel() { return duel; }
        /** Big spender, broiler and fries champion; only those somebody won. */
        public List<Award> getHallOfFame() { return hallOfFame; }

        /** Locations with at least one order, the user's own location first. */
        public List<GroupStats> getActiveLocations() {
            return locations.stream().filter(g -> !g.isEmpty()).collect(Collectors.toList());
        }
    }

    /** Figures for a group of orders: one location, or all of them. */
    public static class GroupStats {
        private final String name;
        private int orderCount;
        private int dishCount;
        private int peopleCount;
        private BigDecimal totalPaid = BigDecimal.ZERO;
        private BigDecimal tipTotal = BigDecimal.ZERO;
        private BigDecimal avgTip;
        private BigDecimal tipPercent;
        private List<Ranked> topProducts = new ArrayList<>();
        private Ranked topRestaurant;
        private Ranked busiestWeekday;
        private Ranked busiestMonth;
        private FoodOrder biggestOrder;
        private int biggestOrderPeople;

        GroupStats(String name) { this.name = name; }

        public String getName() { return name; }
        public boolean isEmpty() { return orderCount == 0; }
        public int getOrderCount() { return orderCount; }
        /** Sum of all item quantities (cost splits have no items). */
        public int getDishCount() { return dishCount; }
        /** Distinct people who took part in at least one order. */
        public int getPeopleCount() { return peopleCount; }
        /** Items plus tip of item orders, plus the totals of cost splits. */
        public BigDecimal getTotalPaid() { return totalPaid; }
        public BigDecimal getTipTotal() { return tipTotal; }
        /** Tip per item order (orders without tip included); null without item orders. */
        public BigDecimal getAvgTip() { return avgTip; }
        /** Tip relative to the item value of item orders, in percent; null without items. */
        public BigDecimal getTipPercent() { return tipPercent; }
        public List<Ranked> getTopProducts() { return topProducts; }
        public Ranked getTopProduct() { return topProducts.isEmpty() ? null : topProducts.get(0); }
        public List<Ranked> getRunnerUpProducts() {
            return topProducts.size() > 1 ? topProducts.subList(1, topProducts.size()) : List.of();
        }
        public Ranked getTopRestaurant() { return topRestaurant; }
        public Ranked getBusiestWeekday() { return busiestWeekday; }
        public Ranked getBusiestMonth() { return busiestMonth; }
        /** Order with the most participants (the earlier one on a tie). */
        public FoodOrder getBiggestOrder() { return biggestOrder; }
        public int getBiggestOrderPeople() { return biggestOrderPeople; }
    }

    /** Figures for the logged-in user. */
    public static class PersonalStats {
        private final String name;
        private int orderCount;
        private int dishCount;
        private int costSplitCount;
        private int ordersOrganised;
        private int paidUpfrontCount;
        private BigDecimal paidUpfrontAmount = BigDecimal.ZERO;
        private BigDecimal spent = BigDecimal.ZERO;
        private BigDecimal avgPerOrder;
        private BigDecimal tipGiven = BigDecimal.ZERO;
        private List<Ranked> topItems = new ArrayList<>();
        private Ranked favouriteRestaurant;
        private Ranked favouriteWeekday;
        private Ranked busiestMonth;
        private FoodOrder firstOrder;
        private FoodOrder lastOrder;
        private FoodOrder biggestOrder;
        private BigDecimal biggestOrderAmount = BigDecimal.ZERO;
        private int rank;
        private int rankOf;
        private FoodOrder.Location homeLocation;
        private Ranked lunchBuddy;
        private SharedDish sharedDish;
        private int companionCount;
        private List<Helper> helpers = new ArrayList<>();
        private int thanksReceived;

        PersonalStats(String name) { this.name = name; }

        public String getName() { return name; }
        public boolean isEmpty() { return orderCount == 0; }
        public int getOrderCount() { return orderCount; }
        public int getDishCount() { return dishCount; }
        public int getCostSplitCount() { return costSplitCount; }
        /** Counted orders the user created (whether or not they ate along). */
        public int getOrdersOrganised() { return ordersOrganised; }
        /** Counted orders the user advanced the money for ("Paid by", else creator). */
        public int getPaidUpfrontCount() { return paidUpfrontCount; }
        public BigDecimal getPaidUpfrontAmount() { return paidUpfrontAmount; }
        /** Own items plus tip share or cost share, paid or not. */
        public BigDecimal getSpent() { return spent; }
        public BigDecimal getAvgPerOrder() { return avgPerOrder; }
        public BigDecimal getTipGiven() { return tipGiven; }
        public List<Ranked> getTopItems() { return topItems; }
        public Ranked getTopItem() { return topItems.isEmpty() ? null : topItems.get(0); }
        public List<Ranked> getRunnerUpItems() {
            return topItems.size() > 1 ? topItems.subList(1, topItems.size()) : List.of();
        }
        public Ranked getFavouriteRestaurant() { return favouriteRestaurant; }
        public Ranked getFavouriteWeekday() { return favouriteWeekday; }
        public Ranked getBusiestMonth() { return busiestMonth; }
        public FoodOrder getFirstOrder() { return firstOrder; }
        public FoodOrder getLastOrder() { return lastOrder; }
        public FoodOrder getBiggestOrder() { return biggestOrder; }
        public BigDecimal getBiggestOrderAmount() { return biggestOrderAmount; }
        /** Place by number of orders among everyone who ordered that year (1 = most). */
        public int getRank() { return rank; }
        public int getRankOf() { return rankOf; }
        /** The ranking is only shown to people in the top three or the top half. */
        public boolean isRankShown() { return rank > 0 && rankOf > 1 && (rank <= 3 || rank * 2 <= rankOf); }
        public FoodOrder.Location getHomeLocation() { return homeLocation; }
        /**
         * Whoever was in the most of the user's orders (at least two): name, number of
         * orders together and the place they shared most; null if nobody.
         */
        public Ranked getLunchBuddy() { return lunchBuddy; }
        /** The dish the user and the lunch buddy both ordered most; null if none in common. */
        public SharedDish getSharedDish() { return sharedDish; }
        /** Different people the user ate with. */
        public int getCompanionCount() { return companionCount; }
        /** Up to three people who advanced the money for the user, most often first. */
        public List<Helper> getHelpers() { return helpers; }
        /** Thanks other people said for orders the user organised or advanced the money for. */
        public int getThanksReceived() { return thanksReceived; }
    }

    /** Someone who advanced the money for the user: how often, and the user's amounts in those orders. */
    public static class Helper {
        private final String name;
        private int count;
        private BigDecimal amount = BigDecimal.ZERO;

        Helper(String name) { this.name = name; }

        void add(BigDecimal value) {
            count++;
            amount = amount.add(value);
        }

        public String getName() { return name; }
        public int getCount() { return count; }
        public BigDecimal getAmount() { return amount; }
    }

    /** A dish two people both ordered, with how often each of them did. */
    public static class SharedDish {
        private final String name;
        private final long mine;
        private final long theirs;

        SharedDish(String name, long mine, long theirs) {
            this.name = name;
            this.mine = mine;
            this.theirs = theirs;
        }

        long score() { return Math.min(mine, theirs); }

        public String getName() { return name; }
        public long getMine() { return mine; }
        public long getTheirs() { return theirs; }
    }

    /**
     * A name with how often it came up, e.g. a dish, the restaurant it mostly came from
     * and the variant usually picked (null for dishes mostly ordered without options).
     */
    public static class Ranked {
        private final String name;
        private final long count;
        private final String detail;
        private final String variant;

        Ranked(String name, long count, String detail, String variant) {
            this.name = name;
            this.count = count;
            this.detail = detail;
            this.variant = variant;
        }

        public String getName() { return name; }
        public long getCount() { return count; }
        public String getDetail() { return detail; }
        public String getVariant() { return variant; }
    }

    /**
     * One award of the hall of fame, e.g. "Broiler champion": the first places of
     * everyone, then of every location with orders.
     */
    public static class Award {
        private final String key;
        private final String title;
        private final String emoji;
        private final String question;
        private final boolean money;
        private Standings overall;
        private final List<Standings> locations = new ArrayList<>();

        Award(String key, String title, String emoji, String question, boolean money) {
            this.key = key;
            this.title = title;
            this.emoji = emoji;
            this.question = question;
            this.money = money;
        }

        /** "spent", "broiler", "fries" */
        public String getKey() { return key; }
        public String getTitle() { return title; }
        public String getEmoji() { return emoji; }
        public String getQuestion() { return question; }
        /** The values are amounts in euros (else counts of dishes). */
        public boolean isMoney() { return money; }
        public Standings getOverall() { return overall; }
        /** Per location with orders, the user's own first; a location nobody won has no places. */
        public List<Standings> getLocations() { return locations; }
    }

    /** The first places for one group of orders: everyone, or one location. */
    public static class Standings {
        private final String name;
        private final List<Place> places = new ArrayList<>();

        Standings(String name) { this.name = name; }

        public String getName() { return name; }
        public List<Place> getPlaces() { return places; }
        public boolean isEmpty() { return places.isEmpty(); }
        /** The places by rank 1 to 3, for the podium; a rank nobody holds (after a tie) is left out. */
        public List<List<Place>> getSteps() {
            List<List<Place>> steps = new ArrayList<>();
            for (int rank = 1; rank <= HALL_OF_FAME_PLACES; rank++) {
                final int r = rank;
                List<Place> step = places.stream().filter(p -> p.rank == r).collect(Collectors.toList());
                if (!step.isEmpty()) steps.add(step);
            }
            return steps;
        }
    }

    /** One place in the hall of fame. */
    public static class Place {
        private final int rank;
        private final String name;
        private final BigDecimal value;
        private final boolean me;

        Place(int rank, String name, BigDecimal value, boolean me) {
            this.rank = rank;
            this.name = name;
            this.value = value;
            this.me = me;
        }

        public int getRank() { return rank; }
        public String getName() { return name; }
        public BigDecimal getValue() { return value; }
        /** The logged-in user. */
        public boolean isMe() { return me; }
        public String getMedal() { return rank == 1 ? "🥇" : rank == 2 ? "🥈" : "🥉"; }
    }

    /** One line of the location comparison; leader is the index of the highest value, -1 on a tie. */
    public static class DuelRow {
        private final String label;
        private final boolean money;
        private final List<BigDecimal> values;
        private final int leader;

        DuelRow(String label, boolean money, List<BigDecimal> values) {
            this.label = label;
            this.money = money;
            this.values = values;
            BigDecimal max = values.stream().filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
            long atMax = max == null ? 0 : values.stream().filter(v -> v != null && v.compareTo(max) == 0).count();
            this.leader = atMax == 1 ? indexOfValue(values, max) : -1;
        }

        private static int indexOfValue(List<BigDecimal> values, BigDecimal value) {
            for (int i = 0; i < values.size(); i++) {
                if (values.get(i) != null && values.get(i).compareTo(value) == 0) return i;
            }
            return -1;
        }

        public String getLabel() { return label; }
        public boolean isMoney() { return money; }
        public List<BigDecimal> getValues() { return values; }
        public int getLeader() { return leader; }
    }
}
