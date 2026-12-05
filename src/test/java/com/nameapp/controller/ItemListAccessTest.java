package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.Item;
import com.nameapp.model.ItemList;
import com.nameapp.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ItemListAccessTest {

    private ItemListAccess access;
    private AppUser creator;
    private AppUser someoneElse;
    private ItemList list;
    private Item item;
    private Item itemOfOtherList;

    @BeforeEach
    void setUp() {
        creator = user(1L, "Paul");
        someoneElse = user(2L, "Nik");
        list = new ItemList();
        list.setId(10L);
        list.setCreator(creator);
        item = new Item();
        item.setId(100L);
        item.setItemList(list);
        ItemList otherList = new ItemList();
        otherList.setId(11L);
        otherList.setCreator(creator);
        itemOfOtherList = new Item();
        itemOfOtherList.setId(101L);
        itemOfOtherList.setItemList(otherList);

        OrderService orderService = mock(OrderService.class);
        when(orderService.findItemList(10L)).thenReturn(Optional.of(list));
        when(orderService.findItemList(99L)).thenReturn(Optional.empty());
        when(orderService.findItem(100L)).thenReturn(Optional.of(item));
        when(orderService.findItem(101L)).thenReturn(Optional.of(itemOfOtherList));
        access = new ItemListAccess(orderService);
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setName(name);
        return user;
    }

    @Test
    void onAnOrderPageOnlyTheCreatorMayEdit() {
        assertTrue(access.editableList(10L, creator, 5L).isPresent());
        assertTrue(access.editableList(10L, someoneElse, 5L).isEmpty());
        assertTrue(access.editableItem(10L, 100L, someoneElse, 5L).isEmpty());
    }

    @Test
    void onTheHiddenListPageEveryoneMayEdit() {
        assertTrue(access.editableList(10L, creator, null).isPresent());
        assertTrue(access.editableList(10L, someoneElse, null).isPresent());
        assertEquals(Optional.of(item), access.editableItem(10L, 100L, someoneElse, null));
    }

    @Test
    void listsWithoutCreatorCanOnlyBeEditedOnTheListPage() {
        list.setCreator(null);
        assertTrue(access.editableList(10L, creator, 5L).isEmpty());
        assertTrue(access.editableList(10L, creator, null).isPresent());
    }

    @Test
    void theItemMustBelongToTheListInTheUrl() {
        assertTrue(access.editableItem(10L, 101L, creator, null).isEmpty());
        assertTrue(access.editableItem(10L, 101L, creator, 5L).isEmpty());
        assertTrue(access.editableItem(99L, 100L, creator, null).isEmpty());
    }

    @Test
    void goesBackToTheOrderOrTheListPage() {
        assertEquals("redirect:/orders/5", ItemListAccess.back(10L, 5L));
        assertEquals("redirect:/orders/itemlists/10", ItemListAccess.back(10L, null));
        assertEquals("redirect:/orders/5#categories", ItemListAccess.back(10L, 5L, "categories"));
        assertEquals("redirect:/orders/itemlists/10#menu", ItemListAccess.back(10L, null, "menu"));
    }
}
