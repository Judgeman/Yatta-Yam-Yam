package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.Item;
import com.nameapp.model.ItemList;
import com.nameapp.service.OrderService;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Who may change an item list (its name, items, categories and menu files), and where
 * an edit goes back to. Lists are changed in two places:
 * <ul>
 *   <li>on an order page ({@code orderId} given): only the list's creator, and the edit
 *       goes back to that order;</li>
 *   <li>on the hidden list page {@code /orders/itemlists/{listId}} (no {@code orderId}):
 *       everyone, as on the other hidden admin pages, and the edit goes back to that page.</li>
 * </ul>
 * The creator rule keeps the order page tidy for people who reuse someone else's list;
 * it is not a protection, since anyone who knows the hidden page can edit every list.
 */
@Component
public class ItemListAccess {

    private final OrderService orderService;

    public ItemListAccess(OrderService orderService) {
        this.orderService = orderService;
    }

    public static boolean isCreator(ItemList list, AppUser user) {
        return list.getCreator() != null && user != null && list.getCreator().getId().equals(user.getId());
    }

    /** The list, if the user may change it from where the request came from (see the class comment). */
    public Optional<ItemList> editableList(Long listId, AppUser user, Long orderId) {
        return orderService.findItemList(listId)
                .filter(list -> orderId == null || isCreator(list, user));
    }

    /** The item, if it belongs to the list named in the URL and the user may change that list. */
    public Optional<Item> editableItem(Long listId, Long itemId, AppUser user, Long orderId) {
        return editableList(listId, user, orderId).flatMap(list -> orderService.findItem(itemId)
                .filter(item -> item.getItemList() != null && item.getItemList().getId().equals(list.getId())));
    }

    /** Back to the order the edit was made on, or to the list's own page. */
    public static String back(Long listId, Long orderId) {
        return back(listId, orderId, null);
    }

    /** As {@link #back(Long, Long)}, jumping to a part of the page (e.g. "categories"), or none if null. */
    public static String back(Long listId, Long orderId, String anchor) {
        String url = orderId != null ? "/orders/" + orderId : listPage(listId);
        return "redirect:" + url + (anchor != null ? "#" + anchor : "");
    }

    /** The hidden page to edit the list. */
    public static String listPage(Long listId) {
        return "/orders/itemlists/" + listId;
    }
}
