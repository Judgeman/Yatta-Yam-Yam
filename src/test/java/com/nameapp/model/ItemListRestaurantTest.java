package com.nameapp.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Which restaurant an item list belongs to, and orders whose list is another restaurant's. */
class ItemListRestaurantTest {

    private static Restaurant restaurant(long id, String name) {
        Restaurant r = new Restaurant(name, FoodOrder.Location.KASSEL);
        r.setId(id);
        return r;
    }

    private static ItemList list(Restaurant restaurant) {
        ItemList list = new ItemList();
        list.setRestaurant(restaurant);
        return list;
    }

    @Test
    void aListFitsItsOwnRestaurantOnly() {
        Restaurant palace = restaurant(1, "Pizza Palace");
        ItemList pizza = list(palace);

        assertTrue(pizza.isOf(palace));
        assertTrue(pizza.isOf(restaurant(1, "Pizza Palace")), "the same restaurant, loaded again");
        assertTrue(pizza.fits(palace));
        assertFalse(pizza.fits(restaurant(2, "Sushi Bar")));
        assertFalse(pizza.fits(null));
    }

    @Test
    void aListWithoutRestaurantFitsEveryRestaurantUntilItGetsOne() {
        ItemList old = list(null);

        assertTrue(old.fits(restaurant(1, "Pizza Palace")));
        assertTrue(old.fits(null));
        assertFalse(old.isOf(restaurant(1, "Pizza Palace")));
    }

    @Test
    void anOrderMovedAwayFromItsListsRestaurantIsNoticed() {
        Restaurant palace = restaurant(1, "Pizza Palace");
        FoodOrder order = new FoodOrder();
        order.setRestaurant(palace);
        order.setItemList(list(palace));
        assertFalse(order.isListOfOtherRestaurant());

        order.setRestaurant(restaurant(2, "Sushi Bar"));
        assertTrue(order.isListOfOtherRestaurant());

        order.setItemList(list(null));
        assertFalse(order.isListOfOtherRestaurant(), "a list without restaurant is nobody's yet");
        order.setItemList(null);
        assertFalse(order.isListOfOtherRestaurant());
    }
}
