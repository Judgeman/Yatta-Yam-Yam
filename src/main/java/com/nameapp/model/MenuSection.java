package com.nameapp.model;

import java.util.*;

/**
 * Items of a menu list grouped by their category, for display: one section per
 * category in the list's order, then the items without a category. Sections
 * without items are left out. Not an entity.
 */
public final class MenuSection {

    /** Heading of the section with the items that have no category, when there are others. */
    public static final String OTHER_NAME = "Other items";

    private final ItemCategory category;
    private final boolean offDay;
    private final List<Item> items = new ArrayList<>();

    private MenuSection(ItemCategory category) {
        this(category, false);
    }

    private MenuSection(ItemCategory category, boolean offDay) {
        this.category = category;
        this.offDay = offDay;
    }

    /** Groups the items by the given categories (in their order); unknown or no category goes last. */
    public static List<MenuSection> group(List<ItemCategory> categories, Collection<Item> items) {
        Map<Long, MenuSection> byId = new LinkedHashMap<>();
        for (ItemCategory category : categories) byId.put(category.getId(), new MenuSection(category));
        MenuSection other = new MenuSection(null);
        for (Item item : items) {
            ItemCategory category = item.getCategory();
            MenuSection section = category != null ? byId.get(category.getId()) : null;
            (section != null ? section : other).items.add(item);
        }
        List<MenuSection> sections = new ArrayList<>();
        for (MenuSection section : byId.values()) {
            if (!section.items.isEmpty()) sections.add(section);
        }
        if (!other.items.isEmpty()) sections.add(other);
        return sections;
    }

    /**
     * The day's menu for the order page: {@link #group} of the items offered that day, and
     * the current user's picks from another day's menu (flagged on their cards) first.
     * With categories those get a section of their own without heading ({@link #isOffDay()});
     * without categories everything stays in one section, as before categories existed.
     */
    public static List<MenuSection> dayMenu(List<ItemCategory> categories, Collection<Item> dayItems,
                                            List<Item> offDayPicks) {
        List<MenuSection> sections = group(categories, dayItems);
        if (offDayPicks.isEmpty()) return sections;
        if (!hasCategories(sections)) {
            List<Item> all = new ArrayList<>(offDayPicks);
            all.addAll(dayItems);
            return group(List.of(), all);
        }
        MenuSection offDaySection = new MenuSection(null, true);
        offDaySection.items.addAll(offDayPicks);
        sections.add(0, offDaySection);
        return sections;
    }

    /** Number of sections with a heading (all but the leading off-day picks). */
    public static long headedCount(List<MenuSection> sections) {
        return sections.stream().filter(section -> !section.offDay).count();
    }

    /** Whether the sections need headings: only if at least one of them is a real category. */
    public static boolean hasCategories(List<MenuSection> sections) {
        return sections.stream().anyMatch(section -> section.category != null);
    }

    /** All items of the sections, in display order. */
    public static List<Item> itemsOf(List<MenuSection> sections) {
        List<Item> all = new ArrayList<>();
        sections.forEach(section -> all.addAll(section.items));
        return all;
    }

    /** Whether this is the leading section with the user's picks from another day's menu (no heading). */
    public boolean isOffDay() {
        return offDay;
    }

    public ItemCategory getCategory() {
        return category;
    }

    public List<Item> getItems() {
        return items;
    }

    public String getName() {
        return category != null ? category.getName() : OTHER_NAME;
    }

    /** The category's note, e.g. "Mon–Fri 11:30–14:30 only"; null if there is none. */
    public String getNote() {
        return category != null ? category.getNote() : null;
    }

    /** Id for the in-page link of the section ("#menu-section-12"). */
    public String getAnchor() {
        return "menu-section-" + (category != null ? category.getId() : offDay ? "offday" : "other");
    }
}
