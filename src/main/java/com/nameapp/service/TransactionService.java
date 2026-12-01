package com.nameapp.service;

import com.nameapp.model.FoodOrder;
import com.nameapp.model.PaymentEvent;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.PaymentEventRepository;
import com.nameapp.repository.UserOrderSelectionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Data for the hidden page /orders/last-transactions: who marked which share as paid
 * (or took it back), when, how much and how, newest first. A share marked as paid
 * doesn't always mean the money arrived, so whoever receives it can check every
 * marking against PayPal, Wero or the cash box. Nothing here changes any data.
 */
@Service
@Transactional(readOnly = true)
public class TransactionService {

    /** Periods offered on the page, in days; 0 = everything */
    public static final List<Integer> PERIODS = List.of(7, 30, 90, 365, 0);
    public static final int DEFAULT_DAYS = 30;

    private final PaymentEventRepository eventRepo;
    private final UserOrderSelectionRepository selectionRepo;
    private final OrderService orderService;

    public TransactionService(PaymentEventRepository eventRepo, UserOrderSelectionRepository selectionRepo,
                              OrderService orderService) {
        this.eventRepo = eventRepo;
        this.selectionRepo = selectionRepo;
        this.orderService = orderService;
    }

    /**
     * Payment events of the last {@code days} days (0 = all), plus shares that were marked
     * as paid before events were recorded and whose order is still closed. Shares of the
     * payee themselves are left out (nobody pays themselves). {@code payee} and
     * {@code method} narrow the list when set.
     */
    public Transactions getTransactions(int days, String payee, UserOrderSelection.PaymentMethod method) {
        List<PaymentEvent> events = days > 0
                ? eventRepo.findByCreatedAtAfterOrderByCreatedAtDescIdDesc(LocalDateTime.now().minusDays(days))
                : eventRepo.findAllByOrderByCreatedAtDescIdDesc();

        Set<String> payees = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (payee != null) payees.add(payee);

        // Newest first, so the first event of a share is its current state. Every later
        // event of a share is newer and therefore also within the period.
        Set<Long> seen = new HashSet<>();
        List<Transaction> transactions = new ArrayList<>();
        for (PaymentEvent event : events) {
            boolean latest = seen.add(event.getSelectionId());
            if (event.getParticipant().equalsIgnoreCase(event.getPayee())) continue;
            payees.add(event.getPayee());
            if (matches(event.getPayee(), event.getMethod(), payee, method)) {
                transactions.add(new Transaction(event, latest));
            }
        }

        Set<Long> tracked = new HashSet<>(eventRepo.findDistinctSelectionIds());
        Map<Long, BigDecimal> perPersonCharge = new HashMap<>();
        List<Untracked> untracked = new ArrayList<>();
        for (UserOrderSelection sel : selectionRepo.findByPaidTrueOrMarkedPaidByOwnerTrue()) {
            FoodOrder order = sel.getOrder();
            if (order.getStatus() != FoodOrder.OrderStatus.CLOSED || tracked.contains(sel.getId())
                    || !orderService.isParticipant(sel)) continue;
            String selPayee = OrderService.getPayee(order);
            if (sel.getUser().getName().equalsIgnoreCase(selPayee)) continue;
            payees.add(selPayee);
            if (!matches(selPayee, sel.getPaymentMethod(), payee, method)) continue;
            BigDecimal charge = perPersonCharge.computeIfAbsent(order.getId(),
                    id -> orderService.getPerPersonCharge(order));
            untracked.add(new Untracked(sel, selPayee, sel.getSubtotal().add(charge)));
        }
        untracked.sort(Comparator.comparing((Untracked u) -> u.getOrder().getOrderDate()).reversed()
                .thenComparing(Comparator.comparing((Untracked u) -> u.getOrder().getId()).reversed())
                .thenComparing(Untracked::getParticipant, String.CASE_INSENSITIVE_ORDER));

        return new Transactions(transactions, untracked, new ArrayList<>(payees));
    }

    private static boolean matches(String eventPayee, UserOrderSelection.PaymentMethod eventMethod,
                                   String payee, UserOrderSelection.PaymentMethod method) {
        return (payee == null || payee.equalsIgnoreCase(eventPayee))
                && (method == null || method == eventMethod);
    }

    // ── View objects ──────────────────────────────────────────────────────────

    public static class Transactions {
        private final List<Transaction> transactions;
        private final List<Untracked> untracked;
        private final List<String> payees;
        private final Map<UserOrderSelection.PaymentMethod, Total> totalsByMethod = new LinkedHashMap<>();
        private final Total total = new Total();

        Transactions(List<Transaction> transactions, List<Untracked> untracked, List<String> payees) {
            this.transactions = transactions;
            this.untracked = untracked;
            this.payees = payees;
            for (Transaction t : transactions) {
                if (!t.isStillPaid()) continue;
                total.add(t.getEvent().getAmount());
                if (t.getEvent().getMethod() != null) {
                    totalsByMethod.computeIfAbsent(t.getEvent().getMethod(), m -> new Total())
                            .add(t.getEvent().getAmount());
                }
            }
        }

        public List<Transaction> getTransactions() { return transactions; }
        public List<Untracked> getUntracked() { return untracked; }
        /** Everyone who received money in the period, for the filter */
        public List<String> getPayees() { return payees; }
        /** Markings in the list that are still in place, by payment method */
        public Map<UserOrderSelection.PaymentMethod, Total> getTotalsByMethod() { return totalsByMethod; }
        public Total getTotal() { return total; }
    }

    /** Count and sum of markings as paid that are still in place. */
    public static class Total {
        private int count;
        private BigDecimal amount = BigDecimal.ZERO;

        void add(BigDecimal value) {
            count++;
            amount = amount.add(value);
        }

        public int getCount() { return count; }
        public BigDecimal getAmount() { return amount; }
    }

    /** One payment event; {@code latest} is false if the share changed again later. */
    public static class Transaction {
        private final PaymentEvent event;
        private final boolean latest;

        Transaction(PaymentEvent event, boolean latest) {
            this.event = event;
            this.latest = latest;
        }

        public PaymentEvent getEvent() { return event; }
        public boolean isLatest() { return latest; }
        /** Marked as paid and not taken back since */
        public boolean isStillPaid() { return event.getAction().isPaid() && latest; }
        /** Marked as paid, but taken back (or changed) later */
        public boolean isChangedLater() { return event.getAction().isPaid() && !latest; }
    }

    /** A share marked as paid before payment events were recorded: there is no time. */
    public static class Untracked {
        private final FoodOrder order;
        private final String participant;
        private final String payee;
        private final String markedBy;
        private final boolean byOwner;
        private final BigDecimal amount;
        private final UserOrderSelection.PaymentMethod method;

        Untracked(UserOrderSelection sel, String payee, BigDecimal amount) {
            this.order = sel.getOrder();
            this.participant = sel.getUser().getName();
            this.payee = payee;
            this.byOwner = sel.isMarkedPaidByOwner();
            this.markedBy = byOwner ? order.getCreator().getName() : participant;
            this.amount = amount;
            this.method = sel.getPaymentMethod();
        }

        public FoodOrder getOrder() { return order; }
        public String getParticipant() { return participant; }
        public String getPayee() { return payee; }
        public String getMarkedBy() { return markedBy; }
        public boolean isByOwner() { return byOwner; }
        public BigDecimal getAmount() { return amount; }
        public UserOrderSelection.PaymentMethod getMethod() { return method; }
    }
}
