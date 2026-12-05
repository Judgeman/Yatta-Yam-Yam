package com.nameapp.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** How an order is named: its restaurant, plus an optional name such as "Christmas order". */
class FoodOrderTitleTest {

    private static FoodOrder order(Restaurant restaurant, String placeName) {
        FoodOrder order = new FoodOrder();
        order.setRestaurant(restaurant);
        order.setPlaceName(placeName);
        return order;
    }

    @Test
    void anOrderWithRestaurantShowsItAndItsName() {
        Restaurant palace = new Restaurant("Pizza Palace", FoodOrder.Location.KASSEL);

        assertEquals("Pizza Palace", order(palace, null).getTitle());
        assertNull(order(palace, "  ").getOrderName());
        FoodOrder christmas = order(palace, "Christmas order");
        assertEquals("Pizza Palace", christmas.getRestaurantName());
        assertEquals("Christmas order", christmas.getOrderName());
        assertEquals("Pizza Palace · Christmas order", christmas.getTitle());
        assertFalse(christmas.isWithoutRestaurant());
    }

    @Test
    void anOldOrderWithoutRestaurantShowsWhatWasTypedIn() {
        FoodOrder old = order(null, "pizza palace");

        assertTrue(old.isWithoutRestaurant());
        assertEquals("pizza palace", old.getRestaurantName());
        assertNull(old.getOrderName(), "the text is the place, not a name");
        assertEquals("pizza palace", old.getTitle());
    }

    @Test
    void theNameIsCleanedAndDroppedWhenItOnlyRepeatsTheRestaurant() {
        Restaurant palace = new Restaurant("Pizza Palace", FoodOrder.Location.KASSEL);

        assertNull(FoodOrder.cleanOrderName("   ", palace));
        assertNull(FoodOrder.cleanOrderName(" pizza   PALACE ", palace));
        assertEquals("Christmas order", FoodOrder.cleanOrderName("  Christmas   order ", palace));
        assertEquals(FoodOrder.MAX_ORDER_NAME_LENGTH, FoodOrder.cleanOrderName("x".repeat(300), palace).length());
    }
}
