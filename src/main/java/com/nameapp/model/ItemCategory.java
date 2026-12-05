package com.nameapp.model;

import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;

/**
 * A section of a menu list, e.g. "Lunch menu" or "Pizza". Items are grouped by it
 * on the order page; the optional note is shown under the heading, e.g. when the
 * section is offered ("Mon–Fri 11:30–14:30 only").
 */
@Entity
@Table(name = "item_category")
public class ItemCategory {

    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_NOTE_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(length = MAX_NOTE_LENGTH)
    private String note;

    // Order of the sections on the order page, lowest first
    @Column(nullable = false)
    @ColumnDefault("0")
    private int position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_list_id", nullable = false)
    private ItemList itemList;

    public ItemCategory() {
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

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public ItemList getItemList() {
        return itemList;
    }

    public void setItemList(ItemList itemList) {
        this.itemList = itemList;
    }
}
