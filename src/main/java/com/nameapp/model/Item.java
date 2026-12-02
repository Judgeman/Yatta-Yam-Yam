package com.nameapp.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

@Entity
@Table(name = "item")
public class Item {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, precision = 10, scale = 2)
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

    // Section of the list the item is shown under, e.g. "Lunch menu"; null = none
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private ItemCategory category;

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

    public ItemCategory getCategory() {
        return category;
    }

    public void setCategory(ItemCategory category) {
        this.category = category;
    }
}
