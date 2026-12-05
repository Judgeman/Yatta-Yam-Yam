package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.Item;
import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.model.MenuSection;
import com.nameapp.model.Restaurant;
import com.nameapp.model.Weekdays;
import com.nameapp.service.AppUserService;
import com.nameapp.service.ItemListCopyService;
import com.nameapp.service.OrderService;
import com.nameapp.service.RestaurantService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;

/**
 * Hidden item-list pages (not linked anywhere, listed on /links): an overview of all
 * lists by restaurant with a switch to hide them from the "New Order" form, and one page
 * per list to edit everything about it without an order: name, restaurant, items,
 * categories, menu files; and to copy it, e.g. for new prices.
 * Every logged-in user may edit every list there (see {@link ItemListAccess}); the
 * actions are the ones of the order page, sent without an orderId, so they come back here.
 * Lists from before lists had a restaurant get theirs here.
 */
@Controller
@RequestMapping("/orders/itemlists")
public class ItemListController {

    private final OrderService orderService;
    private final AppUserService userService;
    private final RestaurantService restaurantService;
    private final ItemListCopyService copyService;

    public ItemListController(OrderService orderService, AppUserService userService,
                              RestaurantService restaurantService, ItemListCopyService copyService) {
        this.orderService = orderService;
        this.userService = userService;
        this.restaurantService = restaurantService;
        this.copyService = copyService;
    }

    /** The lists of one restaurant on the overview; restaurant null: lists that have none yet. */
    public record ListGroup(Restaurant restaurant, List<ItemList> lists) {
    }

    // ── Helper: get current user from cookie ─────────────────────────────────

