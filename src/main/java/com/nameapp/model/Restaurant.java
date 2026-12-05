package com.nameapp.model;

import jakarta.persistence.*;

import java.util.Locale;

// Where an order is placed. Replaces the place name typed in by hand, which
// split one restaurant into several ("Pizza Palace", "pizza palace", "PizzaPalace").
// Address and phone numbers are not kept here but in the linked phone book entry,
// so they are the same in the phone book and on the restaurant.
@Entity
@Table(name = "restaurant")
public class Restaurant {

    public static final int MAX_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "VARCHAR(255)")
    private FoodOrder.Location location;

    // Optional phone book entry with the address and phone numbers
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contact_id")
    private Contact contact;

    public Restaurant() {

    }

    public Restaurant(String name, FoodOrder.Location location) {
        this.name = name;
        this.location = location;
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

    public FoodOrder.Location getLocation() {
        return location;
    }

    public void setLocation(FoodOrder.Location location) {
        this.location = location;
    }

    public Contact getContact() {
        return contact;
    }

    public void setContact(Contact contact) {
        this.contact = contact;
    }

    /**
     * Whether an order at that location can be placed here: the restaurant is there, or
     * one of the two has no location.
     */
    public boolean isAt(FoodOrder.Location other) {
        return location == null || other == null || location == other;
    }

    /** The location as shown, e.g. "Kassel"; null without one. */
    public String getLocationName() {
        return locationName(location);
    }

    /** "Kassel" for KASSEL; null for null. */
    public static String locationName(FoodOrder.Location location) {
        if (location == null) return null;
        String n = location.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    /** Address from the phone book entry, if there is one. */
    public String getAddress() {
        return contact != null ? contact.getAddress() : null;
    }

    public boolean hasPhoneNumbers() {
        return contact != null && !contact.getPhoneNumbers().isEmpty();
    }

    /**
     * A name for comparing: trimmed, spaces collapsed, lower case. "Pizza  Palace "
     * and "pizza palace" are the same restaurant.
     */
    public static String normalize(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** The name as stored: trimmed, spaces collapsed, at most {@link #MAX_NAME_LENGTH} characters. */
    public static String clean(String name) {
        String n = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        return n.length() <= MAX_NAME_LENGTH ? n : n.substring(0, MAX_NAME_LENGTH).trim();
    }
}
