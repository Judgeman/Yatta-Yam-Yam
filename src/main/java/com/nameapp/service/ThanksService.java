package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.OrderThanks;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.AppUserRepository;
import com.nameapp.repository.OrderThanksRepository;
import com.nameapp.repository.UserOrderSelectionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * "Say thanks": whoever ate along thanks the people who did the work for an order:
 * the creator, whoever phoned it through and whoever advanced the money, each once.
 * Once per person and order, from the moment the order is placed.
 *
 * The people thanked find a card on the dashboard ("Anna, Ben and 3 others say thank
 * you for Pizza Palace") until they close it, at most CARD_DAYS days. Wrapped counts
 * the thanks of the year.
 */
@Service
@Transactional
public class ThanksService {

    /** How long thanks stay on the dashboard card if it isn't closed. */
    static final int CARD_DAYS = 14;

    private final OrderThanksRepository thanksRepo;
    private final UserOrderSelectionRepository selectionRepo;
    private final AppUserRepository userRepo;
    private final OrderService orderService;

    public ThanksService(OrderThanksRepository thanksRepo, UserOrderSelectionRepository selectionRepo,
                         AppUserRepository userRepo, OrderService orderService) {
        this.thanksRepo = thanksRepo;
        this.selectionRepo = selectionRepo;
        this.userRepo = userRepo;
        this.orderService = orderService;
    }

    // ── Who is thanked ────────────────────────────────────────────────────────

    /**
     * Who did the work: the creator, whoever phoned the order through (FoodOrder.caller)
     * and whoever is "Paid by" (the same payee as for the open payments). Names, each
     * only once, in that order.
     */
    public static List<String> recipientsOf(FoodOrder order) {
        List<String> names = new ArrayList<>();
        addOnce(names, order.getCreator().getName());
        if (order.getCaller() != null) addOnce(names, order.getCaller().getName());
        addOnce(names, OrderService.getPayee(order));
        return names;
    }

    private static void addOnce(List<String> names, String name) {
        if (names.stream().noneMatch(n -> n.equalsIgnoreCase(name))) names.add(name);
    }

    /** The people the user would thank: everyone who did the work except the user. */
    public static List<String> recipientsFor(FoodOrder order, AppUser user) {
        return recipientsOf(order).stream()
                .filter(name -> !name.equalsIgnoreCase(user.getName()))
                .collect(Collectors.toList());
    }

    /** Whether thanks for this order are meant for the user. */
    public static boolean isRecipient(FoodOrder order, AppUser user) {
        return recipientsOf(order).stream().anyMatch(name -> name.equalsIgnoreCase(user.getName()));
    }

    /** "Otto", "Otto and Nik", "Otto, Paula and Nik". */
    public static String namesLabel(List<String> names) {
        if (names.isEmpty()) return "";
        if (names.size() == 1) return names.get(0);
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    // ── Saying thanks ─────────────────────────────────────────────────────────

    /**
     * Whether the user may say thanks: they ate along (OrderService.isParticipant),
     * the order has been placed (ordered, closed or archived), and someone other than
     * themselves did the work.
     */
    public boolean mayThank(FoodOrder order, UserOrderSelection mySelection, AppUser user) {
        if (order.getStatus() == FoodOrder.OrderStatus.OPEN) return false;
        if (mySelection == null || !orderService.isParticipant(mySelection)) return false;
        return !recipientsFor(order, user).isEmpty();
    }

    public boolean hasThanked(FoodOrder order, AppUser user) {
        return thanksRepo.existsByOrderAndUser(order, user);
    }

    /** Says thanks if the user may and hasn't yet. Whether a new thanks was saved. */
    public boolean thank(FoodOrder order, AppUser user) {
        UserOrderSelection mine = selectionRepo.findByOrderAndUser(order, user).orElse(null);
        if (!mayThank(order, mine, user) || hasThanked(order, user)) return false;
        thanksRepo.save(new OrderThanks(order, user));
        return true;
    }

    /** Ids of everyone who said thanks for the order (🙏 next to their name). */
    public Set<Long> thankerIds(FoodOrder order) {
        return thanksRepo.findByOrderOrderByCreatedAtAscIdAsc(order).stream()
                .map(t -> t.getUser().getId())
                .collect(Collectors.toSet());
    }

    // ── The card on the dashboard ─────────────────────────────────────────────

    /**
     * Thanks the user hasn't seen yet, per order, the order with the newest thanks
     * first: said for the user's work (see isRecipient) by someone else, after the
     * card was last closed and at most CARD_DAYS days ago.
     */
    @Transactional(readOnly = true)
    public List<ThanksGroup> unseenFor(AppUser user, LocalDateTime now) {
        LocalDateTime since = now.minusDays(CARD_DAYS);
        if (user.getThanksSeenAt() != null && user.getThanksSeenAt().isAfter(since)) since = user.getThanksSeenAt();

        Map<Long, ThanksGroup> groups = new LinkedHashMap<>();
        for (OrderThanks t : thanksRepo.findByCreatedAtAfterOrderByCreatedAtAscIdAsc(since)) {
            if (t.getUser().getId().equals(user.getId()) || !isRecipient(t.getOrder(), user)) continue;
            groups.computeIfAbsent(t.getOrder().getId(), id -> new ThanksGroup(t.getOrder()))
                    .add(t.getUser().getName(), t.getCreatedAt());
        }
        List<ThanksGroup> result = new ArrayList<>(groups.values());
        result.sort(Comparator.comparing(ThanksGroup::getLatest).reversed());
        return result;
    }

    /** Closes the card: thanks said until now are seen. */
    public void markSeen(AppUser user, LocalDateTime now) {
        user.setThanksSeenAt(now);
        userRepo.save(user);
    }

    /** All thanks the user ever got for their work (the personal overview). */
    @Transactional(readOnly = true)
    public long countReceived(AppUser user) {
        return thanksRepo.findAll().stream()
                .filter(t -> !t.getUser().getId().equals(user.getId()))
                .filter(t -> isRecipient(t.getOrder(), user))
                .count();
    }

    /** The thanks for one order on the dashboard card. */
    public static class ThanksGroup {
        private final FoodOrder order;
        private final List<String> names = new ArrayList<>();
        private LocalDateTime latest;

        ThanksGroup(FoodOrder order) {
            this.order = order;
        }

        void add(String name, LocalDateTime at) {
            names.add(name);
            if (latest == null || at.isAfter(latest)) latest = at;
        }

        public FoodOrder getOrder() { return order; }
        public List<String> getNames() { return names; }
        public LocalDateTime getLatest() { return latest; }

        /** "Anna", "Anna and Ben", "Anna, Ben and Carl", "Anna, Ben and 3 others". */
        public String getNamesLabel() {
            if (names.size() <= 3) return namesLabel(names);
            int others = names.size() - 2;
            return names.get(0) + ", " + names.get(1) + " and " + others + " others";
        }
    }
}
