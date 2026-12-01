package com.nameapp.service.menuimport;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;

/**
 * A menu as read from a PDF, photo or website. Also the JSON schema Claude fills
 * (structured output), so the field descriptions are part of the instructions.
 */
public class ScannedMenu {

    @JsonPropertyDescription("Name of the restaurant as shown on the menu, or an empty string if it isn't shown")
    public String restaurantName = "";

    @JsonPropertyDescription("Every orderable dish and drink, in the order they appear on the menu")
    public List<ScannedItem> items = new ArrayList<>();

    public static class ScannedItem {

        @JsonPropertyDescription("Name of the dish as written on the menu, with its menu number in front if it has one "
                + "(e.g. \"23 Pizza Margherita\"); a size or variant goes in parentheses at the end "
                + "(e.g. \"Pizza Margherita (large)\")")
        public String name = "";

        @JsonPropertyDescription("Short description from the menu such as the ingredients or side dishes, "
                + "at most about 150 characters; empty string if there is none")
        public String description = "";

        @JsonPropertyDescription("Price in euros as a plain number with a dot as decimal separator, e.g. \"8.50\"; "
                + "empty string if the menu shows no price for it")
        public String price = "";

        @JsonPropertyDescription("Weekdays the menu offers this item on, e.g. for a weekly lunch menu "
                + "(\"Monday: schnitzel\") or \"only on Fridays\"; empty list if it is offered every day")
        public List<DayOfWeek> days = new ArrayList<>();

        public ScannedItem() {
        }

        public ScannedItem(String name, String description, String price, List<DayOfWeek> days) {
            this.name = name;
            this.description = description;
            this.price = price;
            this.days = days;
        }
    }
}
