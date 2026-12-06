package com.nameapp.model;

import jakarta.persistence.*;

import java.time.DayOfWeek;
import java.util.Locale;
import java.util.Objects;

// Where an order is placed. Replaces the place name typed in by hand, which
// split one restaurant into several ("Pizza Palace", "pizza palace", "PizzaPalace").
// Address and phone numbers are not kept here but in the linked phone book entry,
// so they are the same in the phone book and on the restaurant. Opening hours are
// the restaurant's own.
@Entity
@Table(name = "restaurant")
public class Restaurant {

    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_HOURS_NOTE_LENGTH = 255;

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

    // Opening hours as text (see OpeningHours.format); null = not known
    @Column(name = "opening_hours", length = 1000)
    private String openingHoursText;

    // Anything the hours don't say, e.g. "Closed on public holidays"
    @Column(length = MAX_HOURS_NOTE_LENGTH)
    private String openingHoursNote;

    // openingHoursText parsed, kept until the text changes
    @Transient
    private OpeningHours openingHours;
    @Transient
    private String openingHoursParsedFrom;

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

    /** The opening hours; {@link OpeningHours#NONE} when nobody has entered them. */
    public OpeningHours getOpeningHours() {
        if (openingHours == null || !Objects.equals(openingHoursParsedFrom, openingHoursText)) {
            openingHours = OpeningHours.parse(openingHoursText);
            openingHoursParsedFrom = openingHoursText;
        }
        return openingHours;
    }

    public void setOpeningHours(OpeningHours hours) {
        this.openingHoursText = hours != null ? hours.format() : null;
    }

    public String getOpeningHoursNote() {
        return openingHoursNote;
    }

    public void setOpeningHoursNote(String openingHoursNote) {
        this.openingHoursNote = openingHoursNote;
    }

    /** Hours were entered and say it's closed all that day. */
    public boolean isClosedOn(DayOfWeek day) {
        return getOpeningHours().isClosedOn(day);
    }

    /** Anything to show about when it's open: hours or a note. */
    public boolean hasOpeningHoursInfo() {
        return getOpeningHours().isKnown() || openingHoursNote != null;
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

    /** The note on the hours as stored: trimmed, spaces collapsed, cut to its length; null if empty. */
    public static String cleanHoursNote(String note) {
        String n = note == null ? "" : note.trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) return null;
        return n.length() <= MAX_HOURS_NOTE_LENGTH ? n : n.substring(0, MAX_HOURS_NOTE_LENGTH).trim();
    }
}
