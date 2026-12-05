package com.nameapp.service;

import com.nameapp.model.*;
import com.nameapp.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

@Service
@Transactional
public class OrderService {

    private final FoodOrderRepository orderRepo;
    private final ItemListRepository itemListRepo;
    private final ItemRepository itemRepo;
    private final UserOrderSelectionRepository selectionRepo;
    private final SelectionItemRepository selectionItemRepo;
    private final PaymentEventRepository paymentEventRepo;

    private static final String UPLOAD_DIR = "uploads/";

    public OrderService(FoodOrderRepository orderRepo,
                        ItemListRepository itemListRepo,
                        ItemRepository itemRepo,
                        UserOrderSelectionRepository selectionRepo,
                        SelectionItemRepository selectionItemRepo,
                        PaymentEventRepository paymentEventRepo) {
        this.orderRepo = orderRepo;
        this.itemListRepo = itemListRepo;
        this.itemRepo = itemRepo;
        this.selectionRepo = selectionRepo;
        this.selectionItemRepo = selectionItemRepo;
        this.paymentEventRepo = paymentEventRepo;
    }

    // ── Orders ────────────────────────────────────────────────────────────────

    public List<FoodOrder> getOpenOrders() {
        return orderRepo.findByStatusNotOrderByOrderDateDesc(FoodOrder.OrderStatus.ARCHIVED);
    }

    public List<FoodOrder> getOpenOrdersByLocation(FoodOrder.Location location) {
        return orderRepo.findByStatusNotAndLocationOrderByOrderDateDesc(FoodOrder.OrderStatus.ARCHIVED, location);
    }

    public List<FoodOrder> getArchivedOrders() {
        return orderRepo.findByStatusOrderByOrderDateDesc(FoodOrder.OrderStatus.ARCHIVED);
    }

    public List<FoodOrder> getArchivedOrdersByLocation(FoodOrder.Location location) {
        return orderRepo.findByStatusAndLocationOrderByOrderDateDesc(FoodOrder.OrderStatus.ARCHIVED, location);
    }

    public Optional<FoodOrder> findOrder(Long id) {
        return orderRepo.findById(id);
    }

    // Creator's most recent order — its PayPal/Wero links pre-fill the create form
    public Optional<FoodOrder> findLastOrderByCreator(AppUser creator) {
        return orderRepo.findTopByCreatorOrderByOrderDateDesc(creator);
    }

    public FoodOrder createOrder(String placeName, LocalDate date, AppUser creator, Long itemListId,
                                 FoodOrder.Location location, String paypalLink, String weroLink,
                                 String paidByName, FoodOrder.OrderType orderType, BigDecimal splitTotal) {
        FoodOrder order = new FoodOrder();
        order.setPlaceName(placeName);
        order.setOrderDate(date);
        order.setCreator(creator);
        order.setStatus(FoodOrder.OrderStatus.OPEN);
        order.setTipAmount(BigDecimal.ZERO);
        order.setLocation(location);
        order.setOrderType(orderType != null ? orderType : FoodOrder.OrderType.ITEMS);
        if (order.isSplitOrder()) {
            order.setSplitTotal(positiveOrNull(splitTotal));
        } else if (itemListId != null) {
            itemListRepo.findById(itemListId).ifPresent(order::setItemList);
        }
        order.setPaypalLink(paypalLink != null && !paypalLink.isBlank() ? paypalLink.trim() : null);
        order.setWeroLink(weroLink != null && !weroLink.isBlank() ? weroLink.trim() : null);
        order.setPaidByName(paidByName != null && !paidByName.isBlank() ? paidByName.trim() : null);

        return orderRepo.save(order);
    }

    public void updateOrder(Long orderId, String placeName, LocalDate date, BigDecimal tip,
                            String paypalLink, String weroLink, FoodOrder.Location location,
                            String paidByName, BigDecimal splitTotal) {
        orderRepo.findById(orderId).ifPresent(order -> {
            order.setPlaceName(placeName);
            order.setOrderDate(date);
            if (order.isSplitOrder()) {
                // No tip on split orders: everything is part of the total amount
                order.setTipAmount(BigDecimal.ZERO);
                BigDecimal newTotal = positiveOrNull(splitTotal);
                // Once closed, the total can be changed but no longer removed
                boolean closed = order.getStatus() == FoodOrder.OrderStatus.CLOSED
                        || order.getStatus() == FoodOrder.OrderStatus.ARCHIVED;
                if (newTotal != null || !closed) {
                    order.setSplitTotal(newTotal);
                }
            } else {
                order.setTipAmount(tip != null ? tip : BigDecimal.ZERO);
            }
            order.setPaypalLink(paypalLink != null && !paypalLink.isBlank() ? paypalLink.trim() : null);
            order.setWeroLink(weroLink != null && !weroLink.isBlank() ? weroLink.trim() : null);
            order.setLocation(location);
            order.setPaidByName(paidByName != null && !paidByName.isBlank() ? paidByName.trim() : null);
            orderRepo.save(order);
        });
    }

