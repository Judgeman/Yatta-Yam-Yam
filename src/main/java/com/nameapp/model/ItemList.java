package com.nameapp.model;

import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "item_list")
public class ItemList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "creator_id")
    private AppUser creator;

    // The restaurant whose menu this is. A restaurant can have several lists, e.g. a new
    // one after a price change, while the old orders keep the old one. Lists from before
    // restaurants had lists have none until someone assigns it on /orders/itemlists.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restaurant_id")
    private Restaurant restaurant;

    // Whether this list is offered when creating a new order.
    // Lists created by mistake can be hidden via the hidden item-list admin page.
    // The DB-level default keeps pre-existing lists visible when the column is added.
    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean visible = true;

    @OneToMany(mappedBy = "itemList", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Item> items = new ArrayList<>();

    // Sections of the menu ("Lunch menu", "Pizza"), in the order they are shown
    @OneToMany(mappedBy = "itemList", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC, id ASC")
    private List<ItemCategory> categories = new ArrayList<>();

    // The restaurant's own menu (PDFs, pictures, links), shown behind the book icon of an order
    @OneToMany(mappedBy = "itemList", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<MenuAttachment> attachments = new ArrayList<>();

    public ItemList() {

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

    public AppUser getCreator() {
        return creator;
    }

    public void setCreator(AppUser creator) {
        this.creator = creator;
    }

    public Restaurant getRestaurant() {
        return restaurant;
    }

    public void setRestaurant(Restaurant restaurant) {
        this.restaurant = restaurant;
    }

    /** Whether the list is one of this restaurant's, or one nobody has assigned a restaurant yet. */
    public boolean fits(Restaurant other) {
        return restaurant == null || isOf(other);
    }

    /** Whether the list belongs to this restaurant. */
    public boolean isOf(Restaurant other) {
        return restaurant != null && other != null && restaurant.getId() != null
                && restaurant.getId().equals(other.getId());
    }

    public List<Item> getItems() {
        return items;
    }

    public void setItems(List<Item> items) {
        this.items = items;
    }

    public List<ItemCategory> getCategories() {
        return categories;
    }

    public void setCategories(List<ItemCategory> categories) {
        this.categories = categories;
    }

    public List<MenuAttachment> getAttachments() {
        return attachments;
    }

    public void setAttachments(List<MenuAttachment> attachments) {
        this.attachments = attachments;
    }

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }
}
