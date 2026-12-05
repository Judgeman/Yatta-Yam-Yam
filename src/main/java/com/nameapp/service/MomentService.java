package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.PaymentEvent;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.AppUserRepository;
import com.nameapp.repository.PaymentEventRepository;
import com.nameapp.repository.UserOrderSelectionRepository;
import com.nameapp.service.WrappedService.Ranked;
import com.nameapp.service.WrappedService.Tally;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * Small personal moments, each one rare and earned:
 * <ul>
 *   <li><b>Milestones:</b> the 1st, 10th, 25th, 50th, 100th … order someone takes part in
 *       is celebrated right after they join it, with how it all started.</li>
 *   <li><b>Anniversary:</b> a year (or more) after someone joined Yatta-Yam-Yam, the
 *       dashboard shows a card with their story so far.</li>
 *   <li><b>Paid back:</b> once everybody has paid for a closed order, its creator and
 *       whoever advanced the money get a little celebration on the order page.</li>
 * </ul>
 * Milestones and anniversaries never mention what anybody spent: they are meant to
 * feel good. Each has a preview (see /links) to try it out on any day.
 */
@Service
@Transactional
public class MomentService {

    /** The orders that are celebrated; after the last one every 250th. */
    static final int[] MILESTONES = {1, 10, 25, 50, 100, 150, 200, 250, 300, 400, 500, 750, 1000};

    /** The anniversary card shows on the day and the six days after it. */
    static final int ANNIVERSARY_DAYS = 7;

    /** "Everyone has paid you back" only celebrates payments of the last two weeks, not old orders. */
    static final int PAID_BACK_DAYS = 14;

    private final UserOrderSelectionRepository selectionRepo;
    private final PaymentEventRepository paymentEventRepo;
    private final AppUserRepository userRepo;
    private final OrderService orderService;

    public MomentService(UserOrderSelectionRepository selectionRepo, PaymentEventRepository paymentEventRepo,
                         AppUserRepository userRepo, OrderService orderService) {
        this.selectionRepo = selectionRepo;
        this.paymentEventRepo = paymentEventRepo;
        this.userRepo = userRepo;
        this.orderService = orderService;
    }

    // ── Milestones ────────────────────────────────────────────────────────────

    public static boolean isMilestone(int count) {
        for (int m : MILESTONES) {
            if (m == count) return true;
        }
        int last = MILESTONES[MILESTONES.length - 1];
        return count > last && count % 250 == 0;
    }

    /** "1st", "2nd", "3rd", "11th", "22nd", "100th". */
    public static String ordinal(int n) {
        int lastTwo = n % 100;
        if (lastTwo >= 11 && lastTwo <= 13) return n + "th";
        switch (n % 10) {
            case 1: return n + "st";
            case 2: return n + "nd";
            case 3: return n + "rd";
            default: return n + "th";
        }
    }

    /**
     * Call right after the user joined an order (their first dish in it, or a cost
     * split): the number of orders they now take part in if that is a milestone not
     * celebrated before, else 0. A milestone returned is remembered as celebrated, so
     * taking every dish out and back in doesn't celebrate it again.
     */
    public int celebrateMilestone(AppUser user) {
        int count = participations(user).size();
        if (!isMilestone(count) || count <= user.getMilestoneCelebrated()) return 0;
        user.setMilestoneCelebrated(count);
        userRepo.save(user);
        return count;
    }

    /** The milestone with the user's story so far, for the celebration. */
    @Transactional(readOnly = true)
    public Milestone milestone(AppUser user, int count) {
        return new Milestone(count, journey(user));
    }

    // ── The story so far ──────────────────────────────────────────────────────