    private Optional<AppUser> currentUser(HttpServletRequest request) {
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

    // Like the order pages: remember where the visitor wanted to go and log in first
    private static String redirectToHome(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String query = request.getQueryString();
        request.getSession().setAttribute("redirectAfterLogin", query != null ? uri + "?" + query : uri);
        return "redirect:/";
    }

    // ── Overview ──────────────────────────────────────────────────────────────

    @GetMapping
    public String overview(HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        // Lists without restaurant first (they still need one), then by location and name
        List<ItemList> lists = orderService.getAllItemListsNewestFirst();
        List<ListGroup> groups = new ArrayList<>();
        List<ItemList> unassigned = lists.stream().filter(l -> l.getRestaurant() == null).toList();
        if (!unassigned.isEmpty()) groups.add(new ListGroup(null, unassigned));
        Map<Long, List<ItemList>> byRestaurant = restaurantService.getItemListsByRestaurant();
        for (List<Restaurant> restaurants : restaurantService.getAllByLocation().values()) {
            for (Restaurant r : restaurants) {
                List<ItemList> own = byRestaurant.get(r.getId());
                if (own != null) groups.add(new ListGroup(r, own));
            }
        }
        // For lists without restaurant: the one their orders were placed at, if that's clear
        Map<Long, Long> suggestions = new HashMap<>();
        for (ItemList list : unassigned) {
            restaurantService.suggestFor(list).ifPresent(r -> suggestions.put(list.getId(), r.getId()));
        }

        model.addAttribute("user", user.get());
        model.addAttribute("itemLists", lists);
        model.addAttribute("groups", groups);
        model.addAttribute("unassignedCount", unassigned.size());
        model.addAttribute("suggestions", suggestions);
        model.addAttribute("restaurantGroups", restaurantService.getAllByLocation());
        model.addAttribute("usage", orderService.getItemListUsage());
        model.addAttribute("noUsage", OrderService.ItemListUsage.NONE);
        return "itemlists";
    }

    /** Gives the list a restaurant; detail=true when sent from the list's own page. */
    @PostMapping("/{listId}/restaurant")
    public String setRestaurant(@PathVariable Long listId,
                                @RequestParam(required = false) Long restaurantId,
                                @RequestParam(required = false, defaultValue = "false") boolean detail,
                                HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        Optional<ItemList> list = orderService.findItemList(listId);
        Optional<Restaurant> restaurant = restaurantService.find(restaurantId);
        if (list.isPresent() && restaurant.isPresent()) {
            restaurantService.setRestaurant(list.get(), restaurant.get());
            redirect.addFlashAttribute("listMessage", "\"" + list.get().getName() + "\" is now a list of "
                    + restaurant.get().getName() + ".");
        } else if (list.isPresent()) {
            redirect.addFlashAttribute("listError", "Choose a restaurant.");
        }
        return detail ? "redirect:" + ItemListAccess.listPage(listId) : "redirect:/orders/itemlists";
    }

    /**
     * Copies the list (e.g. for new prices: the orders with this list keep the old ones)
     * and opens the copy. The copy belongs to the same restaurant; whoever copies is its creator.
     */
    @PostMapping("/{listId}/copy")
    public String copy(@PathVariable Long listId,
                       @RequestParam(required = false) String name,
                       @RequestParam(required = false, defaultValue = "false") boolean hideSource,
                       HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        Optional<ItemList> source = orderService.findItemList(listId);
        if (source.isEmpty()) return "redirect:/orders/itemlists";
        ItemList copy = copyService.copy(source.get(), name, user.get(), null, hideSource);
        redirect.addFlashAttribute("listMessage", "This is a copy of \"" + source.get().getName() + "\""
                + (hideSource ? ", which isn't offered for new orders any more." : ".")
                + " Change the prices here; the orders with the old list keep theirs.");
        return "redirect:" + ItemListAccess.listPage(copy.getId());
    }

    /** Show or hide a list on the "New Order" form; detail=true when sent from the list's own page. */
    @PostMapping("/{listId}/visibility")
    public String setVisibility(@PathVariable Long listId,
                                @RequestParam(required = false, defaultValue = "false") boolean visible,
                                @RequestParam(required = false, defaultValue = "false") boolean detail,
                                HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        orderService.setItemListVisible(listId, visible);
        return detail ? "redirect:" + ItemListAccess.listPage(listId) : "redirect:/orders/itemlists";
    }

    // ── One list ──────────────────────────────────────────────────────────────

    @GetMapping("/{listId}")
    public String listPage(@PathVariable Long listId, HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        Optional<ItemList> listOpt = orderService.findItemList(listId);
        if (listOpt.isEmpty()) return "redirect:/orders/itemlists";
        ItemList list = listOpt.get();

        // All items, by category in the list's order (no weekday filter: this is the whole list)
        List<ItemCategory> categories = list.getCategories();
        List<MenuSection> sections = MenuSection.group(categories, list.getItems());
        List<Item> listItems = MenuSection.itemsOf(sections);
        Map<Long, Integer> categoryItemCounts = new HashMap<>();
        for (Item item : listItems) {
            if (item.getCategory() != null) categoryItemCounts.merge(item.getCategory().getId(), 1, Integer::sum);
        }

        model.addAttribute("user", user.get());
        model.addAttribute("itemList", list);
        model.addAttribute("isCreator", ItemListAccess.isCreator(list, user.get()));
        model.addAttribute("sections", sections);
        model.addAttribute("showSections", MenuSection.hasCategories(sections));
        model.addAttribute("listItems", listItems);
        model.addAttribute("orderedItemIds", orderService.getOrderedItemIds(list));
        model.addAttribute("orders", orderService.getOrdersForItemList(list));
        // Restaurant: the list's own, or for a list without one what its orders suggest
        model.addAttribute("restaurantGroups", restaurantService.getAllByLocation());
        model.addAttribute("selectedRestaurantId", list.getRestaurant() != null ? list.getRestaurant().getId()
                : restaurantService.suggestFor(list).map(Restaurant::getId).orElse(null));
        // For the shared editors (fragments/list-editor.html)
        model.addAttribute("categories", categories);
        model.addAttribute("categoryItemCounts", categoryItemCounts);
        model.addAttribute("categoryMaxName", ItemCategory.MAX_NAME_LENGTH);
        model.addAttribute("categoryMaxNote", ItemCategory.MAX_NOTE_LENGTH);
        model.addAttribute("weekdayOptions", Weekdays.OPTIONS);
        return "itemlist-edit";
    }
}