    public void closeOrder(Long orderId) {
        orderRepo.findById(orderId).ifPresent(order -> {
            order.setStatus(FoodOrder.OrderStatus.CLOSED);
            orderRepo.save(order);
        });
    }

    public void archiveOrder(Long orderId) {
        orderRepo.findById(orderId).ifPresent(order -> {
            order.setStatus(FoodOrder.OrderStatus.ARCHIVED);
            orderRepo.save(order);
        });
    }

    public void reopenOrder(Long orderId) {
        orderRepo.findById(orderId).ifPresent(order -> {
            order.setStatus(FoodOrder.OrderStatus.OPEN);
            order.setOrderedByContact(null);
            orderRepo.save(order);
        });
    }

    private static BigDecimal positiveOrNull(BigDecimal amount) {
        return amount != null && amount.compareTo(BigDecimal.ZERO) > 0 ? amount : null;
    }

    // ── Item Lists ────────────────────────────────────────────────────────────

    public List<ItemList> getItemListsForUser(AppUser user) {
        return itemListRepo.findByCreator(user);
    }

    public ItemList createItemList(String name, AppUser creator, boolean visible) {
        ItemList list = new ItemList();
        list.setName(name);
        list.setCreator(creator);
        list.setVisible(visible);
        return itemListRepo.save(list);
    }

    public Optional<ItemList> findItemList(Long id) {
        return itemListRepo.findById(id);
    }

    public void setItemListVisible(Long listId, boolean visible) {
        itemListRepo.findById(listId).ifPresent(list -> {
            list.setVisible(visible);
            itemListRepo.save(list);
        });
    }

    // ── Items ─────────────────────────────────────────────────────────────────

    public Item addItem(Long itemListId, String name, BigDecimal price, String description,
                        Collection<DayOfWeek> days, Long categoryId,
                        String imageUrl, MultipartFile imageFile) throws IOException {
        ItemList list = itemListRepo.findById(itemListId)
                .orElseThrow(() -> new IllegalArgumentException("ItemList not found"));

        Item item = new Item();
        item.setName(name.trim());
        item.setPrice(price);
        item.setDescription(blankToNull(description));
        item.setAvailableDaySet(days);
        item.setItemList(list);
        item.setCategory(categoryOf(list, categoryId));

        // Handle image: file upload takes priority over URL
        if (imageFile != null && !imageFile.isEmpty()) {
            String filename = UUID.randomUUID() + "_" + imageFile.getOriginalFilename();
            Path uploadPath = Paths.get(UPLOAD_DIR);
            Files.createDirectories(uploadPath);
            Files.copy(imageFile.getInputStream(), uploadPath.resolve(filename),
                    StandardCopyOption.REPLACE_EXISTING);
            item.setImageUrl("/uploads/" + filename);
        } else if (imageUrl != null && !imageUrl.isBlank()) {
            item.setImageUrl(imageUrl.trim());
        }

        return itemRepo.save(item);
    }

    /** An item read from a scanned menu, after the user reviewed it. */
    public static class NewItem {
        private final String name;
        private final BigDecimal price;
        private final String description;
        private final Collection<DayOfWeek> days;
        private final ItemCategory category;

        public NewItem(String name, BigDecimal price, String description, Collection<DayOfWeek> days,
                       ItemCategory category) {
            this.name = name;
            this.price = price;
            this.description = description;
            this.days = days;
            this.category = category;
        }

        public String getName() { return name; }
        public ItemCategory getCategory() { return category; }
    }

