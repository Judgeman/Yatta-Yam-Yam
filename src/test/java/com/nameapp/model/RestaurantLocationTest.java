package com.nameapp.model;

import org.junit.jupiter.api.Test;

import static com.nameapp.model.FoodOrder.Location.FRANKFURT;
import static com.nameapp.model.FoodOrder.Location.KASSEL;
import static org.junit.jupiter.api.Assertions.*;

/** Which orders a restaurant can be chosen for, by location. */
class RestaurantLocationTest {

    @Test
    void aRestaurantIsForOrdersAtItsLocation() {
        Restaurant palace = new Restaurant("Pizza Palace", KASSEL);

        assertTrue(palace.isAt(KASSEL));
        assertFalse(palace.isAt(FRANKFURT));
    }

    @Test
    void withoutLocationOnEitherSideItFits() {
        assertTrue(new Restaurant("Food truck", null).isAt(KASSEL), "a restaurant without location is everywhere");
        assertTrue(new Restaurant("Pizza Palace", KASSEL).isAt(null), "an order without location takes any");
    }
}
