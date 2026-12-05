package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.Item;
import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.model.MenuSection;
import com.nameapp.model.Weekdays;
import com.nameapp.service.AppUserService;
import com.nameapp.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Hidden item-list pages (not linked anywhere, listed on /links): an overview of all
 * lists with a switch to hide them from the "New Order" form, and one page per list to
 * edit everything about it without an order: name, items, categories, menu files.
 * Every logged-in user may edit every list there (see {@link ItemListAccess}); the
 * actions are the ones of the order page, sent without an orderId, so they come back here.
 */
@Controller
@RequestMapping("/orders/itemlists")
public class ItemListController {

    private final OrderService orderService;
    private final AppUserService userService;

    public ItemListController(OrderService orderService, AppUserService userService) {
        this.orderService = orderService;
        this.userService = userService;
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

        model.addAttribute("user", user.get());
        model.addAttribute("itemLists", orderService.getAllItemListsNewestFirst());
        model.addAttribute("usage", orderService.getItemListUsage());
        model.addAttribute("noUsage", OrderService.ItemListUsage.NONE);
        return "itemlists";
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
        // For the shared editors (fragments/list-editor.html)
        model.addAttribute("categories", categories);
        model.addAttribute("categoryItemCounts", categoryItemCounts);
        model.addAttribute("categoryMaxName", ItemCategory.MAX_NAME_LENGTH);
        model.addAttribute("categoryMaxNote", ItemCategory.MAX_NOTE_LENGTH);
        model.addAttribute("weekdayOptions", Weekdays.OPTIONS);
        return "itemlist-edit";
    }
}