    /** Adds several items at once (menu import); returns how many were added. */
    public int addItems(Long itemListId, List<NewItem> newItems) {
        ItemList list = itemListRepo.findById(itemListId)
                .orElseThrow(() -> new IllegalArgumentException("ItemList not found"));
        for (NewItem n : newItems) {
            Item item = new Item();
            item.setName(n.name.trim());
            item.setPrice(n.price);
            item.setDescription(blankToNull(n.description));
            item.setAvailableDaySet(n.days);
            item.setItemList(list);
            // Only a category of this list (the import creates them before the items)
            item.setCategory(n.category != null ? categoryOf(list, n.category.getId()) : null);
            list.getItems().add(item);
        }
        itemListRepo.save(list);
        return newItems.size();
    }

    // The list's category with this id; null for none or one of another list
    private static ItemCategory categoryOf(ItemList list, Long categoryId) {
        if (categoryId == null) return null;
        return list.getCategories().stream()
                .filter(c -> c.getId().equals(categoryId))
                .findFirst().orElse(null);
    }

    // Optional text fields (description): trimmed, empty → null, at most the column's 500 characters
    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) return null;
        String trimmed = value.trim();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500).trim();
    }

    public boolean canDeleteItem(Long itemId) {
        return selectionItemRepo.findAll().stream()
                .noneMatch(si -> si.getItem().getId().equals(itemId));
    }

    public void deleteItem(Long itemId) {
        if (!canDeleteItem(itemId)) {
            throw new IllegalStateException("Item is already ordered and cannot be deleted.");
        }
        itemRepo.deleteById(itemId);
    }

    // ── Selections ────────────────────────────────────────────────────────────

    public UserOrderSelection getOrCreateSelection(FoodOrder order, AppUser user) {
        return selectionRepo.findByOrderAndUser(order, user).orElseGet(() -> {
            UserOrderSelection sel = new UserOrderSelection();
            sel.setOrder(order);
            sel.setUser(user);
            return selectionRepo.save(sel);
        });
    }

    public void saveSelection(Long orderId, AppUser user, Map<Long, Integer> itemQuantities) {
        FoodOrder order = orderRepo.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));

        boolean hasItems = itemQuantities.values().stream().anyMatch(qty -> qty > 0);

        // If all quantities are zero, remove the selection entirely
        selectionRepo.findByOrderAndUser(order, user).ifPresent(existing -> {
            if (!hasItems) {
                selectionRepo.delete(existing);
            }
        });

        if (!hasItems) return;

        UserOrderSelection selection = getOrCreateSelection(order, user);

        // Clear existing items
        selection.getItems().clear();
        selectionRepo.save(selection);

        // Add new items
        for (Map.Entry<Long, Integer> entry : itemQuantities.entrySet()) {
            if (entry.getValue() > 0) {
                Item item = itemRepo.findById(entry.getKey())
                        .orElseThrow(() -> new IllegalArgumentException("Item not found"));
                SelectionItem si = new SelectionItem();
                si.setSelection(selection);
                si.setItem(item);
                si.setQuantity(entry.getValue());
                selection.getItems().add(si);
            }
        }
        selectionRepo.save(selection);
    }

    // ── Split orders: join / leave ────────────────────────────────────────────

    public void joinSplitOrder(Long orderId, AppUser user) {
        orderRepo.findById(orderId).ifPresent(order -> {
            if (order.isSplitOrder() && order.getStatus() == FoodOrder.OrderStatus.OPEN) {
                getOrCreateSelection(order, user);
            }
        });
    }

    public void leaveSplitOrder(Long orderId, AppUser user) {
        orderRepo.findById(orderId).ifPresent(order -> {
            if (order.isSplitOrder() && order.getStatus() == FoodOrder.OrderStatus.OPEN) {
                selectionRepo.findByOrderAndUser(order, user).ifPresent(selectionRepo::delete);
            }
        });
    }

    // Every change of the payment status is also recorded as a PaymentEvent (who, when,
    // how much, how) for the list of last transactions. Repeated clicks that change
    // nothing are not recorded.

    /** Only called for the participant's own selection (checked by the controller). */
    public void markSelfPaid(Long selectionId, UserOrderSelection.PaymentMethod method) {
        selectionRepo.findById(selectionId).ifPresent(sel -> {
            boolean changed = !sel.isPaid() || sel.getPaymentMethod() != method;
            sel.setPaid(true);
            sel.setPaymentMethod(method);
            selectionRepo.save(sel);
            if (changed) recordPaymentEvent(sel, PaymentEvent.Action.PAID, sel.getUser().getName(), method);
        });
    }

    /** Only called by the order's creator (checked by the controller). */
    public void markPaidByOwner(Long selectionId, UserOrderSelection.PaymentMethod method) {
        selectionRepo.findById(selectionId).ifPresent(sel -> {
            boolean changed = !sel.isMarkedPaidByOwner() || sel.getPaymentMethod() != method;
            sel.setMarkedPaidByOwner(true);
            sel.setPaymentMethod(method);
            selectionRepo.save(sel);
            if (changed) recordPaymentEvent(sel, PaymentEvent.Action.PAID_BY_OWNER,
                    sel.getOrder().getCreator().getName(), method);
        });
    }

    /** Only called by the order's creator (checked by the controller). */
    public void unmarkPaidByOwner(Long selectionId) {
        selectionRepo.findById(selectionId).ifPresent(sel -> {
            boolean wasPaid = sel.isPaid() || sel.isMarkedPaidByOwner();
            UserOrderSelection.PaymentMethod previous = sel.getPaymentMethod();
            sel.setMarkedPaidByOwner(false);
            sel.setPaid(false);
            sel.setPaymentMethod(null);
            selectionRepo.save(sel);
            if (wasPaid) recordPaymentEvent(sel, PaymentEvent.Action.UNDONE_BY_OWNER,
                    sel.getOrder().getCreator().getName(), previous);
        });
    }

    private void recordPaymentEvent(UserOrderSelection sel, PaymentEvent.Action action, String markedBy,
                                    UserOrderSelection.PaymentMethod method) {
        FoodOrder order = sel.getOrder();
        BigDecimal amount = sel.getSubtotal().add(getPerPersonCharge(order));
        paymentEventRepo.save(new PaymentEvent(sel, action, markedBy, getPayee(order), amount, method));
    }

    public List<UserOrderSelection> getSelectionsForOrder(FoodOrder order) {
        return selectionRepo.findByOrder(order);
    }

    public Optional<UserOrderSelection> findSelection(Long id) {
        return selectionRepo.findById(id);
    }

    // ── Cost calculations ─────────────────────────────────────────────────────

    public BigDecimal getTotalForOrder(FoodOrder order) {
        return selectionRepo.findByOrder(order).stream()
                .map(UserOrderSelection::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTipPerPerson(FoodOrder order) {
        List<UserOrderSelection> selections = selectionRepo.findByOrder(order);
        long count = selections.stream()
                .filter(s -> !s.getItems().isEmpty())
                .count();
        if (count == 0 || order.getTipAmount() == null
                || order.getTipAmount().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        return order.getTipAmount().divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
    }

    /**
     * Whether a selection counts as a participant who has to pay: on item orders
     * only with at least one item, on split orders everyone who joined.
     */
    public boolean isParticipant(UserOrderSelection selection) {
        return selection.getOrder().isSplitOrder() || !selection.getItems().isEmpty();
    }

    /**
     * Split orders: total amount divided by the number of participants, rounded up
     * to the cent so the person who paid never ends up short. Null if no total is
     * set yet or nobody has joined. While the order is open this is the maximum
     * share — it drops with every person who joins.
     */
    public BigDecimal getSplitShare(FoodOrder order) {
        if (!order.isSplitOrder() || order.getSplitTotal() == null) return null;
        long count = selectionRepo.findByOrder(order).size();
        if (count == 0) return null;
        return order.getSplitTotal().divide(BigDecimal.valueOf(count), 2, RoundingMode.UP);
    }

    /**
     * Amount every participant pays on top of their own items: the tip share on
     * item orders, the cost share on split orders (which have no items).
     */
    public BigDecimal getPerPersonCharge(FoodOrder order) {
        if (order.isSplitOrder()) {
            BigDecimal share = getSplitShare(order);
            return share != null ? share : BigDecimal.ZERO;
        }
        return getTipPerPerson(order);
    }

    public BigDecimal getTotalWithTipForUser(FoodOrder order, AppUser user) {
        Optional<UserOrderSelection> sel = selectionRepo.findByOrderAndUser(order, user);
        if (sel.isEmpty() || !isParticipant(sel.get())) return BigDecimal.ZERO;
        return sel.get().getSubtotal().add(getPerPersonCharge(order));
    }

    // ── Open debts: what a user still owes others ─────────────────────────────

    /** A closed order the user still has to pay for: the amount and whom to pay. */
    public static class OpenDebt {
        private final FoodOrder order;
        private final BigDecimal amount;
        private final String payee;

        public OpenDebt(FoodOrder order, BigDecimal amount, String payee) {
            this.order = order;
            this.amount = amount;
            this.payee = payee;
        }

        public FoodOrder getOrder() { return order; }
        public BigDecimal getAmount() { return amount; }
        public String getPayee() { return payee; }
    }

    /**
     * Closed orders the user takes part in but hasn't paid for yet (and the creator
     * hasn't marked as paid either), newest first. Orders the user advanced the
     * money for themselves are left out — nobody owes themselves. Archived orders
     * don't count, since participants can no longer mark them as paid.
     */
    public List<OpenDebt> getOpenDebts(AppUser user) {
        List<OpenDebt> debts = new ArrayList<>();
        for (UserOrderSelection sel : selectionRepo.findByUserAndOrder_Status(user, FoodOrder.OrderStatus.CLOSED)) {
            if (sel.isPaid() || sel.isMarkedPaidByOwner() || !isParticipant(sel)) continue;
            FoodOrder order = sel.getOrder();
            String payee = getPayee(order);
            if (payee.equalsIgnoreCase(user.getName())) continue;
            debts.add(new OpenDebt(order, sel.getSubtotal().add(getPerPersonCharge(order)), payee));
        }
        debts.sort(Comparator.comparing((OpenDebt d) -> d.getOrder().getOrderDate()).reversed());
        return debts;
    }

    public static BigDecimal totalOf(List<OpenDebt> debts) {
        return debts.stream().map(OpenDebt::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Who gets the money: the person who advanced it, or the creator if nobody is set. */
    public static String getPayee(FoodOrder order) {
        String paidBy = order.getPaidByName();
        return paidBy != null && !paidBy.isBlank() ? paidBy.trim() : order.getCreator().getName();
    }

    /** Only called for the participant's own selection (checked by the controller). */
    public void unpaySelf(Long selectionId) {
        selectionRepo.findById(selectionId).ifPresent(sel -> {
            boolean wasPaid = sel.isPaid();
            UserOrderSelection.PaymentMethod previous = sel.getPaymentMethod();
            sel.setPaid(false);
            sel.setPaymentMethod(null);
            selectionRepo.save(sel);
            if (wasPaid) recordPaymentEvent(sel, PaymentEvent.Action.UNDONE, sel.getUser().getName(), previous);
        });
    }

    public List<ItemList> getAllItemLists() {
        return itemListRepo.findAll();
    }

    // Lists offered when creating a new order (hidden ones are excluded).
    public List<ItemList> getVisibleItemLists() {
        return itemListRepo.findByVisibleTrueOrderByIdDesc();
    }

    // All lists including hidden ones — for the hidden item-list admin page.
    public List<ItemList> getAllItemListsNewestFirst() {
        return itemListRepo.findAllByOrderByIdDesc();
    }

    public void updateItem(Long itemId, String name, BigDecimal price, String description,
                           Collection<DayOfWeek> days, Long categoryId,
                           String imageUrl, MultipartFile imageFile) throws IOException {
        itemRepo.findById(itemId).ifPresent(item -> {
            item.setName(name.trim());
            item.setPrice(price);
            item.setDescription(blankToNull(description));
            item.setAvailableDaySet(days);
            item.setCategory(categoryOf(item.getItemList(), categoryId));
            try {
                if (imageFile != null && !imageFile.isEmpty()) {
                    String filename = UUID.randomUUID() + "_" + imageFile.getOriginalFilename();
                    Path uploadPath = Paths.get(UPLOAD_DIR);
                    Files.createDirectories(uploadPath);
                    Files.copy(imageFile.getInputStream(), uploadPath.resolve(filename),
                            StandardCopyOption.REPLACE_EXISTING);
                    item.setImageUrl("/uploads/" + filename);
                } else if (imageUrl != null && !imageUrl.isBlank()) {
                    item.setImageUrl(imageUrl.trim());
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            itemRepo.save(item);
        });
    }

    public Optional<Item> findItem(Long itemId) {
        return itemRepo.findById(itemId);
    }

    public void renameItemList(Long listId, String newName) {
        itemListRepo.findById(listId).ifPresent(list -> {
            list.setName(newName.trim());
            itemListRepo.save(list);
        });
    }

    public void markAsOrdered(Long orderId, String contactName) {
        orderRepo.findById(orderId).ifPresent(order -> {
            order.setStatus(FoodOrder.OrderStatus.ORDERED);
            order.setOrderedByContact(contactName.trim());
            orderRepo.save(order);
        });
    }
}
