package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.ItemList;
import com.nameapp.service.AppUserService;
import com.nameapp.service.ItemCategoryService;
import com.nameapp.service.ItemCategoryService.CategoryException;
import com.nameapp.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;

/**
 * Categories of a menu list ("Lunch menu", "Pizza") on the order page: add, edit,
 * reorder, delete and put items into them. Only the list's creator may do that.
 * After each action the order page opens the categories panel again.
 */
@Controller
@RequestMapping("/orders/itemlist/{listId}/categories")
public class ItemCategoryController {

    private final ItemCategoryService categoryService;
    private final OrderService orderService;
    private final AppUserService userService;

    public ItemCategoryController(ItemCategoryService categoryService, OrderService orderService,
                                  AppUserService userService) {
        this.categoryService = categoryService;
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

    private Optional<ItemList> ownList(Long listId, AppUser user) {
        return orderService.findItemList(listId)
                .filter(list -> list.getCreator() != null && list.getCreator().getId().equals(user.getId()));
    }

    private static String back(Long orderId, RedirectAttributes redirect) {
        if (orderId == null) return "redirect:/orders/dashboard";
        redirect.addFlashAttribute("openCategories", true);
        return "redirect:/orders/" + orderId + "#categories";
    }

    @PostMapping("/add")
    public String add(@PathVariable Long listId,
                      @RequestParam(required = false) String name,
                      @RequestParam(required = false) String note,
                      @RequestParam(required = false) Long orderId,
                      HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId, redirect);

        try {
            categoryService.add(list.get(), name, note);
        } catch (CategoryException e) {
            redirect.addFlashAttribute("categoryError", e.getMessage());
        }
        return back(orderId, redirect);
    }

    @PostMapping("/{categoryId}/edit")
    public String edit(@PathVariable Long listId,
                       @PathVariable Long categoryId,
                       @RequestParam(required = false) String name,
                       @RequestParam(required = false) String note,
                       @RequestParam(required = false) Long orderId,
                       HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId, redirect);

        try {
            categoryService.update(list.get(), categoryId, name, note);
        } catch (CategoryException e) {
            redirect.addFlashAttribute("categoryError", e.getMessage());
        }
        return back(orderId, redirect);
    }

    @PostMapping("/{categoryId}/move")
    public String move(@PathVariable Long listId,
                       @PathVariable Long categoryId,
                       @RequestParam(required = false, defaultValue = "up") String direction,
                       @RequestParam(required = false) Long orderId,
                       HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        ownList(listId, user.get()).ifPresent(list ->
                categoryService.move(list, categoryId, !"down".equalsIgnoreCase(direction)));
        return back(orderId, redirect);
    }

    @PostMapping("/{categoryId}/delete")
    public String delete(@PathVariable Long listId,
                         @PathVariable Long categoryId,
                         @RequestParam(required = false) Long orderId,
                         HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        ownList(listId, user.get()).ifPresent(list -> categoryService.delete(list, categoryId));
        return back(orderId, redirect);
    }

    /** "Sort items": one select per item, sent as cat_{itemId} = category id or empty. */
    @PostMapping("/assign")
    public String assign(@PathVariable Long listId,
                         @RequestParam Map<String, String> params,
                         @RequestParam(required = false) Long orderId,
                         HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId, redirect);

        Map<Long, Long> categoryByItem = new HashMap<>();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!entry.getKey().startsWith("cat_")) continue;
            try {
                Long itemId = Long.parseLong(entry.getKey().substring(4));
                String value = entry.getValue();
                categoryByItem.put(itemId, value == null || value.isBlank() ? null : Long.parseLong(value.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        int changed = categoryService.assign(list.get(), categoryByItem);
        redirect.addFlashAttribute("categoryNotice", changed == 0 ? "Nothing changed."
                : changed == 1 ? "1 item moved." : changed + " items moved.");
        return back(orderId, redirect);
    }
}
