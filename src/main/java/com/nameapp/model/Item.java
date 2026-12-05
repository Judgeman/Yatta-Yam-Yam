package com.nameapp.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "item")
public class Item {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    // Base price. Null for items where one of the options has to be chosen,
    // each option then carrying the full price (see ItemOption).
    @Column(precision = 10, scale = 2)
    private BigDecimal price;

    // Optional short description, e.g. the toppings of a pizza
    @Column(length = 500)
    private String description;

    // Either a URL or a path to uploaded file
    private String imageUrl;

    // Weekdays the item is offered on, e.g. "MONDAY,TUESDAY" (see Weekdays).
    // Null means every day, which is also what items created before this existed get.
    @Column(length = 100)
    private String availableDays;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_list_id")
    private ItemList itemList;

    // Extras (with a base price) or choices (without one), see ItemOption
    @OneToMany(mappedBy = "item", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC, id ASC")
    private List<ItemOption> options = new ArrayList<>();

    // Section of the list the item is shown under, e.g. "Lunch menu"; null = none
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private ItemCategory category;

    // Someone other than the list's creator put the dish on the list while ordering ("Suggest a
    // dish"). Null for the creator's own items and for suggestions the creator accepted.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "suggested_by_id")
    private AppUser suggestedBy;

    public Item() {

    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getAvailableDays() {
        return availableDays;
    }

    public void setAvailableDays(String availableDays) {
        this.availableDays = availableDays;
    }

    // ── Weekday helpers (not mapped: the entity uses field access) ───────────

    public Set<DayOfWeek> getAvailableDaySet() {
        return Weekdays.parse(availableDays);
    }

    public void setAvailableDaySet(Collection<DayOfWeek> days) {
        this.availableDays = Weekdays.format(days);
    }

    public boolean isEveryDay() {
        return getAvailableDaySet().isEmpty();
    }

    public boolean isAvailableOn(DayOfWeek day) {
        Set<DayOfWeek> days = getAvailableDaySet();
        return days.isEmpty() || days.contains(day);
    }

    public boolean isAvailableOn(LocalDate date) {
        return date == null || isAvailableOn(date.getDayOfWeek());
    }

    /** "Mon–Fri", "Tue, Thu" — empty when the item is offered every day. */
    public String getAvailableDaysLabel() {
        return Weekdays.label(getAvailableDaySet());
    }

    public ItemList getItemList() {
        return itemList;
    }

    public void setItemList(ItemList itemList) {
        this.itemList = itemList;
    }

    public List<ItemOption> getOptions() {
        return options;
    }

    public void setOptions(List<ItemOption> options) {
        this.options = options;
    }

    // ── Option helpers (not mapped: the entity uses field access) ────────────

    public boolean hasOptions() {
        return !options.isEmpty();
    }

    /** No base price: exactly one option has to be picked per dish, at the option's price. */
    public boolean isChoiceRequired() {
        return price == null && hasOptions();
    }

    /** Base price plus options: optional extras, any number per dish. */
    public boolean isWithExtras() {
        return price != null && hasOptions();
    }

    /** The base price, or zero for items whose price comes from the chosen option. */
    public BigDecimal getBasePrice() {
        return price != null ? price : BigDecimal.ZERO;
    }

    /** What the item costs at least: the base price, or the cheapest choice. */
    public BigDecimal getStartingPrice() {
        if (price != null) return price;
        return options.stream()
                .map(ItemOption::getPrice)
                .min(BigDecimal::compareTo)
                .orElse(BigDecimal.ZERO);
    }

    /** Whether the cheapest choice is not the only price, so the price is shown as "from €…". */
    public boolean isStartingPriceOnly() {
        return isChoiceRequired() && options.stream()
                .map(ItemOption::getPrice)
                .anyMatch(p -> p.compareTo(getStartingPrice()) != 0);
    }

    public ItemCategory getCategory() {
        return category;
    }

    public void setCategory(ItemCategory category) {
        this.category = category;
    }

    public AppUser getSuggestedBy() {
        return suggestedBy;
    }

    public void setSuggestedBy(AppUser suggestedBy) {
        this.suggestedBy = suggestedBy;
    }

    /** Put on the list by someone else than its creator, and not accepted yet. */
    public boolean isSuggested() {
        return suggestedBy != null;
    }

    /** Whether the user suggested this dish. */
    public boolean isSuggestedBy(AppUser user) {
        return suggestedBy != null && user != null && suggestedBy.getId().equals(user.getId());
    }
}
