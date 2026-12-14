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
import java.util.stream.Collectors;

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

    /** name: optional name of the order ("Christmas order"), shown next to the restaurant. */
    public FoodOrder createOrder(Restaurant restaurant, String name, LocalDate date, AppUser creator, Long itemListId,
                                 FoodOrder.Location location, String paypalLink, String weroLink,
                                 String paidByName, FoodOrder.OrderType orderType, BigDecimal splitTotal) {
        FoodOrder order = new FoodOrder();
        order.setRestaurant(restaurant);
        order.setPlaceName(FoodOrder.cleanOrderName(name, restaurant));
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

    /**
     * restaurant and name: see createOrder. Without a restaurant both stay as they are,
     * so closing an order from before restaurants existed keeps its place.
     */
    public void updateOrder(Long orderId, Restaurant restaurant, String name, LocalDate date, BigDecimal tip,
                            String paypalLink, String weroLink, FoodOrder.Location location,
                            String paidByName, BigDecimal splitTotal) {
        orderRepo.findById(orderId).ifPresent(order -> {
            if (restaurant != null) {
                order.setRestaurant(restaurant);
                order.setPlaceName(FoodOrder.cleanOrderName(name, restaurant));
            }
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

    /** Back to OPEN. The caller stays (the call did happen) until someone marks it as ordered again. */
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

    /** A new, empty list of the restaurant. */
    public ItemList createItemList(String name, AppUser creator, boolean visible, Restaurant restaurant) {
        ItemList list = new ItemList();
        list.setName(name);
        list.setCreator(creator);
        list.setVisible(visible);
        list.setRestaurant(restaurant);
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
                        Collection<DayOfWeek> days, Long categoryId, List<OptionInput> options,
                        String imageUrl, MultipartFile imageFile) throws IOException {
        ItemList list = itemListRepo.findById(itemListId)
                .orElseThrow(() -> new IllegalArgumentException("ItemList not found"));
        String error = checkItem(price, options);
        if (error != null) throw new InvalidItemException(error);

        Item item = new Item();
        item.setName(name.trim());
        item.setPrice(price);
        item.setDescription(blankToNull(description));
        item.setAvailableDaySet(days);
        item.setItemList(list);
        item.setCategory(categoryOf(list, categoryId));
        updateOptions(item, options);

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

    // ── Item options: extras (with a base price) or choices (without one) ─────

    /** An option as entered in the item form; id is null for a new one. */
    public static class OptionInput {
        private final Long id;
        private final String name;
        private final BigDecimal price;

        public OptionInput(Long id, String name, BigDecimal price) {
            this.id = id;
            this.name = name;
            this.price = price;
        }

        public Long getId() { return id; }
        public String getName() { return name; }
        public BigDecimal getPrice() { return price; }
    }

    /** An item that can't be saved like this; the message is shown to the user. */
    public static class InvalidItemException extends RuntimeException {
        public InvalidItemException(String message) {
            super(message);
        }
    }

    /** Why an item can't be saved with this price and these options, or null if it can. */
    public static String checkItem(BigDecimal price, List<OptionInput> options) {
        if (price != null && price.signum() < 0) return "The price can't be negative.";
        for (OptionInput o : options) {
            if (o.name == null || o.name.isBlank() || o.price == null)
                return "Every option needs a name and a price.";
            if (o.price.signum() < 0) return "Option prices can't be negative.";
        }
        if (price == null && options.isEmpty())
            return "Enter a price, or leave it empty and add options to choose from.";
        return null;
    }

    /**
     * Makes the item's options match the form: changes the ones kept, adds new ones and
     * removes the rest, except options someone already ordered, which stay.
     */
    private void updateOptions(Item item, List<OptionInput> inputs) {
        Map<Long, ItemOption> existing = new HashMap<>();
        item.getOptions().forEach(o -> existing.put(o.getId(), o));

        List<ItemOption> result = new ArrayList<>();
        for (OptionInput in : inputs) {
            ItemOption option = in.id != null ? existing.remove(in.id) : null;
            if (option == null) {
                option = new ItemOption();
                option.setItem(item);
            }
            option.setName(truncate(in.name.trim(), ItemOption.MAX_NAME_LENGTH));
            option.setPrice(in.price);
            result.add(option);
        }
        existing.values().stream()
                .filter(o -> selectionItemRepo.existsByOptions_Id(o.getId()))
                .forEach(result::add);
        for (int i = 0; i < result.size(); i++) result.get(i).setPosition(i);

        // Same list instance: orphanRemoval deletes the options that were left out
        item.getOptions().clear();
        item.getOptions().addAll(result);
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max).trim();
    }

    /** Whether someone has ordered the item, in any order. */
    public boolean isItemOrdered(Long itemId) {
        return selectionItemRepo.existsByItem_Id(itemId);
    }

    /** The item's options that someone has ordered; these can be changed but not removed. */
    public Set<Long> getOrderedOptionIds(Item item) {
        Set<Long> ids = new HashSet<>();
        for (ItemOption o : item.getOptions()) {
            if (selectionItemRepo.existsByOptions_Id(o.getId())) ids.add(o.getId());
        }
        return ids;
    }

    /** How often an item was ordered: dishes, orders, and of those how many are closed or archived. */
    public static class ItemUsage {
        private final int dishes;
        private final int orders;
        private final int closedOrders;

        public ItemUsage(int dishes, int orders, int closedOrders) {
            this.dishes = dishes;
            this.orders = orders;
            this.closedOrders = closedOrders;
        }

        public int getDishes() { return dishes; }
        public int getOrders() { return orders; }
        public int getClosedOrders() { return closedOrders; }
    }

    public ItemUsage getItemUsage(Long itemId) {
        int dishes = 0;
        Map<Long, FoodOrder> orders = new HashMap<>();
        for (SelectionItem si : selectionItemRepo.findByItem_Id(itemId)) {
            dishes += si.getQuantity();
            FoodOrder order = si.getSelection().getOrder();
            orders.put(order.getId(), order);
        }
        int closed = (int) orders.values().stream()
                .filter(o -> o.getStatus() == FoodOrder.OrderStatus.CLOSED
                        || o.getStatus() == FoodOrder.OrderStatus.ARCHIVED)
                .count();
        return new ItemUsage(dishes, orders.size(), closed);
    }

    /**
     * Whether saving would change what existing orders cost: a new base price, or a new
     * price for an option someone ordered. Prices are read live from the item, so this
     * rewrites totals, open amounts and statistics of every order with the item.
     */
    public static boolean changesOrderedPrices(Item item, BigDecimal newPrice, List<OptionInput> options,
                                               Set<Long> orderedOptionIds) {
        if (item.getPrice() != null && newPrice != null && item.getPrice().compareTo(newPrice) != 0) return true;
        for (OptionInput in : options) {
            if (in.id == null || !orderedOptionIds.contains(in.id) || in.price == null) continue;
            for (ItemOption o : item.getOptions()) {
                if (o.getId().equals(in.id) && o.getPrice().compareTo(in.price) != 0) return true;
            }
        }
        return false;
    }

    public boolean canDeleteItem(Long itemId) {
        return !isItemOrdered(itemId);
    }

    public void deleteItem(Long itemId) {
        if (!canDeleteItem(itemId)) {
            throw new IllegalStateException("Item is already ordered and cannot be deleted.");
        }
        itemRepo.deleteById(itemId);
    }

    // ── Suggested dishes: put on the list by someone who orders along ────────

    /** Longest name of a suggested dish (the form allows as much). */
    public static final int SUGGESTION_MAX_NAME_LENGTH = 100;

    // Prices must fit the column (10 digits, 2 of them decimals); nothing on a menu costs this much
    private static final BigDecimal SUGGESTION_MAX_PRICE = new BigDecimal("10000");

    /**
     * Puts a dish the restaurant offers, but the list is missing, on the order's list. Anyone
     * may do that while the order is open; the dish is marked as suggested by them (unless
     * they made the list). They and the order's creator can take it off again; the list's
     * creator keeps it (acceptSuggestion) or deletes it. It is offered on every day, without options.
     */
    public Item suggestItem(FoodOrder order, AppUser user, String name, BigDecimal price,
                            String description, Long categoryId) {
        ItemList list = order.getItemList();
        if (list == null || order.isSplitOrder()) throw new InvalidItemException("This order has no menu list.");
        if (order.getStatus() != FoodOrder.OrderStatus.OPEN)
            throw new InvalidItemException("The order is no longer open.");

        String cleanName = cleanSuggestionName(name);
        String error = checkSuggestion(cleanName, price);
        if (error != null) throw new InvalidItemException(error);
        Optional<Item> onMenu = findOnMenu(list.getItems(), cleanName, order.getOrderDate());
        if (onMenu.isPresent()) {
            throw new InvalidItemException("\"" + onMenu.get().getName() + "\" is already on the menu, pick it there.");
        }

        Item item = new Item();
        item.setName(cleanName);
        item.setPrice(price.setScale(2, RoundingMode.HALF_UP));
        item.setDescription(blankToNull(description));
        item.setItemList(list);
        item.setCategory(categoryOf(list, categoryId));
        boolean listCreator = list.getCreator() != null && list.getCreator().getId().equals(user.getId());
        item.setSuggestedBy(listCreator ? null : user);
        list.getItems().add(item);
        return itemRepo.save(item);
    }

    /** The name as it is saved: trimmed, single spaces, at most SUGGESTION_MAX_NAME_LENGTH characters. */
    static String cleanSuggestionName(String name) {
        String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        return truncate(clean, SUGGESTION_MAX_NAME_LENGTH);
    }

    /** Why a dish can't be suggested with this (cleaned) name and price, or null if it can. */
    static String checkSuggestion(String cleanName, BigDecimal price) {
        if (cleanName.isEmpty()) return "Please enter the name of the dish.";
        if (price == null) return "Please enter the price from the restaurant's menu.";
        if (price.signum() < 0) return "The price can't be negative.";
        if (price.compareTo(SUGGESTION_MAX_PRICE) >= 0) return "Please check the price.";
        return null;
    }

    /**
     * An item of the list with this name (case and spaces ignored) that is on the menu of
     * the order's day. Items of other days don't count: the restaurant may well serve them
     * today, and the menu doesn't show them.
     */
    static Optional<Item> findOnMenu(Collection<Item> items, String cleanName, LocalDate date) {
        String wanted = cleanSuggestionName(cleanName).toLowerCase(Locale.ROOT);
        return items.stream()
                .filter(item -> item.isAvailableOn(date))
                .filter(item -> item.getName() != null
                        && cleanSuggestionName(item.getName()).toLowerCase(Locale.ROOT).equals(wanted))
                .findFirst();
    }

    /**
     * Whether the user may take a suggested dish off the order's list: the order's creator,
     * and whoever suggested it. (The list's creator may delete any of its items.)
     */
    public static boolean mayRemoveSuggestion(Item item, FoodOrder order, AppUser user) {
        if (item == null || order == null || user == null || !item.isSuggested()) return false;
        if (order.getItemList() == null || item.getItemList() == null
                || !order.getItemList().getId().equals(item.getItemList().getId())) return false;
        return order.getCreator().getId().equals(user.getId()) || item.isSuggestedBy(user);
    }

    /**
     * Takes a suggested dish off the list (check mayRemoveSuggestion first). While the order
     * is open, what the user picked of it in this order goes with it, e.g. right after
     * suggesting it with a typo. Picked by anyone else, in this or another order, or once
     * the order was placed, it stays: an IllegalStateException whose message says why.
     */
    public void removeSuggestion(Item item, FoodOrder order, AppUser user) {
        List<SelectionItem> picks = selectionItemRepo.findByItem_Id(item.getId());
        boolean pickedByOthers = picks.stream().anyMatch(si ->
                !si.getSelection().getOrder().getId().equals(order.getId())
                        || !si.getSelection().getUser().getId().equals(user.getId()));
        if (pickedByOthers) {
            throw new IllegalStateException("someone else has already ordered it, so it stays on the list.");
        }
        if (!picks.isEmpty() && order.getStatus() != FoodOrder.OrderStatus.OPEN) {
            throw new IllegalStateException("it's in your order, and the order has been placed already.");
        }

        for (SelectionItem pick : picks) {
            UserOrderSelection selection = pick.getSelection();
            selection.getItems().remove(pick);
            // Nothing else picked: out of the order, like saving an empty selection
            if (selection.getItems().isEmpty()) {
                selectionRepo.delete(selection);
            } else {
                selectionRepo.save(selection);
            }
        }
        // Removed picks are only deleted on flush (orphan removal); without this the item would
        // be deleted first, and Hibernate would find the picks still pointing at it
        selectionRepo.flush();
        if (item.getItemList() != null) item.getItemList().getItems().remove(item);
        itemRepo.delete(item);
    }

    /** The list's creator keeps a suggested dish: it becomes one of the list's own items. */
    public void acceptSuggestion(Long itemId) {
        itemRepo.findById(itemId).ifPresent(item -> {
            item.setSuggestedBy(null);
            itemRepo.save(item);
        });
    }

    /**
     * Adds one dish of the item, without options or comment, to what the user picked so
     * far, e.g. right after suggesting it. Items where an option has to be chosen are
     * skipped: there is nothing to pick from here.
     */
    public void addDish(FoodOrder order, AppUser user, Item item) {
        if (item.isChoiceRequired()) return;
        UserOrderSelection selection = getOrCreateSelection(order, user);
        SelectionItem line = selection.getItems().stream()
                .filter(si -> si.getItem().getId().equals(item.getId())
                        && si.getOptions().isEmpty() && si.getComment() == null)
                .findFirst().orElse(null);
        if (line == null) {
            line = new SelectionItem();
            line.setItem(item);
            line.setQuantity(0);
            line.setSelection(selection);
            selection.getItems().add(line);
        }
        line.setQuantity(line.getQuantity() + 1);
        selectionRepo.save(selection);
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

    /** A selection that can't be saved like this; the message is shown to the user. */
    public static class InvalidSelectionException extends RuntimeException {
        public InvalidSelectionException(String message) {
            super(message);
        }
    }

    /** One dish as picked on the order page: its options (ids) and the comment for it. */
    public static class Dish {
        private final Set<Long> optionIds;
        private final String comment;

        public Dish(Set<Long> optionIds, String comment) {
            this.optionIds = optionIds != null ? optionIds : Set.of();
            this.comment = SelectionItem.normalizeComment(comment);
        }

        public static Dish plain() {
            return new Dish(Set.of(), null);
        }
    }

    /**
     * Saves what the user picked: per item one entry per dish, each with the ids of the
     * options picked for it (empty for items without options) and its comment. Dishes
     * with the same options and the same comment are stored as one line with a quantity.
     * Items without a base price need exactly one of their options per dish; options of
     * other items are ignored.
     */
    public void saveSelection(Long orderId, AppUser user, Map<Long, List<Dish>> itemDishes) {
        FoodOrder order = orderRepo.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));

        // Check everything before anything is changed
        List<SelectionItem> lines = new ArrayList<>();
        for (Map.Entry<Long, List<Dish>> entry : itemDishes.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            Item item = itemRepo.findById(entry.getKey())
                    .orElseThrow(() -> new IllegalArgumentException("Item not found"));
            lines.addAll(linesFor(item, entry.getValue()));
        }
        boolean hasItems = !lines.isEmpty();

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
        for (SelectionItem si : lines) {
            si.setSelection(selection);
            selection.getItems().add(si);
        }
        selectionRepo.save(selection);
    }

    /** The dishes of one item grouped into lines: same options and comment, one line with a quantity. */
    static List<SelectionItem> linesFor(Item item, List<Dish> dishes) {
        Map<List<Object>, SelectionItem> lines = new LinkedHashMap<>();
        for (Dish dish : dishes) {
            List<ItemOption> options = new ArrayList<>();
            for (ItemOption o : item.getOptions()) {
                if (dish.optionIds.contains(o.getId())) options.add(o);
            }
            if (item.isChoiceRequired() && options.size() != 1) {
                throw new InvalidSelectionException(
                        "Please choose one option for every \"" + item.getName() + "\".");
            }
            List<Object> key = Arrays.asList(
                    options.stream().map(ItemOption::getId).collect(Collectors.toList()), dish.comment);
            SelectionItem line = lines.get(key);
            if (line == null) {
                line = new SelectionItem();
                line.setItem(item);
                line.setQuantity(0);
                line.getOptions().addAll(options);
                line.setComment(dish.comment);
                lines.put(key, line);
            }
            line.setQuantity(line.getQuantity() + 1);
        }
        return new ArrayList<>(lines.values());
    }

    // ── Order lines: what the whole group orders, as said on the phone ───────

    /** All dishes of one kind (same item, options and comment) across all participants. */
    public static class OrderLine {
        private final Item item;
        private final String name;
        private final String comment;
        private final BigDecimal unitPrice;
        private int quantity;

        OrderLine(Item item, String name, String comment, BigDecimal unitPrice) {
            this.item = item;
            this.name = name;
            this.comment = comment;
            this.unitPrice = unitPrice;
        }

        /** The item of the list, e.g. to flag a pick from another day's menu. */
        public Item getItem() { return item; }
        public String getName() { return name; }
        public String getComment() { return comment; }
        /** Category the dish is under ("Lunch menu"), so it's clear on the phone; null if none. */
        public String getCategory() { return item.getCategory() != null ? item.getCategory().getName() : null; }
        public BigDecimal getUnitPrice() { return unitPrice; }
        public int getQuantity() { return quantity; }
        public BigDecimal getTotal() { return unitPrice.multiply(BigDecimal.valueOf(quantity)); }
    }

    /** The dishes of all selections added up, in the order of the item list (see below). */
    public static List<OrderLine> getOrderLines(ItemList list, List<UserOrderSelection> selections) {
        return list == null ? new ArrayList<>() : getOrderLines(list.getItems(), selections);
    }

    /**
     * The dishes of all selections added up, in the order of the given items (the order
     * page passes them in the order of the categories); per item sorted by name, and the
     * same dish without a comment before those with one.
     */
    public static List<OrderLine> getOrderLines(List<Item> items, List<UserOrderSelection> selections) {
        List<OrderLine> result = new ArrayList<>();
        for (Item item : items) {
            Map<String, OrderLine> lines = new TreeMap<>();
            for (UserOrderSelection sel : selections) {
                for (SelectionItem si : sel.getItems()) {
                    if (!si.getItem().getId().equals(item.getId())) continue;
                    String key = si.getDisplayName() + "\u0000" + (si.getComment() != null ? si.getComment() : "");
                    OrderLine line = lines.computeIfAbsent(key,
                            k -> new OrderLine(item, si.getDisplayName(), si.getComment(), si.getUnitPrice()));
                    line.quantity += si.getQuantity();
                }
            }
            result.addAll(lines.values());
        }
        return result;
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

    /** Whether the user takes part in the order (see isParticipant). */
    public boolean takesPart(FoodOrder order, AppUser user) {
        return selectionRepo.findByOrderAndUser(order, user).map(this::isParticipant).orElse(false);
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

    /** How often a list was used for an order, and when last (hidden list pages). */
    public record ItemListUsage(long orders, LocalDate lastOrderDate) {
        public static final ItemListUsage NONE = new ItemListUsage(0, null);
    }

    /** Usage per list id; lists never used for an order are missing (use {@link ItemListUsage#NONE}). */
    public Map<Long, ItemListUsage> getItemListUsage() {
        Map<Long, ItemListUsage> usage = new HashMap<>();
        for (Object[] row : orderRepo.countOrdersPerItemList()) {
            usage.put((Long) row[0], new ItemListUsage(((Number) row[1]).longValue(), (LocalDate) row[2]));
        }
        return usage;
    }

    /** The orders that use the list, newest first. */
    public List<FoodOrder> getOrdersForItemList(ItemList list) {
        return orderRepo.findByItemListOrderByOrderDateDescIdDesc(list);
    }

    /** Ids of the list's items that someone has ordered; those can't be deleted. */
    public Set<Long> getOrderedItemIds(ItemList list) {
        return selectionItemRepo.findOrderedItemIds(list);
    }

    /**
     * Saves the item form. Once the item is ordered, new prices for it (or for options
     * someone ordered) need priceChangeConfirmed: the user signed off that the totals and
     * statistics of existing orders change with them.
     */
    public void updateItem(Long itemId, String name, BigDecimal price, String description,
                           Collection<DayOfWeek> days, Long categoryId, List<OptionInput> options,
                           String imageUrl, MultipartFile imageFile,
                           boolean priceChangeConfirmed) throws IOException {
        itemRepo.findById(itemId).ifPresent(item -> {
            String error = checkItem(price, options);
            boolean ordered = isItemOrdered(itemId);
            // Orders keep pointing at the item, so once ordered it can't switch between a
            // base price with extras and choices without one: their prices would change meaning
            if (error == null && (item.getPrice() == null) != (price == null) && ordered) {
                error = item.getPrice() == null
                        ? "This item has already been ordered with a choice, so it can't get a base price. Add it as a new item instead."
                        : "This item has already been ordered, so it needs to keep its base price. Add the version with choices as a new item instead.";
            }
            if (error == null && ordered && !priceChangeConfirmed
                    && changesOrderedPrices(item, price, options, getOrderedOptionIds(item))) {
                error = "This item has already been ordered, so new prices have to be signed for first.";
            }
            if (error != null) throw new InvalidItemException(error);

            item.setName(name.trim());
            item.setPrice(price);
            item.setDescription(blankToNull(description));
            item.setAvailableDaySet(days);
            item.setCategory(categoryOf(item.getItemList(), categoryId));
            updateOptions(item, options);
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

    /**
     * The order has been phoned through: by the user who says so ("Yes, I placed the order"),
     * who becomes the order's caller, and who can be reached under the contact name given.
     */
    public void markAsOrdered(Long orderId, String contactName, AppUser caller) {
        orderRepo.findById(orderId).ifPresent(order -> {
            order.setStatus(FoodOrder.OrderStatus.ORDERED);
            order.setOrderedByContact(contactName.trim());
            order.setCaller(caller);
            orderRepo.save(order);
        });
    }
}
