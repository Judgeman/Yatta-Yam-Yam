package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.UserOrderSelectionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * "The usual?": on an open order someone hasn't picked anything for yet, the dish
 * they ordered most often from this place before, exactly as they had it (options,
 * comment), offered with one click.
 *
 * A dish counts once per order. On a tie the one they had more recently wins; with
 * every dish only had once it is the one from last time ("Same as last time?"). The
 * dish has to be on the order's menu for its weekday (found by the same item, else by
 * name), with every option it had, so taking it is always possible.
 */
@Service
@Transactional(readOnly = true)
public class UsualDishService {

    private final UserOrderSelectionRepository selectionRepo;

    public UsualDishService(UserOrderSelectionRepository selectionRepo) {
        this.selectionRepo = selectionRepo;
    }

    /**
     * The user's usual dish for this order, as it can be picked on it; null if the
     * order isn't an open item order, the user never ordered from this place before or
     * none of their dishes is on today's menu.
     */
    public Usual findUsual(FoodOrder order, AppUser user, List<Item> menuItems) {
        if (order.getStatus() != FoodOrder.OrderStatus.OPEN || order.isSplitOrder() || order.getItemList() == null) {
            return null;
        }
        List<UserOrderSelection> past = selectionRepo.findByUser(user).stream()
                .filter(s -> !Objects.equals(s.getOrder().getId(), order.getId()))
                .filter(s -> !s.getItems().isEmpty())
                .filter(s -> samePlace(s.getOrder(), order))
                .collect(Collectors.toList());
        DayOfWeek day = order.getOrderDate().getDayOfWeek();
        List<Item> today = menuItems.stream().filter(item -> item.isAvailableOn(day)).collect(Collectors.toList());
        return pick(past, today);
    }

    /** The same restaurant, or the same item list (orders from before restaurants existed). */
    static boolean samePlace(FoodOrder past, FoodOrder order) {
        if (past.getRestaurant() != null && order.getRestaurant() != null
                && Objects.equals(past.getRestaurant().getId(), order.getRestaurant().getId())) {
            return true;
        }
        return past.getItemList() != null && order.getItemList() != null
                && Objects.equals(past.getItemList().getId(), order.getItemList().getId());
    }

    /** The most often (then most recently) had dish of the past selections that is on the menu. */
    static Usual pick(List<UserOrderSelection> past, List<Item> menu) {
        Map<String, Candidate> candidates = new LinkedHashMap<>();
        for (UserOrderSelection sel : past) {
            Set<String> inThisOrder = new HashSet<>();
            LocalDate date = sel.getOrder().getOrderDate();
            for (SelectionItem si : sel.getItems()) {
                String key = keyOf(si);
                Candidate c = candidates.computeIfAbsent(key, k -> new Candidate());
                if (inThisOrder.add(key)) c.orders++;
                if (c.last == null || !date.isBefore(c.last)) {
                    c.last = date;
                    c.example = si;
                }
            }
        }
        return candidates.values().stream()
                .sorted(Comparator.comparingInt((Candidate c) -> c.orders).reversed()
                        .thenComparing(c -> c.last, Comparator.reverseOrder()))
                .map(c -> match(c, menu))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /** Same dish: same name, same options (by name), same comment, case ignored. */
    static String keyOf(SelectionItem si) {
        String options = si.getOptions().stream()
                .map(o -> o.getName().trim().toLowerCase(Locale.ROOT))
                .sorted()
                .collect(Collectors.joining(","));
        String comment = si.getComment() != null ? si.getComment().toLowerCase(Locale.ROOT) : "";
        return si.getItem().getName().trim().toLowerCase(Locale.ROOT) + "\u0000" + options + "\u0000" + comment;
    }

    /** The dish as it can be picked on the menu: same item or same name, every option still there. */
    private static Usual match(Candidate c, List<Item> menu) {
        Item had = c.example.getItem();
        Item item = menu.stream().filter(i -> Objects.equals(i.getId(), had.getId())).findFirst()
                .orElseGet(() -> menu.stream()
                        .filter(i -> i.getName() != null && i.getName().trim().equalsIgnoreCase(had.getName().trim()))
                        .findFirst().orElse(null));
        if (item == null) return null;

        List<ItemOption> options = new ArrayList<>();
        for (ItemOption wanted : c.example.getOptions()) {
            ItemOption found = item.getOptions().stream()
                    .filter(o -> (wanted.getId() != null && wanted.getId().equals(o.getId()))
                            || (o.getName() != null && o.getName().trim().equalsIgnoreCase(wanted.getName().trim())))
                    .findFirst().orElse(null);
            if (found == null) return null;
            if (!options.contains(found)) options.add(found);
        }
        if (item.isChoiceRequired() && options.size() != 1) return null;
        // In the menu's order, as the page lists them
        options.sort(Comparator.comparingInt(item.getOptions()::indexOf));
        return new Usual(item, options, c.example.getComment(), c.orders, c.last);
    }

    private static class Candidate {
        int orders;
        LocalDate last;
        SelectionItem example;
    }

    /** The dish to offer. */
    public static class Usual {
        private final Item item;
        private final List<ItemOption> options;
        private final String comment;
        private final int orders;
        private final LocalDate lastDate;

        Usual(Item item, List<ItemOption> options, String comment, int orders, LocalDate lastDate) {
            this.item = item;
            this.options = options;
            this.comment = comment;
            this.orders = orders;
            this.lastDate = lastDate;
        }

        public Item getItem() { return item; }
        public List<ItemOption> getOptions() { return options; }
        public String getComment() { return comment; }
        /** In how many orders from this place they had it. */
        public int getOrders() { return orders; }
        /** When they had it last. */
        public LocalDate getLastDate() { return lastDate; }
        /** Had in at least two orders: "The usual?"; otherwise "Same as last time?". */
        public boolean isUsual() { return orders >= 2; }

        /** As said on the phone: "Red curry (Chicken)", "Mixed salad + Chicken". */
        public String getDisplayName() {
            if (options.isEmpty()) return item.getName();
            if (item.isChoiceRequired()) {
                return item.getName() + " (" + options.stream().map(ItemOption::getName)
                        .collect(Collectors.joining(", ")) + ")";
            }
            return item.getName() + options.stream().map(o -> " + " + o.getName()).collect(Collectors.joining());
        }

        /** Today's price of one. */
        public BigDecimal getUnitPrice() {
            return options.stream().map(ItemOption::getPrice).reduce(item.getBasePrice(), BigDecimal::add);
        }

        /** The option ids, comma-separated, for the page to tick them. */
        public String getOptionIds() {
            return options.stream().map(o -> String.valueOf(o.getId())).collect(Collectors.joining(","));
        }
    }
}
