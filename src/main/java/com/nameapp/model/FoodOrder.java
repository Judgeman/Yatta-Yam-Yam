package com.nameapp.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "food_order")
public class FoodOrder {

    public static final int MAX_ORDER_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Before restaurants existed: the place typed in by hand ("Pizza Palace").
    // With a restaurant: an optional name for the order ("Christmas order").
    // Orders from before stay without restaurant, and show this text, until
    // someone assigns one on the hidden page /restaurants/assign.
    private String placeName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restaurant_id")
    private Restaurant restaurant;

    @Column(nullable = false)
    private LocalDate orderDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "creator_id", nullable = false)
    private AppUser creator;

    private String paypalLink;

    private String weroLink;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_list_id")
    private ItemList itemList;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "VARCHAR(255)")
    private OrderStatus status = OrderStatus.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "VARCHAR(255)")
    private Location location;

    // Kind of order; null on rows created before the type existed (= ITEMS)
    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "VARCHAR(255)")
    private OrderType orderType;

    // SPLIT orders only: total amount that is split equally among all participants.
    // Optional while the order is open, required when closing it.
    @Column(precision = 10, scale = 2)
    private BigDecimal splitTotal;

    // The contact name typed in when marking the order as ordered, shown to the others while
    // it is ORDERED so late joiners know whom to ask; cleared when the order is reopened
    private String orderedByContact;

    // Who phoned the order through: the user who marked it as ordered. Kept when the order
    // is reopened (the call did happen), replaced when it is marked as ordered again. Shown
    // on the order page and thanked along with the creator and the payee
    // (ThanksService.recipientsOf). null on cost splits and orders placed before it was kept.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "caller_id")
    private AppUser caller;

    // Person who advanced/fronted the money for this order (editable by the owner)
    private String paidByName;

    // Tip amount entered by the creator (total tip, split per person)
    @Column(precision = 10, scale = 2)
    private BigDecimal tipAmount = BigDecimal.ZERO;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<UserOrderSelection> selections = new ArrayList<>();

    public enum OrderStatus {
        OPEN, ORDERED, CLOSED, ARCHIVED
    }

    public enum Location {
        KASSEL, FRANKFURT
    }

    public enum OrderType {
        // Participants pick items from an item list
        ITEMS,
        // One person buys everything; the total is split equally among all who join
        SPLIT
    }

    public FoodOrder() {

    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPlaceName() {
        return placeName;
    }

    public void setPlaceName(String placeName) {
        this.placeName = placeName;
    }

    public Restaurant getRestaurant() {
        return restaurant;
    }

    public void setRestaurant(Restaurant restaurant) {
        this.restaurant = restaurant;
    }

    /** Where the food is from: the restaurant, or on orders without one the place typed in by hand. */
    public String getRestaurantName() {
        if (restaurant != null) return restaurant.getName();
        return placeName != null && !placeName.isBlank() ? placeName : "Unknown restaurant";
    }

    /** The optional name of the order ("Christmas order"); null without one, and on orders without restaurant. */
    public String getOrderName() {
        if (restaurant == null || placeName == null || placeName.isBlank()) return null;
        return placeName;
    }

    /** Restaurant and name in one line, e.g. "Pizza Palace · Christmas order". */
    public String getTitle() {
        String name = getOrderName();
        return name != null ? getRestaurantName() + " · " + name : getRestaurantName();
    }

    /**
     * The optional name as stored: trimmed, at most 100 characters, null when empty or
     * when it only repeats the restaurant's name.
     */
    public static String cleanOrderName(String name, Restaurant restaurant) {
        if (name == null || name.isBlank()) return null;
        String n = name.trim().replaceAll("\\s+", " ");
        if (n.length() > MAX_ORDER_NAME_LENGTH) n = n.substring(0, MAX_ORDER_NAME_LENGTH).trim();
        if (restaurant != null && Restaurant.normalize(n).equals(Restaurant.normalize(restaurant.getName()))) return null;
        return n;
    }

    /** An order from before restaurants existed that nobody has assigned one to yet. */
    public boolean isWithoutRestaurant() {
        return restaurant == null;
    }

    public LocalDate getOrderDate() {
        return orderDate;
    }

    public void setOrderDate(LocalDate orderDate) {
        this.orderDate = orderDate;
    }

    public AppUser getCreator() {
        return creator;
    }

    public void setCreator(AppUser creator) {
        this.creator = creator;
    }

    public ItemList getItemList() {
        return itemList;
    }

    public void setItemList(ItemList itemList) {
        this.itemList = itemList;
    }

    /**
     * The order's list belongs to another restaurant than the order: the order was moved
     * to another restaurant while other orders kept the list where it was.
     */
    public boolean isListOfOtherRestaurant() {
        return itemList != null && itemList.getRestaurant() != null && restaurant != null
                && !itemList.isOf(restaurant);
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public BigDecimal getTipAmount() {
        return tipAmount;
    }

    public void setTipAmount(BigDecimal tipAmount) {
        this.tipAmount = tipAmount;
    }

    public List<UserOrderSelection> getSelections() {
        return selections;
    }

    public void setSelections(List<UserOrderSelection> selections) {
        this.selections = selections;
    }

    public String getPaypalLink() {
        return paypalLink;
    }

    public void setPaypalLink(String paypalLink) {
        this.paypalLink = paypalLink;
    }

    public String getWeroLink() {
        return weroLink;
    }

    public void setWeroLink(String weroLink) {
        this.weroLink = weroLink;
    }

    public String getOrderedByContact() {
        return orderedByContact;
    }

    public void setOrderedByContact(String orderedByContact) {
        this.orderedByContact = orderedByContact;
    }

    public AppUser getCaller() {
        return caller;
    }

    public void setCaller(AppUser caller) {
        this.caller = caller;
    }

    public Location getLocation() {
        return location;
    }

    public void setLocation(Location location) {
        this.location = location;
    }

    public String getPaidByName() {
        return paidByName;
    }

    public void setPaidByName(String paidByName) {
        this.paidByName = paidByName;
    }

    public OrderType getOrderType() {
        return orderType != null ? orderType : OrderType.ITEMS;
    }

    public void setOrderType(OrderType orderType) {
        this.orderType = orderType;
    }

    public boolean isSplitOrder() {
        return getOrderType() == OrderType.SPLIT;
    }

    public BigDecimal getSplitTotal() {
        return splitTotal;
    }

    public void setSplitTotal(BigDecimal splitTotal) {
        this.splitTotal = splitTotal;
    }
}
