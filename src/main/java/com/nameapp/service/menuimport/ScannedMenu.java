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

    @JsonPropertyDescription("The menu's sections that dishes were put into (see the dishes' category), "
            + "each once and in the order they appear on the menu; empty list if the menu has no sections")
    public List<ScannedCategory> categories = new ArrayList<>();

    public static class ScannedCategory {

        @JsonPropertyDescription("Name of the section, exactly as used in the dishes' category")
        public String name = "";

        @JsonPropertyDescription("When or how the section is offered as printed with its heading, shortened, "
                + "e.g. \"Mo–Fr 11:30–14:30\" or \"nur zum Mitnehmen\"; empty string if there is no such note")
        public String note = "";

        public ScannedCategory() {
        }

        public ScannedCategory(String name, String note) {
            this.name = name;
            this.note = note;
        }
    }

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

        @JsonPropertyDescription("Short name of the menu section the item is listed under, as in its heading "
                + "(e.g. \"Mittagstisch\", \"Pizza\", \"Getränke\"); empty string if the menu has no sections")
        public String category = "";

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
