package com.nameapp.controller;

import com.nameapp.model.*;
import com.nameapp.service.AppUserService;
import com.nameapp.service.ContactService;
import com.nameapp.service.ItemListCopyService;
import com.nameapp.service.MomentService;
import com.nameapp.service.OrderNoteService;
import com.nameapp.service.OrderService;
import com.nameapp.service.PaymentCalculatorService;
import com.nameapp.service.RestaurantService;
import com.nameapp.service.ThanksService;
import com.nameapp.service.TransactionService;
import com.nameapp.service.UsualDishService;
import com.nameapp.service.menuimport.MenuPrices;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orderService;
    private final AppUserService userService;
    private final ContactService contactService;
    private final PaymentCalculatorService paymentCalculatorService;
    private final OrderNoteService noteService;
    private final TransactionService transactionService;
    private final RestaurantService restaurantService;
    private final ItemListCopyService copyService;
    private final ItemListAccess listAccess;
    private final JsonMapper jsonMapper;
    private final ThanksService thanksService;
    private final MomentService momentService;
    private final UsualDishService usualDishService;
    // The restaurants' clock (TimeConfig), for "Open now" in the phone dialog
    private final Clock clock;

    public OrderController(OrderService orderService, AppUserService userService,
                           ContactService contactService, PaymentCalculatorService paymentCalculatorService,
                           OrderNoteService noteService, TransactionService transactionService,
                           RestaurantService restaurantService, ItemListCopyService copyService,
                           ItemListAccess listAccess, JsonMapper jsonMapper, ThanksService thanksService,
                           MomentService momentService, UsualDishService usualDishService, Clock clock) {
        this.orderService = orderService;
        this.userService = userService;
        this.contactService = contactService;
        this.paymentCalculatorService = paymentCalculatorService;
        this.noteService = noteService;
        this.transactionService = transactionService;
        this.restaurantService = restaurantService;
        this.copyService = copyService;
        this.listAccess = listAccess;
        this.jsonMapper = jsonMapper;
        this.thanksService = thanksService;
        this.momentService = momentService;
        this.usualDishService = usualDishService;
        this.clock = clock;
    }

    // ── Helper: redirect to home, preserving the intended URL in session ────────

    private String redirectToHome(HttpServletRequest request) {
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            String uri = request.getRequestURI();
            String query = request.getQueryString();
            request.getSession().setAttribute("redirectAfterLogin",
                    query != null ? uri + "?" + query : uri);
        }
        return "redirect:/";
    }

    // ── Helper: get current user from cookie ─────────────────────────────────

    private Optional<AppUser> currentUser(HttpServletRequest request) {
        // Read the nameapp_user cookie
        if (request.getCookies() == null) return Optional.empty();
        return Arrays.stream(request.getCookies())
                .filter(c -> "nameapp_user".equals(c.getName()))
                .map(c -> {
                    try {
                        String name = java.net.URLDecoder.decode(c.getValue(), java.nio.charset.StandardCharsets.UTF_8);
                        return userService.findByName(name).orElse(null);
                    } catch (Exception e) { return null; }
                })
                .filter(Objects::nonNull)
                .findFirst();
    }

    // Value of the restaurant select's "New restaurant…" option (fragments/restaurant-select.html)
    private static final String NEW_RESTAURANT = "new";

    /**
     * The restaurant chosen on the order form: an existing one by id, or with "new" the
     * one named in newRestaurantName at the order's location (created if it isn't there
     * yet). Null if none was chosen.
     */
    private Restaurant chosenRestaurant(String restaurantId, String newRestaurantName, FoodOrder.Location location) {
        if (restaurantId == null || restaurantId.isBlank()) return null;
        if (NEW_RESTAURANT.equals(restaurantId.trim())) {
            if (newRestaurantName == null || newRestaurantName.isBlank()) return null;
            return restaurantService.findOrCreate(newRestaurantName, location);
        }
        try {
            return restaurantService.find(Long.parseLong(restaurantId.trim())).orElse(null);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // Most dishes of one item a participant can pick (same as the quantity field allows)
    private static final int MAX_QUANTITY = 20;

    /**
     * The option rows of the add/edit item form, read as parallel lists (optionId,
     * optionName, optionPrice) straight from the request: Spring's binding of a single
     * value to a list would split names like "Chicken, spicy" at the comma.
     * Rows left completely empty are skipped.
     */
    private static List<OrderService.OptionInput> optionInputs(HttpServletRequest request) {
        String[] ids = request.getParameterValues("optionId");
        String[] names = request.getParameterValues("optionName");
        String[] prices = request.getParameterValues("optionPrice");
        List<OrderService.OptionInput> options = new ArrayList<>();
        if (names == null) return options;
        for (int i = 0; i < names.length; i++) {
            String name = names[i] != null ? names[i].trim() : "";
            String price = prices != null && i < prices.length && prices[i] != null ? prices[i].trim() : "";
            if (name.isEmpty() && price.isEmpty()) continue;
            Long id = null;
            if (ids != null && i < ids.length && ids[i] != null && !ids[i].isBlank()) {
                try { id = Long.parseLong(ids[i].trim()); } catch (NumberFormatException ignored) {}
            }
            options.add(new OrderService.OptionInput(id, name, MenuPrices.parse(price)));
        }
        return options;
    }

    // ── Dashboard ─────────────────────────────────────────────────────────────

    @GetMapping("/dashboard")
    public String dashboard(HttpServletRequest request, Model model,
                            @RequestParam(required = false) String location,
                            @RequestParam(required = false) String moment) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        AppUser currentUser = user.get();

        FoodOrder.Location locationFilter = null;
        if (location != null && !location.isBlank()) {
            try { locationFilter = FoodOrder.Location.valueOf(location.toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }

        List<FoodOrder> orders = locationFilter != null
                ? orderService.getOpenOrdersByLocation(locationFilter)
                : orderService.getOpenOrders();

        // Build per-order summary info for the dashboard
        Map<Long, java.math.BigDecimal> myOpenAmounts = new java.util.HashMap<>();
        Map<Long, UserOrderSelection.PaymentMethod> myPaidMethods = new java.util.HashMap<>();
        Map<Long, Boolean> myPaidStatus = new java.util.HashMap<>();
        Map<Long, Integer> unpaidCountForOwner = new java.util.HashMap<>();
        Map<Long, java.math.BigDecimal> unpaidAmountForOwner = new java.util.HashMap<>();
        Map<Long, Integer> unpaidCountForNonOwner = new java.util.HashMap<>();
        Map<Long, java.math.BigDecimal> unpaidAmountForNonOwner = new java.util.HashMap<>();
        // Open split orders: current (maximum) share per person, if a total is set.
        // Only for the creator — participants just join and see their share once closed.
        Map<Long, java.math.BigDecimal> splitShareMap = new java.util.HashMap<>();

        for (FoodOrder order : orders) {
            if (order.isSplitOrder() && order.getStatus() != FoodOrder.OrderStatus.CLOSED
                    && order.getCreator().getId().equals(currentUser.getId())) {
                java.math.BigDecimal share = orderService.getSplitShare(order);
                if (share != null) splitShareMap.put(order.getId(), share);
            }
            if (order.getStatus() != FoodOrder.OrderStatus.CLOSED) continue;

            java.math.BigDecimal tipPerPerson = orderService.getPerPersonCharge(order);
            List<UserOrderSelection> selections = orderService.getSelectionsForOrder(order);

            // Current user's info for this order
            selections.stream()
                    .filter(s -> s.getUser().getId().equals(currentUser.getId()))
                    .filter(orderService::isParticipant)
                    .findFirst()
                    .ifPresent(sel -> {
                        java.math.BigDecimal total = sel.getSubtotal().add(tipPerPerson);
                        myOpenAmounts.put(order.getId(), total);
                        myPaidStatus.put(order.getId(), sel.isPaid() || sel.isMarkedPaidByOwner());
                        if (sel.getPaymentMethod() != null) {
                            myPaidMethods.put(order.getId(), sel.getPaymentMethod());
                        }
                    });

            // Unpaid summary (owner gets red alert, non-owner gets gray box)
            int unpaidCount = 0;
            java.math.BigDecimal unpaidTotal = java.math.BigDecimal.ZERO;
            for (UserOrderSelection sel : selections) {
                if (!sel.isPaid() && !sel.isMarkedPaidByOwner() && orderService.isParticipant(sel)) {
                    unpaidCount++;
                    unpaidTotal = unpaidTotal.add(sel.getSubtotal().add(tipPerPerson));
                }
            }
            if (order.getCreator().getId().equals(currentUser.getId())) {
                unpaidCountForOwner.put(order.getId(), unpaidCount);
                unpaidAmountForOwner.put(order.getId(), unpaidTotal);
            } else {
                unpaidCountForNonOwner.put(order.getId(), unpaidCount);
                unpaidAmountForNonOwner.put(order.getId(), unpaidTotal);
            }
        }

        model.addAttribute("user", currentUser);
        model.addAttribute("orders", orders);
        model.addAttribute("myOpenAmounts", myOpenAmounts);
        model.addAttribute("myPaidStatus", myPaidStatus);
        model.addAttribute("myPaidMethods", myPaidMethods);
        model.addAttribute("unpaidCountForOwner", unpaidCountForOwner);
        model.addAttribute("unpaidAmountForOwner", unpaidAmountForOwner);
        model.addAttribute("unpaidCountForNonOwner", unpaidCountForNonOwner);
        model.addAttribute("unpaidAmountForNonOwner", unpaidAmountForNonOwner);
        model.addAttribute("splitShareMap", splitShareMap);
        model.addAttribute("noteCounts", noteService.countVisibleNotes(orders, currentUser));
        model.addAttribute("locations", FoodOrder.Location.values());
        model.addAttribute("selectedLocation", location);
        // Thanks for the user's work they haven't seen yet, and the card on their anniversary
        // (?moment=anniversary shows it today, to try it out; see /links)
        model.addAttribute("thanksCard", thanksService.unseenFor(currentUser, LocalDateTime.now()));
        model.addAttribute("anniversary", "anniversary".equals(moment)
                ? momentService.anniversaryPreview(currentUser, LocalDate.now())
                : momentService.anniversary(currentUser, LocalDate.now()));
        model.addAttribute("anniversaryPreview", "anniversary".equals(moment));
        return "dashboard";
    }

    /** Closes the thanks card on the dashboard: everything said until now counts as seen. */
    @PostMapping("/thanks/seen")
    public String thanksSeen(HttpServletRequest request) {
        currentUser(request).ifPresent(user -> thanksService.markSeen(user, LocalDateTime.now()));
        return "redirect:/orders/dashboard";
    }

    // ── Payment calculator (dialog on the dashboard, loads its data when opened) ──

    @GetMapping("/payment-calculator/data")
    @ResponseBody
    public ResponseEntity<PaymentCalculatorService.CalculatorData> paymentCalculatorData(HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(paymentCalculatorService.getData(user.get()));
    }

    // ── Last transactions (hidden page, not linked anywhere) ──────────────────
    // Who marked what as paid and when, to check it against PayPal, Wero or the cash box.

    @GetMapping("/last-transactions")
    public String lastTransactions(HttpServletRequest request, Model model,
                                   @RequestParam(required = false) String days,
                                   @RequestParam(required = false) String payee,
                                   @RequestParam(required = false) String method) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        int period = TransactionService.DEFAULT_DAYS;
        if (days != null && !days.isBlank()) {
            try {
                int parsed = Integer.parseInt(days.trim());
                if (TransactionService.PERIODS.contains(parsed)) period = parsed;
            } catch (NumberFormatException ignored) {}
        }
        String payeeFilter = payee != null && !payee.isBlank() ? payee.trim() : null;
        UserOrderSelection.PaymentMethod methodFilter = null;
        if (method != null && !method.isBlank()) {
            try { methodFilter = UserOrderSelection.PaymentMethod.valueOf(method.trim().toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }

        model.addAttribute("user", user.get());
        model.addAttribute("data", transactionService.getTransactions(period, payeeFilter, methodFilter));
        model.addAttribute("periods", TransactionService.PERIODS);
        model.addAttribute("selectedDays", period);
        model.addAttribute("selectedPayee", payeeFilter);
        model.addAttribute("selectedMethod", methodFilter);
        model.addAttribute("paymentMethods", UserOrderSelection.PaymentMethod.values());
        return "last-transactions";
    }

    // ── Archive ───────────────────────────────────────────────────────────────

    @GetMapping("/archive")
    public String archive(HttpServletRequest request, Model model,
                          @RequestParam(required = false) String location) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        FoodOrder.Location locationFilter = null;
        if (location != null && !location.isBlank()) {
            try { locationFilter = FoodOrder.Location.valueOf(location.toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }

        List<FoodOrder> orders = locationFilter != null
                ? orderService.getArchivedOrdersByLocation(locationFilter)
                : orderService.getArchivedOrders();

        Map<Long, Boolean> allPaidMap = new java.util.HashMap<>();
        Map<Long, java.math.BigDecimal> openAmountMap = new java.util.HashMap<>();

        for (FoodOrder order : orders) {
            List<UserOrderSelection> selections = orderService.getSelectionsForOrder(order);
            java.math.BigDecimal tipPerPerson = orderService.getPerPersonCharge(order);

            boolean allPaid = selections.stream()
                    .filter(orderService::isParticipant)
                    .allMatch(s -> s.isPaid() || s.isMarkedPaidByOwner());

            java.math.BigDecimal openAmount = selections.stream()
                    .filter(s -> orderService.isParticipant(s) && !s.isPaid() && !s.isMarkedPaidByOwner())
                    .map(s -> s.getSubtotal().add(tipPerPerson))
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);

            allPaidMap.put(order.getId(), allPaid);
            openAmountMap.put(order.getId(), openAmount);
        }

        model.addAttribute("user", user.get());
        model.addAttribute("orders", orders);
        model.addAttribute("allPaidMap", allPaidMap);
        model.addAttribute("openAmountMap", openAmountMap);
        model.addAttribute("locations", FoodOrder.Location.values());
        model.addAttribute("selectedLocation", location);
        return "archive";
    }

    // ── Create order form ─────────────────────────────────────────────────────

    @GetMapping("/create")
    public String createForm(HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        // Pre-fill PayPal and Wero links from the creator's last order
        Optional<FoodOrder> lastOrder = orderService.findLastOrderByCreator(user.get());

        List<ItemList> itemLists = orderService.getVisibleItemLists();

        // Lists whose items depend on the weekday: number of items per day (Mon..Sun),
        // so the form can show how many there are on the chosen order date
        Map<Long, String> dayCounts = new HashMap<>();
        for (ItemList list : itemLists) {
            if (list.getItems().stream().allMatch(Item::isEveryDay)) continue;
            StringJoiner counts = new StringJoiner(",");
            for (DayOfWeek day : DayOfWeek.values()) {
                counts.add(String.valueOf(list.getItems().stream().filter(i -> i.isAvailableOn(day)).count()));
            }
            dayCounts.put(list.getId(), counts.toString());
        }

        model.addAttribute("user", user.get());
        model.addAttribute("restaurantGroups", restaurantService.getAllByLocation());
        // The form shows the chosen restaurant's lists (and those without restaurant yet)
        model.addAttribute("itemLists", itemLists);
        model.addAttribute("itemListDayCounts", dayCounts);
        // A new list can start as a copy of one of the restaurant's lists, hidden ones too
        model.addAttribute("copySources", orderService.getAllItemListsNewestFirst());
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("locations", FoodOrder.Location.values());
        model.addAttribute("lastPaypalLink", lastOrder.map(FoodOrder::getPaypalLink).orElse(null));
        model.addAttribute("lastWeroLink", lastOrder.map(FoodOrder::getWeroLink).orElse(null));
        return "order-create";
    }

    @PostMapping("/create")
    public String createOrder(@RequestParam(required = false) String restaurantId,
                              @RequestParam(required = false) String newRestaurantName,
                              @RequestParam(required = false) String orderName,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderDate,
                              @RequestParam(required = false) Long itemListId,
                              @RequestParam(required = false) String newListName,
                              @RequestParam(required = false, defaultValue = "false") boolean reuseList,
                              @RequestParam(required = false) Long copyFromListId,
                              @RequestParam(required = false, defaultValue = "false") boolean hideCopiedList,
                              @RequestParam(required = false) String location,
                              @RequestParam(required = false) String paypalLink,
                              @RequestParam(required = false) String weroLink,
                              @RequestParam(required = false) String paidByName,
                              @RequestParam(required = false) String orderType,
                              @RequestParam(required = false) BigDecimal splitTotal,
                              @RequestParam(required = false, defaultValue = "false") boolean importMenu,
                              HttpServletRequest request,
                              RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        FoodOrder.Location loc = null;
        if (location != null && !location.isBlank()) {
            try { loc = FoodOrder.Location.valueOf(location.toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }

        // Every new order is placed at a restaurant (the form doesn't let it through without one)
        Restaurant restaurant;
        try {
            restaurant = chosenRestaurant(restaurantId, newRestaurantName, loc);
        } catch (RestaurantService.RestaurantException e) {
            restaurant = null;
        }
        if (restaurant == null) {
            redirect.addFlashAttribute("restaurantError", "Choose a restaurant, or add a new one.");
            return "redirect:/orders/create";
        }
        // The form only offers the location's restaurants
        if (!restaurant.isAt(loc)) {
            redirect.addFlashAttribute("restaurantError", wrongLocation(restaurant, loc));
            return "redirect:/orders/create";
        }

        FoodOrder.OrderType type = FoodOrder.OrderType.ITEMS;
        if (orderType != null && !orderType.isBlank()) {
            try { type = FoodOrder.OrderType.valueOf(orderType.toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }

        Long listId = type == FoodOrder.OrderType.SPLIT ? null : itemListId;
        boolean newList = type == FoodOrder.OrderType.ITEMS && (itemListId == null || itemListId == 0);

        // A list of the chosen restaurant (or one without restaurant yet); the form only
        // offers those, so anything else is a stale or tampered form
        Optional<ItemList> chosenList = newList || listId == null ? Optional.empty() : orderService.findItemList(listId);
        Optional<ItemList> copySource = newList && copyFromListId != null && copyFromListId > 0
                ? orderService.findItemList(copyFromListId) : Optional.empty();
        for (ItemList list : List.of(chosenList, copySource).stream().flatMap(Optional::stream).toList()) {
            if (!list.fits(restaurant)) {
                redirect.addFlashAttribute("restaurantError", "\"" + list.getName() + "\" is a list of "
                        + list.getRestaurant().getName() + ". Choose one of " + restaurant.getName() + "'s lists.");
                return "redirect:/orders/create";
            }
        }

        // Create a new item list if requested, empty or as a copy of one of the restaurant's
        // lists (e.g. for new prices: the orders with the old list keep the old ones). It is
        // the restaurant's list. The "use this list next time" checkbox controls whether the
        // new list shows up for future orders.
        if (newList && copySource.isPresent()) {
            ItemList copy = copyService.copy(copySource.get(), newListName, user.get(), restaurant, hideCopiedList);
            if (!reuseList) orderService.setItemListVisible(copy.getId(), false);
            listId = copy.getId();
        } else if (newList && newListName != null && !newListName.isBlank()) {
            listId = orderService.createItemList(newListName.trim(), user.get(), reuseList, restaurant).getId();
        }

        FoodOrder order = orderService.createOrder(restaurant, orderName, orderDate, user.get(), listId, loc,
                paypalLink, weroLink, paidByName, type, splitTotal);

        // "Fill the new list from a PDF, photo or website": continue with the menu import
        if (importMenu && order.getItemList() != null
                && order.getItemList().getCreator().getId().equals(user.get().getId())) {
            return "redirect:/orders/itemlist/" + order.getItemList().getId() + "/import?orderId=" + order.getId();
        }
        return "redirect:/orders/" + order.getId();
    }

    // ── View order ────────────────────────────────────────────────────────────

    @GetMapping("/{id}")
    public String viewOrder(@PathVariable Long id, HttpServletRequest request, Model model,
                            @RequestParam(required = false) String moment) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);
        // ?moment=milestone or ?moment=paid-back: show that celebration now, to try it out (see /links)
        if (moment != null) model.addAttribute("momentPreview", moment);
        return buildOrderDetailModel(id, user.get(), model, false);
    }

    // ── Edit order (owner only) ───────────────────────────────────────────────

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        Optional<FoodOrder> orderOpt = orderService.findOrder(id);
        if (orderOpt.isEmpty()) return "redirect:/orders/dashboard";

        FoodOrder order = orderOpt.get();
        if (!order.getCreator().getId().equals(user.get().getId())) return "redirect:/orders/" + id;

        // Picks of items offered on certain days only (own picks first): the date field
        // warns when the chosen date's weekday isn't one of them (script in order-edit.html)
        List<SelectionItem> dayPicks = order.getItemList() == null ? List.of()
                : orderService.getSelectionsForOrder(order).stream()
                        .sorted(Comparator.comparing((UserOrderSelection sel) -> !sel.getUser().getId().equals(user.get().getId())))
                        .flatMap(sel -> sel.getItems().stream())
                        .filter(si -> !si.getItem().isEveryDay())
                        .toList();

        model.addAttribute("user", user.get());
        model.addAttribute("order", order);
        model.addAttribute("restaurantGroups", restaurantService.getAllByLocation());
        // Orders from before restaurants existed: the restaurant that matches the place typed in
        Restaurant restaurant = order.getRestaurant() != null ? order.getRestaurant()
                : restaurantService.suggestFor(order).orElse(null);
        model.addAttribute("selectedRestaurantId", restaurant != null ? restaurant.getId() : null);
        if (order.getRestaurant() == null) model.addAttribute("newRestaurantName", order.getPlaceName());
        model.addAttribute("dayPicks", dayPicks);
        model.addAttribute("locations", FoodOrder.Location.values());
        return "order-edit";
    }

    @PostMapping("/{id}/edit")
    public String editOrder(@PathVariable Long id,
                            @RequestParam(required = false) String restaurantId,
                            @RequestParam(required = false) String newRestaurantName,
                            @RequestParam(required = false) String orderName,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderDate,
                            @RequestParam(required = false) BigDecimal tipAmount,
                            @RequestParam(required = false) String paypalLink,
                            @RequestParam(required = false) String weroLink,
                            @RequestParam(required = false) String location,
                            @RequestParam(required = false) String paidByName,
                            @RequestParam(required = false) BigDecimal splitTotal,
                            HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        FoodOrder.Location loc = null;
        if (location != null && !location.isBlank()) {
            try { loc = FoodOrder.Location.valueOf(location.toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }

        Optional<FoodOrder> found = orderService.findOrder(id);
        if (found.isEmpty() || !found.get().getCreator().getId().equals(user.get().getId())) {
            return "redirect:/orders/" + id;
        }
        FoodOrder order = found.get();
        Restaurant restaurant;
        try {
            restaurant = chosenRestaurant(restaurantId, newRestaurantName, loc != null ? loc : order.getLocation());
        } catch (RestaurantService.RestaurantException e) {
            restaurant = null;   // keeps the current one
        }
        Restaurant before = order.getRestaurant();
        boolean restaurantChanged = restaurant != null && (before == null || !before.getId().equals(restaurant.getId()));

        // A restaurant of another location: the form doesn't offer one. Older orders that
        // were like that already can still be edited as long as both stay as they are.
        Restaurant after = restaurant != null ? restaurant : before;
        if (after != null && !after.isAt(loc) && (restaurantChanged || loc != order.getLocation())) {
            redirect.addFlashAttribute("restaurantError", wrongLocation(after, loc));
            return "redirect:/orders/" + id + "/edit";
        }

        orderService.updateOrder(id, restaurant, orderName, orderDate, tipAmount, paypalLink, weroLink,
                loc, paidByName, splitTotal);
        if (restaurantChanged) moveListAlong(order, restaurant, redirect);
        return "redirect:/orders/" + id;
    }

    private static String wrongLocation(Restaurant restaurant, FoodOrder.Location location) {
        return restaurant.getName() + " is in " + restaurant.getLocationName() + ". Choose a restaurant in "
                + Restaurant.locationName(location) + ", or add a new one there.";
    }

    /**
     * The order moved to another restaurant: its list goes with it if no other restaurant's
     * orders use it (see RestaurantService.moveListAlong); otherwise it stays, and the
     * order page says so. Lists without restaurant are assigned by hand.
     */
    private void moveListAlong(FoodOrder order, Restaurant restaurant, RedirectAttributes redirect) {
        ItemList list = order.getItemList();
        if (list == null || list.getRestaurant() == null || list.isOf(restaurant)) return;
        String from = list.getRestaurant().getName();
        if (restaurantService.moveListAlong(list)) {
            redirect.addFlashAttribute("listNotice", "The item list \"" + list.getName()
                    + "\" moved along to " + restaurant.getName() + ".");
        } else {
            redirect.addFlashAttribute("listWarning", "The item list \"" + list.getName() + "\" stays with "
                    + from + ", because other orders there use it too.");
        }
    }

    // ── Close / Archive / Reopen ──────────────────────────────────────────────

    @GetMapping("/{id}/close")
    public String closeOrderForm(@PathVariable Long id,
                                 @RequestParam(required = false) String missingTotal,
                                 HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        Optional<FoodOrder> orderOpt = orderService.findOrder(id);
        if (orderOpt.isEmpty()) return "redirect:/orders/dashboard";

        FoodOrder order = orderOpt.get();
        if (!order.getCreator().getId().equals(user.get().getId()))
            return "redirect:/orders/" + id;

        model.addAttribute("user", user.get());
        model.addAttribute("order", order);
        model.addAttribute("participantCount", orderService.getSelectionsForOrder(order).size());
        model.addAttribute("missingTotal", missingTotal != null);
        model.addAttribute("currentShare", orderService.getSplitShare(order));
        model.addAttribute("orderSubtotal", orderService.getTotalForOrder(order));
        return "order-close";
    }

    @PostMapping("/{id}/close")
    public String closeOrder(@PathVariable Long id,
                             @RequestParam(required = false) BigDecimal tipAmount,
                             @RequestParam(required = false) BigDecimal totalAmount,
                             @RequestParam(required = false) String paypalLink,
                             @RequestParam(required = false) String weroLink,
                             @RequestParam(required = false) String paidByName,
                             @RequestParam(required = false) BigDecimal splitTotal,
                             @RequestParam(required = false) BigDecimal splitPerPerson,
                             HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        Optional<FoodOrder> orderOpt = orderService.findOrder(id);
        if (orderOpt.isEmpty()) return "redirect:/orders/dashboard";

        FoodOrder order = orderOpt.get();
        if (user.isEmpty() || !order.getCreator().getId().equals(user.get().getId()))
            return "redirect:/orders/" + id;

        // Cost split where only a price per person was entered: total = price × participants
        if (order.isSplitOrder() && splitTotal == null && splitPerPerson != null && splitPerPerson.signum() > 0) {
            int participants = orderService.getSelectionsForOrder(order).size();
            if (participants > 0) splitTotal = splitPerPerson.multiply(BigDecimal.valueOf(participants));
        }

        // A split order can only be closed once the total amount is known
        if (order.isSplitOrder() && (splitTotal == null || splitTotal.compareTo(BigDecimal.ZERO) <= 0))
            return "redirect:/orders/" + id + "/close?missingTotal";

        // Item order where only the total paid was entered: the tip is the difference to the order sum
        BigDecimal tip = tipAmount;
        if (!order.isSplitOrder() && tip == null && totalAmount != null) {
            BigDecimal diff = totalAmount.subtract(orderService.getTotalForOrder(order));
            if (diff.signum() >= 0) tip = diff;
        }

        // Save tip / total, links and payer before closing
        orderService.updateOrder(order.getId(), order.getRestaurant(), order.getPlaceName(), order.getOrderDate(),
                tip, paypalLink, weroLink, order.getLocation(), paidByName, splitTotal);
        orderService.closeOrder(id);
        return "redirect:/orders/" + id;
    }

    @PostMapping("/{id}/archive")
    public String archiveOrder(@PathVariable Long id, HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        orderService.findOrder(id).ifPresent(order -> {
            if (user.isPresent() && order.getCreator().getId().equals(user.get().getId()))
                orderService.archiveOrder(id);
        });
        return "redirect:/orders/dashboard";
    }

    @PostMapping("/{id}/reopen")
    public String reopenOrder(@PathVariable Long id, HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        orderService.findOrder(id).ifPresent(order -> {
            if (user.isPresent() && order.getCreator().getId().equals(user.get().getId()))
                orderService.reopenOrder(id);
        });
        return "redirect:/orders/" + id;
    }

    // ── Manage items in item list (on the order page or the hidden list page) ──
    // Who may change a list and where the edit goes back to: see ItemListAccess

    @PostMapping("/itemlist/{listId}/items/add")
    public String addItem(@PathVariable Long listId,
                          @RequestParam String name,
                          @RequestParam(required = false) BigDecimal price,
                          @RequestParam(required = false) String description,
                          @RequestParam(required = false) List<DayOfWeek> days,
                          @RequestParam(required = false) Long categoryId,
                          @RequestParam(required = false) String imageUrl,
                          @RequestParam(required = false) MultipartFile imageFile,
                          @RequestParam(required = false) Long orderId,
                          HttpServletRequest request,
                          RedirectAttributes redirect) throws Exception {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        if (listAccess.editableList(listId, user.get(), orderId).isPresent()) {
            try {
                orderService.addItem(listId, name, price, description, days, categoryId, optionInputs(request),
                        imageUrl, imageFile);
            } catch (OrderService.InvalidItemException e) {
                redirect.addFlashAttribute("itemError", "\"" + name.trim() + "\" was not added: " + e.getMessage());
            }
        }
        return ItemListAccess.back(listId, orderId);
    }

    @PostMapping("/itemlist/{listId}/items/{itemId}/delete")
    public String deleteItem(@PathVariable Long listId,
                             @PathVariable Long itemId,
                             @RequestParam(required = false) Long orderId,
                             HttpServletRequest request,
                             Model model,
                             RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        boolean deleteFailed = false;

        try {
            if (listAccess.editableItem(listId, itemId, user.get(), orderId).isPresent()) {
                orderService.deleteItem(itemId);
            }
        } catch (IllegalStateException e) {
            deleteFailed = true;
        }

        if (deleteFailed && orderId != null && orderService.findOrder(orderId).isPresent()) {
            model.addAttribute("deleteError", true);
            return buildOrderDetailModel(orderId, user.get(), model, false);
        }
        if (deleteFailed) {
            redirect.addFlashAttribute("itemError", "The item was not deleted: someone has already ordered it.");
        }

        return ItemListAccess.back(listId, orderId);
    }

    // ── Save user selection ───────────────────────────────────────────────────

    @PostMapping("/{id}/select")
    public String saveSelection(@PathVariable Long id,
                                @RequestParam MultiValueMap<String, String> params,
                                @RequestParam(required = false) String confirmedOrdered,
                                HttpServletRequest request,
                                Model model,
                                RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        Optional<FoodOrder> orderOpt = orderService.findOrder(id);
        if (orderOpt.isEmpty()) return "redirect:/orders/dashboard";

        FoodOrder order = orderOpt.get();
        if (order.isSplitOrder()) return "redirect:/orders/" + id;

        // If order is ORDERED and user hasn't confirmed, show warning modal
        if (order.getStatus() == FoodOrder.OrderStatus.ORDERED
                && !"yes".equals(confirmedOrdered)) {
            // Re-render the order detail page with a flag to show the confirm modal
            return buildOrderDetailModel(id, user.get(), model, true);
        }

        boolean wasParticipant = orderService.takesPart(order, user.get());
        try {
            orderService.saveSelection(id, user.get(), dishesOf(params));
        } catch (OrderService.InvalidSelectionException e) {
            model.addAttribute("selectionError", e.getMessage());
            return buildOrderDetailModel(id, user.get(), model, false);
        }
        celebrateIfJoined(order, user.get(), wasParticipant, redirect);
        return "redirect:/orders/" + id;
    }

    /**
     * After someone joined an order (their first dish in it, or a cost split): if that
     * is their 10th (25th, 50th, …) order, the next page celebrates it.
     */
    private void celebrateIfJoined(FoodOrder order, AppUser user, boolean wasParticipant,
                                   RedirectAttributes redirect) {
        if (wasParticipant || !orderService.takesPart(order, user)) return;
        int milestone = momentService.celebrateMilestone(user);
        if (milestone > 0) redirect.addFlashAttribute("milestone", milestone);
    }

    /**
     * The dishes of the selection form: qty_<item> = number of dishes; for dish n (0-based)
     * opt_<item>_<n> = option(s) picked for it and comment_<item>_<n> = its comment, e.g. "no onions".
     */
    private static Map<Long, List<OrderService.Dish>> dishesOf(MultiValueMap<String, String> params) {
        Map<Long, List<OrderService.Dish>> units = new LinkedHashMap<>();
        for (String key : params.keySet()) {
            if (!key.startsWith("qty_")) continue;
            long itemId;
            int qty;
            try {
                itemId = Long.parseLong(key.substring(4));
                qty = Math.min(Integer.parseInt(params.getFirst(key).trim()), MAX_QUANTITY);
            } catch (NumberFormatException | NullPointerException e) {
                continue;
            }
            List<OrderService.Dish> dishes = new ArrayList<>();
            for (int n = 0; n < qty; n++) {
                Set<Long> picked = new HashSet<>();
                for (String value : params.getOrDefault("opt_" + itemId + "_" + n, List.of())) {
                    try { picked.add(Long.parseLong(value.trim())); } catch (NumberFormatException ignored) {}
                }
                dishes.add(new OrderService.Dish(picked, params.getFirst("comment_" + itemId + "_" + n)));
            }
            if (!dishes.isEmpty()) units.put(itemId, dishes);
        }
        return units;
    }

    // ── Suggest a dish: anyone puts a dish the list is missing on it ──────────

    /**
     * "Suggest a dish" while the order is open. The dialog sends along what is picked on
     * the page right now (carrySelection), which is saved first, so picks not saved yet
     * aren't lost when the page reloads. With addToOrder one of the new dish goes into
     * the user's order.
     */
    @PostMapping("/{id}/suggest")
    public String suggestItem(@PathVariable Long id,
                              @RequestParam MultiValueMap<String, String> params,
                              HttpServletRequest request,
                              RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<FoodOrder> orderOpt = orderService.findOrder(id);
        if (orderOpt.isEmpty()) return "redirect:/orders/dashboard";
        FoodOrder order = orderOpt.get();
        if (order.isSplitOrder() || order.getItemList() == null) return "redirect:/orders/" + id;
        if (order.getStatus() != FoodOrder.OrderStatus.OPEN) {
            redirect.addFlashAttribute("itemError", "The order is no longer open, so no dishes can be suggested.");
            return "redirect:/orders/" + id;
        }

        boolean wasParticipant = orderService.takesPart(order, user.get());
        if (params.containsKey("carrySelection")) {
            try {
                orderService.saveSelection(id, user.get(), dishesOf(params));
            } catch (OrderService.InvalidSelectionException e) {
                // The dialog checks this before sending; keep what was saved before
                redirect.addFlashAttribute("selectionWarning", e.getMessage());
            }
        }

        String name = params.getFirst("suggestName");
        boolean addToOrder = params.containsKey("suggestAddToOrder");
        Item item;
        try {
            item = orderService.suggestItem(order, user.get(), name,
                    MenuPrices.parse(params.getFirst("suggestPrice")),
                    params.getFirst("suggestDescription"), parseId(params.getFirst("suggestCategoryId")));
        } catch (OrderService.InvalidItemException e) {
            // Open the dialog again with what was entered
            Map<String, String> entered = new HashMap<>();
            entered.put("name", name);
            entered.put("price", params.getFirst("suggestPrice"));
            entered.put("description", params.getFirst("suggestDescription"));
            entered.put("categoryId", params.getFirst("suggestCategoryId"));
            entered.put("addToOrder", String.valueOf(addToOrder));
            redirect.addFlashAttribute("suggestionError", e.getMessage());
            redirect.addFlashAttribute("suggestionForm", entered);
            return "redirect:/orders/" + id;
        }

        if (addToOrder) orderService.addDish(order, user.get(), item);
        celebrateIfJoined(order, user.get(), wasParticipant, redirect);
        redirect.addFlashAttribute("suggestionNotice", "\"" + item.getName() + "\" is on the menu now."
                + (addToOrder ? " One is in your order." : " Pick it like any other dish."));
        return "redirect:/orders/" + id + "#item-" + item.getId();
    }

    /**
     * Takes a suggested dish off the list again: the order's creator or whoever suggested it.
     * Their own picks of it in this order go with it; picked by anyone else, it stays.
     */
    @PostMapping("/{id}/suggestions/{itemId}/delete")
    public String removeSuggestion(@PathVariable Long id,
                                   @PathVariable Long itemId,
                                   HttpServletRequest request,
                                   RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<FoodOrder> order = orderService.findOrder(id);
        if (order.isEmpty()) return "redirect:/orders/dashboard";

        Optional<Item> item = orderService.findItem(itemId);
        if (item.isPresent() && OrderService.mayRemoveSuggestion(item.get(), order.get(), user.get())) {
            String name = item.get().getName();
            try {
                orderService.removeSuggestion(item.get(), order.get(), user.get());
                redirect.addFlashAttribute("suggestionNotice", "\"" + name + "\" was taken off the menu.");
            } catch (IllegalStateException e) {
                redirect.addFlashAttribute("itemError", "\"" + name + "\" can't be taken off the menu: "
                        + e.getMessage());
            }
        }
        return "redirect:/orders/" + id;
    }

    /** The list's creator keeps a suggested dish as one of the list's own items. */
    @PostMapping("/itemlist/{listId}/items/{itemId}/accept")
    public String acceptSuggestion(@PathVariable Long listId,
                                   @PathVariable Long itemId,
                                   @RequestParam(required = false) Long orderId,
                                   HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        listAccess.editableItem(listId, itemId, user.get(), orderId)
                .ifPresent(item -> orderService.acceptSuggestion(item.getId()));
        return ItemListAccess.back(listId, orderId, "item-" + itemId);
    }

    private static Long parseId(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ── Split orders: join / leave ────────────────────────────────────────────

    @PostMapping("/{id}/join")
    public String joinSplitOrder(@PathVariable Long id, HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<FoodOrder> order = orderService.findOrder(id);
        if (order.isEmpty()) return "redirect:/orders/dashboard";
        boolean wasParticipant = orderService.takesPart(order.get(), user.get());
        orderService.joinSplitOrder(id, user.get());
        celebrateIfJoined(order.get(), user.get(), wasParticipant, redirect);
        return "redirect:/orders/" + id;
    }

    // ── Say thanks to the people who did the work ─────────────────────────────

    @PostMapping("/{id}/thanks")
    public String sayThanks(@PathVariable Long id, HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<FoodOrder> order = orderService.findOrder(id);
        if (order.isEmpty()) return "redirect:/orders/dashboard";
        if (thanksService.thank(order.get(), user.get())) redirect.addFlashAttribute("thanksSent", true);
        return "redirect:/orders/" + id + "#my-summary";
    }

    @PostMapping("/{id}/leave")
    public String leaveSplitOrder(@PathVariable Long id, HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        orderService.leaveSplitOrder(id, user.get());
        return "redirect:/orders/" + id;
    }

    // ── Notes: one per user and order, private or public ──────────────────────

    @PostMapping("/{id}/note")
    public String saveNote(@PathVariable Long id,
                           @RequestParam(required = false) String text,
                           @RequestParam(required = false, defaultValue = "false") boolean publicNote,
                           HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<FoodOrder> order = orderService.findOrder(id);
        if (order.isEmpty()) return "redirect:/orders/dashboard";
        noteService.saveNote(order.get(), user.get(), text, publicNote);
        return "redirect:/orders/" + id + "#notes";
    }

    @PostMapping("/{id}/note/delete")
    public String deleteNote(@PathVariable Long id, HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<FoodOrder> order = orderService.findOrder(id);
        if (order.isEmpty()) return "redirect:/orders/dashboard";
        noteService.deleteNote(order.get(), user.get());
        return "redirect:/orders/" + id + "#notes";
    }

    // Phone book shown in the call dialog: the restaurant's own entry first, then the
    // contacts at the order's location
    private List<Contact> contactsForPhoneLookup(FoodOrder order) {
        List<Contact> contacts = new ArrayList<>(contactService.getAllContacts());
        Long restaurantContactId = order.getRestaurant() != null && order.getRestaurant().getContact() != null
                ? order.getRestaurant().getContact().getId() : null;
        contacts.sort(Comparator
                .comparing((Contact c) -> !c.getId().equals(restaurantContactId))
                .thenComparing(c -> order.getLocation() != null && c.getLocation() != order.getLocation()));
        return contacts;
    }

    private String toJson(Object value) {
        return jsonMapper.writeValueAsString(value);
    }

    private String buildOrderDetailModel(Long orderId, AppUser currentUser,
                                         Model model, boolean showOrderedWarning) {
        Optional<FoodOrder> orderOpt = orderService.findOrder(orderId);
        if (orderOpt.isEmpty()) return "redirect:/orders/dashboard";

        FoodOrder order = orderOpt.get();
        List<UserOrderSelection> selections = orderService.getSelectionsForOrder(order);
        Optional<UserOrderSelection> mySelection = selections.stream()
                .filter(s -> s.getUser().getId().equals(currentUser.getId()))
                .findFirst();

        BigDecimal total = orderService.getTotalForOrder(order);
        BigDecimal tipPerPerson = orderService.getTipPerPerson(order);
        // Tip share on item orders, cost share on split orders
        BigDecimal perPersonCharge = orderService.getPerPersonCharge(order);
        BigDecimal myTotal = orderService.getTotalWithTipForUser(order, currentUser);

        // Number of dishes per item, and per dish what was picked as JSON, e.g.
        // [{"o":[5],"c":"no onions"},{"o":[5],"c":null}] for two curries with chicken,
        // one of them without onions (o = option ids, c = comment)
        Map<Long, Integer> itemQuantities = new java.util.HashMap<>();
        Map<Long, String> itemUnits = new java.util.HashMap<>();
        mySelection.ifPresent(sel -> {
            Map<Long, List<Map<String, Object>>> units = new java.util.HashMap<>();
            for (SelectionItem si : sel.getItems()) {
                Long itemId = si.getItem().getId();
                itemQuantities.merge(itemId, si.getQuantity(), Integer::sum);
                Map<String, Object> dish = new java.util.HashMap<>();
                dish.put("o", si.getOptions().stream().map(ItemOption::getId).collect(Collectors.toList()));
                dish.put("c", si.getComment());
                List<Map<String, Object>> dishes = units.computeIfAbsent(itemId, k -> new ArrayList<>());
                for (int n = 0; n < si.getQuantity(); n++) dishes.add(dish);
            }
            units.forEach((itemId, dishes) -> itemUnits.put(itemId, toJson(dishes)));
        });
        // Menu of the order's weekday: items offered that day, plus anything the current
        // user already picked (e.g. before the date was changed) so it can't vanish
        // silently on the next save. Those come first and are flagged on their cards.
        // The rest is listed for the owner only.
        DayOfWeek orderDay = order.getOrderDate().getDayOfWeek();
        List<Item> menuItems = new ArrayList<>();
        List<Item> myOffDayItems = new ArrayList<>();
        List<Item> otherDayItems = new ArrayList<>();
        Set<Long> offDayItemIds = new HashSet<>();
        boolean listHasDayItems = false;
        List<ItemCategory> categories = order.getItemList() != null ? order.getItemList().getCategories() : List.of();
        // All items of the list in the order of the categories ("Lunch menu" first, then "Pizza", ...)
        List<Item> listItems = order.getItemList() != null
                ? MenuSection.itemsOf(MenuSection.group(categories, order.getItemList().getItems())) : List.of();
        Map<Long, Integer> categoryItemCounts = new java.util.HashMap<>();
        for (Item item : listItems) {
            if (item.getCategory() != null) categoryItemCounts.merge(item.getCategory().getId(), 1, Integer::sum);
            if (!item.isEveryDay()) listHasDayItems = true;
            if (item.isAvailableOn(orderDay)) {
                menuItems.add(item);
                continue;
            }
            offDayItemIds.add(item.getId());
            if (itemQuantities.containsKey(item.getId())) {
                myOffDayItems.add(item);
            } else {
                otherDayItems.add(item);
            }
        }
        // The day's menu grouped by category, each with its heading and note.
        // Own picks from another day's menu come first, without a heading (flagged on their cards).
        List<MenuSection> menuSections = MenuSection.dayMenu(categories, menuItems, myOffDayItems);
        menuItems.addAll(0, myOffDayItems);

        // Picks from another day's menu, by anyone (own picks first): items picked while the
        // order was for another day (or before the item's days changed). They stay in the
        // order and are flagged in the summary and the phone dialog. Pickers per item for the dialog.
        List<SelectionItem> offDayPicks = selections.stream()
                .sorted(Comparator.comparing((UserOrderSelection sel) -> !sel.getUser().getId().equals(currentUser.getId())))
                .flatMap(sel -> sel.getItems().stream())
                .filter(si -> offDayItemIds.contains(si.getItem().getId()))
                .toList();
        Map<Long, String> offDayPickers = new java.util.LinkedHashMap<>();
        // One name per person, also when someone picked two variants (curry with chicken and with beef)
        offDayPicks.forEach(si -> offDayPickers.merge(si.getItem().getId(),
                si.getSelection().getUser().getName(),
                (a, b) -> List.of(a.split(", ")).contains(b) ? a : a + ", " + b));

        Map<Long, java.math.BigDecimal> participantTotals = new java.util.HashMap<>();
        selections.forEach(sel ->
                participantTotals.put(sel.getId(), sel.getSubtotal().add(perPersonCharge))
        );

        long unpaidCount = selections.stream()
                .filter(s -> orderService.isParticipant(s) && !s.isPaid() && !s.isMarkedPaidByOwner())
                .count();
        BigDecimal unpaidAmount = selections.stream()
                .filter(s -> orderService.isParticipant(s) && !s.isPaid() && !s.isMarkedPaidByOwner())
                .map(s -> s.getSubtotal().add(perPersonCharge))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        model.addAttribute("user", currentUser);
        model.addAttribute("order", order);
        model.addAttribute("selections", selections);
        model.addAttribute("mySelection", mySelection.orElse(null));
        model.addAttribute("total", total);
        model.addAttribute("tipPerPerson", tipPerPerson);
        model.addAttribute("myTotal", myTotal);
        model.addAttribute("iParticipate", mySelection.map(orderService::isParticipant).orElse(false));
        model.addAttribute("splitShare", orderService.getSplitShare(order));
        model.addAttribute("itemQuantities", itemQuantities);
        model.addAttribute("itemUnits", itemUnits);
        model.addAttribute("menuItems", menuItems);
        model.addAttribute("menuSections", menuSections);
        model.addAttribute("showMenuSections", MenuSection.hasCategories(menuSections));
        model.addAttribute("showMenuSectionNav", MenuSection.headedCount(menuSections) > 2);
        model.addAttribute("categories", categories);
        model.addAttribute("categoryItemCounts", categoryItemCounts);
        model.addAttribute("listItems", listItems);
        model.addAttribute("categoryMaxName", ItemCategory.MAX_NAME_LENGTH);
        model.addAttribute("categoryMaxNote", ItemCategory.MAX_NOTE_LENGTH);
        model.addAttribute("otherDayItems", otherDayItems);
        model.addAttribute("offDayItemIds", offDayItemIds);
        model.addAttribute("offDayPicks", offDayPicks);
        model.addAttribute("myOffDayItems", myOffDayItems);
        model.addAttribute("offDayPickers", offDayPickers);
        model.addAttribute("listHasDayItems", listHasDayItems);
        model.addAttribute("orderDay", orderDay);
        model.addAttribute("orderDayName", Weekdays.fullName(orderDay));
        // For the restaurant's hours in the phone dialog: open right now or not, by the
        // time where the restaurants are (TimeConfig)
        model.addAttribute("now", LocalDateTime.now(clock));
        model.addAttribute("weekdayOptions", Weekdays.OPTIONS);
        model.addAttribute("participantTotals", participantTotals);
        model.addAttribute("grandTotal", total.add(order.getTipAmount() != null ? order.getTipAmount() : java.math.BigDecimal.ZERO));
        // The phone order: every variant (options, comment) on its own line, in the order
        // of the categories, so the list on the phone follows the menu
        model.addAttribute("phoneOrderLines", OrderService.getOrderLines(listItems, selections));
        model.addAttribute("isOwner", order.getCreator().getId().equals(currentUser.getId()));
        // Items and the menu files belong to the list, which can be someone else's (lists are reused).
        // They are edited while the order is being put together; a closed or archived order only
        // shows what was ordered (its day's menu is gone), so the list is maintained on an active order.
        boolean listOwner = order.getItemList() != null && ItemListAccess.isCreator(order.getItemList(), currentUser);
        boolean orderActive = order.getStatus() == FoodOrder.OrderStatus.OPEN
                || order.getStatus() == FoodOrder.OrderStatus.ORDERED;
        model.addAttribute("canEditList", listOwner && orderActive);
        // Everyone else may put a dish the list is missing on it while the order is open
        model.addAttribute("canSuggest", !order.isSplitOrder() && order.getItemList() != null && !listOwner
                && order.getStatus() == FoodOrder.OrderStatus.OPEN);
        model.addAttribute("suggestionMaxName", OrderService.SUGGESTION_MAX_NAME_LENGTH);
        // Suggested dishes the current user may take off the list again (the list's creator may delete any item)
        model.addAttribute("removableSuggestionIds", listItems.stream()
                .filter(item -> OrderService.mayRemoveSuggestion(item, order, currentUser))
                .map(Item::getId)
                .collect(Collectors.toSet()));
        model.addAttribute("unpaidCount", unpaidCount);
        model.addAttribute("unpaidAmount", unpaidAmount);
        model.addAttribute("paymentMethods", UserOrderSelection.PaymentMethod.values());
        model.addAttribute("showOrderedWarning", showOrderedWarning);
        model.addAttribute("contacts", contactsForPhoneLookup(order));
        model.addAttribute("notes", noteService.getVisibleNotes(order, currentUser));
        model.addAttribute("myNote", noteService.findNote(order, currentUser).orElse(null));
        model.addAttribute("noteMaxLength", OrderNote.MAX_LENGTH);

        // Saying thanks to the creator (and whoever phoned it through or advanced the money); 🙏 next to everyone who did
        boolean mayThank = thanksService.mayThank(order, mySelection.orElse(null), currentUser);
        model.addAttribute("mayThank", mayThank);
        model.addAttribute("hasThanked", mayThank && thanksService.hasThanked(order, currentUser));
        model.addAttribute("thankRecipients", ThanksService.namesLabel(ThanksService.recipientsFor(order, currentUser)));
        model.addAttribute("thankerIds", thanksService.thankerIds(order));

        // Little celebrations: a milestone right after joining (flash attribute from saving),
        // and everyone having paid back the creator or whoever advanced the money
        Object preview = model.getAttribute("momentPreview");
        Object milestone = model.getAttribute("milestone");
        if ("milestone".equals(preview)) {
            milestone = Math.max(1, momentService.journey(currentUser).getOrderCount());
        }
        if (milestone instanceof Integer count) {
            model.addAttribute("milestoneMoment", momentService.milestone(currentUser, count));
        }
        model.addAttribute("paidBack", "paid-back".equals(preview)
                ? momentService.paidBackPreview(order, selections, currentUser)
                : momentService.paidBack(order, selections, currentUser, LocalDateTime.now()));
        model.addAttribute("momentPreviewOn", preview != null);

        // "The usual?" for someone who hasn't picked anything yet
        boolean nothingPicked = mySelection.map(sel -> sel.getItems().isEmpty()).orElse(true);
        model.addAttribute("usual", nothingPicked && !order.isSplitOrder()
                ? usualDishService.findUsual(order, currentUser, menuItems) : null);
        return "order-detail";
    }

    // ── Mark paid ─────────────────────────────────────────────────────────────

    @PostMapping("/selection/{selId}/pay")
    public String markPaid(@PathVariable Long selId,
                           @RequestParam String method,
                           @RequestParam Long orderId,
                           HttpServletRequest request,
                           RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        orderService.findSelection(selId).ifPresent(sel -> {
            if (sel.getUser().getId().equals(user.get().getId())) {
                orderService.markSelfPaid(selId, UserOrderSelection.PaymentMethod.valueOf(method));
                // Right after paying is the moment to say thanks: the button lights up
                redirect.addFlashAttribute("justPaid", true);
            }
        });
        return "redirect:/orders/" + orderId;
    }

    @PostMapping("/selection/{selId}/owner-paid")
    public String ownerMarkPaid(@PathVariable Long selId,
                                @RequestParam Long orderId,
                                @RequestParam String method,
                                HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        orderService.findSelection(selId).ifPresent(sel -> {
            if (user.isPresent() && sel.getOrder().getCreator().getId().equals(user.get().getId()))
                orderService.markPaidByOwner(selId, UserOrderSelection.PaymentMethod.valueOf(method));
        });
        return "redirect:/orders/" + orderId;
    }

    @PostMapping("/selection/{selId}/owner-unpaid")
    public String ownerUnmarkPaid(@PathVariable Long selId,
                                  @RequestParam Long orderId,
                                  HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        orderService.findSelection(selId).ifPresent(sel -> {
            if (user.isPresent() && sel.getOrder().getCreator().getId().equals(user.get().getId()))
                orderService.unmarkPaidByOwner(selId);
        });
        return "redirect:/orders/" + orderId;
    }

    @PostMapping("/selection/{selId}/unpay")
    public String unpay(@PathVariable Long selId,
                        @RequestParam Long orderId,
                        HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        orderService.findSelection(selId).ifPresent(sel -> {
            if (user.isPresent() && sel.getUser().getId().equals(user.get().getId()))
                orderService.unpaySelf(selId);
        });
        return "redirect:/orders/" + orderId;
    }

    @GetMapping("/itemlist/{listId}/items/{itemId}/edit")
    public String editItemForm(@PathVariable Long listId,
                               @PathVariable Long itemId,
                               @RequestParam(required = false) Long orderId,
                               HttpServletRequest request,
                               Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        Optional<Item> itemOpt = listAccess.editableItem(listId, itemId, user.get(), orderId);
        if (itemOpt.isEmpty()) return ItemListAccess.back(listId, orderId);

        Item item = itemOpt.get();
        model.addAttribute("user", user.get());
        model.addAttribute("itemList", item.getItemList());
        model.addAttribute("item", item);
        model.addAttribute("categories", item.getItemList().getCategories());
        model.addAttribute("orderId", orderId);
        model.addAttribute("weekdayOptions", Weekdays.OPTIONS);
        // Once ordered, the item keeps having (or not having) a base price, its ordered
        // options can't be removed, and new prices have to be signed for (in blood)
        boolean ordered = orderService.isItemOrdered(item.getId());
        model.addAttribute("itemOrdered", ordered);
        model.addAttribute("orderedOptionIds", orderService.getOrderedOptionIds(item));
        model.addAttribute("itemUsage", ordered ? orderService.getItemUsage(item.getId()) : null);
        return "item-edit";
    }

    @PostMapping("/itemlist/{listId}/items/{itemId}/edit")
    public String editItem(@PathVariable Long listId,
                           @PathVariable Long itemId,
                           @RequestParam String name,
                           @RequestParam(required = false) BigDecimal price,
                           @RequestParam(required = false) String description,
                           @RequestParam(required = false) List<DayOfWeek> days,
                           @RequestParam(required = false) Long categoryId,
                           @RequestParam(required = false) String imageUrl,
                           @RequestParam(required = false) MultipartFile imageFile,
                           @RequestParam(required = false) Long orderId,
                           @RequestParam(required = false, defaultValue = "false") boolean priceChangeConfirmed,
                           HttpServletRequest request,
                           RedirectAttributes redirect) throws Exception {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        if (listAccess.editableItem(listId, itemId, user.get(), orderId).isPresent()) {
            try {
                orderService.updateItem(itemId, name, price, description, days, categoryId, optionInputs(request),
                        imageUrl, imageFile, priceChangeConfirmed);
            } catch (OrderService.InvalidItemException e) {
                redirect.addFlashAttribute("itemError", e.getMessage());
                return "redirect:/orders/itemlist/" + listId + "/items/" + itemId + "/edit"
                        + (orderId != null ? "?orderId=" + orderId : "");
            }
        }
        return ItemListAccess.back(listId, orderId);
    }

    @PostMapping("/itemlist/{listId}/rename")
    public String renameItemList(@PathVariable Long listId,
                                 @RequestParam String name,
                                 @RequestParam(required = false) Long orderId,
                                 HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        listAccess.editableList(listId, user.get(), orderId).ifPresent(list -> orderService.renameItemList(listId, name));
        return ItemListAccess.back(listId, orderId);
    }

    @PostMapping("/{id}/mark-ordered")
    public String markOrdered(@PathVariable Long id,
                              @RequestParam String contactName,
                              HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        orderService.findOrder(id).ifPresent(order -> {
            if (!order.isSplitOrder() && (order.getStatus() == FoodOrder.OrderStatus.OPEN ||
                    order.getStatus() == FoodOrder.OrderStatus.ORDERED))
                orderService.markAsOrdered(id, contactName, user.get());
        });
        return "redirect:/orders/" + id;
    }
}