    /** Orders the user took part in (any status), oldest first. */
    private List<UserOrderSelection> participations(AppUser user) {
        return selectionRepo.findByUser(user).stream()
                .filter(orderService::isParticipant)
                .sorted(Comparator.comparing((UserOrderSelection s) -> s.getOrder().getOrderDate())
                        .thenComparing(s -> s.getOrder().getId(), Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** How it started and what the user likes most, over all orders they took part in. */
    @Transactional(readOnly = true)
    public Journey journey(AppUser user) {
        return journey(participations(user));
    }

    static Journey journey(List<UserOrderSelection> participations) {
        Journey journey = new Journey();
        journey.orderCount = participations.size();
        if (participations.isEmpty()) return journey;

        UserOrderSelection first = participations.get(0);
        journey.firstOrder = first.getOrder();
        // The dish they had most of in their first order (the first one on a tie)
        journey.firstDish = first.getItems().stream()
                .reduce((a, b) -> b.getQuantity() > a.getQuantity() ? b : a)
                .map(si -> si.getItem().getName())
                .orElse(null);

        Tally dishes = new Tally();
        Tally places = new Tally();
        for (UserOrderSelection sel : participations) {
            String place = sel.getOrder().getRestaurantName();
            places.add(place, 1, null);
            for (SelectionItem si : sel.getItems()) {
                dishes.add(si.getItem().getName(), si.getQuantity(), place);
            }
        }
        journey.placeCount = places.size();
        // A favourite needs to have been picked more than once
        Ranked dish = dishes.first();
        if (dish != null && dish.getCount() >= 2) journey.favouriteDish = dish;
        Ranked place = places.first();
        if (place != null && place.getCount() >= 2) journey.favouritePlace = place;
        return journey;
    }

    // ── Anniversary ───────────────────────────────────────────────────────────

    /**
     * The card for the dashboard on the anniversary of the day the user joined (their
     * first login; for people from before that was recorded: their first order) and
     * the six days after it; null on all other days and for people without orders.
     */
    @Transactional(readOnly = true)
    public Anniversary anniversary(AppUser user, LocalDate today) {
        Journey journey = journey(user);
        if (journey.orderCount == 0) return null;
        LocalDate start = user.getRegisteredAt();
        boolean sinceFirstOrder = start == null;
        if (sinceFirstOrder) start = journey.firstOrder.getOrderDate();
        int years = anniversaryYears(start, today);
        return years < 1 ? null : new Anniversary(years, start, start.plusYears(years).equals(today),
                sinceFirstOrder, journey);
    }

    /** The anniversary card as if today were the day (at least one year), to try it out. */
    @Transactional(readOnly = true)
    public Anniversary anniversaryPreview(AppUser user, LocalDate today) {
        Journey journey = journey(user);
        LocalDate start = user.getRegisteredAt();
        boolean sinceFirstOrder = start == null && journey.firstOrder != null;
        if (sinceFirstOrder) start = journey.firstOrder.getOrderDate();
        if (start == null) start = today.minusYears(1);
        int years = Math.max(1, today.getYear() - start.getYear());
        return new Anniversary(years, start, true, sinceFirstOrder, journey);
    }

    /**
     * Full years since start if today is an anniversary of it or one of the six days
     * after one, else 0. Someone who joined on 29 February celebrates on the 28th.
     */
    static int anniversaryYears(LocalDate start, LocalDate today) {
        int years = today.getYear() - start.getYear();
        if (years >= 1 && today.isBefore(start.plusYears(years))) years--;
        if (years < 1) return 0;
        LocalDate day = start.plusYears(years);
        return today.isAfter(day.plusDays(ANNIVERSARY_DAYS - 1)) ? 0 : years;
    }

    // ── Everyone has paid you back ────────────────────────────────────────────

    /**
     * For the creator of a closed order and whoever advanced the money: if everybody
     * who owes that person something has paid (nobody pays themselves, so the payee's
     * own share doesn't count), with the latest payment in the last two weeks.
     * Null otherwise, also for everybody else.
     */
    @Transactional(readOnly = true)
    public PaidBack paidBack(FoodOrder order, List<UserOrderSelection> selections, AppUser viewer,
                             LocalDateTime now) {
        if (order.getStatus() != FoodOrder.OrderStatus.CLOSED) return null;
        String payee = OrderService.getPayee(order);
        boolean viewerIsPayee = payee.equalsIgnoreCase(viewer.getName());
        if (!viewerIsPayee && !order.getCreator().getId().equals(viewer.getId())) return null;

        List<UserOrderSelection> others = selections.stream()
                .filter(orderService::isParticipant)
                .filter(s -> !s.getUser().getName().equalsIgnoreCase(payee))
                .toList();
        if (others.isEmpty() || others.stream().anyMatch(s -> !s.isPaid() && !s.isMarkedPaidByOwner())) return null;

        LocalDateTime lastPayment = paymentEventRepo.findLatestAt(order,
                List.of(PaymentEvent.Action.PAID, PaymentEvent.Action.PAID_BY_OWNER));
        if (lastPayment == null || lastPayment.isBefore(now.minusDays(PAID_BACK_DAYS))) return null;

        return paidBackOf(order, others, payee, viewerIsPayee);
    }

    /** The celebration with the order's figures, whether or not everyone has paid, to try it out. */
    @Transactional(readOnly = true)
    public PaidBack paidBackPreview(FoodOrder order, List<UserOrderSelection> selections, AppUser viewer) {
        String payee = OrderService.getPayee(order);
        List<UserOrderSelection> others = selections.stream()
                .filter(orderService::isParticipant)
                .filter(s -> !s.getUser().getName().equalsIgnoreCase(payee))
                .toList();
        return paidBackOf(order, others, payee, payee.equalsIgnoreCase(viewer.getName()));
    }

    private PaidBack paidBackOf(FoodOrder order, List<UserOrderSelection> others, String payee,
                                boolean viewerIsPayee) {
        BigDecimal charge = orderService.getPerPersonCharge(order);
        BigDecimal amount = others.stream()
                .map(s -> s.getSubtotal().add(charge))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PaidBack(payee, viewerIsPayee, others.size(), amount, order.getCreator().getId());
    }

    // ── Results ───────────────────────────────────────────────────────────────

    /** Someone's orders so far. */
    public static class Journey {
        private int orderCount;
        private FoodOrder firstOrder;
        private String firstDish;
        private int placeCount;
        private Ranked favouriteDish;
        private Ranked favouritePlace;

        public int getOrderCount() { return orderCount; }
        /** The first order they took part in; null without any. */
        public FoodOrder getFirstOrder() { return firstOrder; }
        /** The dish they had most of in it; null for a cost split. */
        public String getFirstDish() { return firstDish; }
        /** Different places they ordered from. */
        public int getPlaceCount() { return placeCount; }
        /** The dish they had most often, if more than once; null otherwise. */
        public Ranked getFavouriteDish() { return favouriteDish; }
        /** The place they ordered from most often, if more than once; null otherwise. */
        public Ranked getFavouritePlace() { return favouritePlace; }
    }

    /** The 10th (25th, …) order, with the story so far. */
    public static class Milestone {
        private final int count;
        private final Journey journey;

        Milestone(int count, Journey journey) {
            this.count = count;
            this.journey = journey;
        }

        public int getCount() { return count; }
        public String getOrdinal() { return ordinal(count); }
        public boolean isFirst() { return count == 1; }
        public Journey getJourney() { return journey; }
    }

    /** A year (or more) with Yatta-Yam-Yam. */
    public static class Anniversary {
        private final int years;
        private final LocalDate since;
        private final boolean onTheDay;
        private final boolean sinceFirstOrder;
        private final Journey journey;

        Anniversary(int years, LocalDate since, boolean onTheDay, boolean sinceFirstOrder, Journey journey) {
            this.years = years;
            this.since = since;
            this.onTheDay = onTheDay;
            this.sinceFirstOrder = sinceFirstOrder;
            this.journey = journey;
        }

        public int getYears() { return years; }
        public LocalDate getSince() { return since; }
        /** Today is the anniversary itself (not one of the days after it). */
        public boolean isOnTheDay() { return onTheDay; }
        /** Counted from the first order (people from before the first login was recorded). */
        public boolean isSinceFirstOrder() { return sinceFirstOrder; }
        public Journey getJourney() { return journey; }
        /** What closing the card is remembered for in the browser: this anniversary only. */
        public String getKey() { return since + "+" + years; }
    }

    /** Everyone has paid back: whom, how many people and how much. */
    public static class PaidBack {
        private final String payee;
        private final boolean viewerIsPayee;
        private final int people;
        private final BigDecimal amount;
        private final Long creatorId;

        PaidBack(String payee, boolean viewerIsPayee, int people, BigDecimal amount, Long creatorId) {
            this.payee = payee;
            this.viewerIsPayee = viewerIsPayee;
            this.people = people;
            this.amount = amount;
            this.creatorId = creatorId;
        }

        /** Whether the viewer may archive the order from the celebration (its creator). */
        public boolean isArchivableBy(AppUser viewer) { return creatorId != null && creatorId.equals(viewer.getId()); }

        public String getPayee() { return payee; }
        public boolean isViewerIsPayee() { return viewerIsPayee; }
        public int getPeople() { return people; }
        public BigDecimal getAmount() { return amount; }
    }
}
