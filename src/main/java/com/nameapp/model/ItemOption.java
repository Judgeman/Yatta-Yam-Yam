package com.nameapp.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

/**
 * Something to pick with an item. What the price means depends on the item:
 * <ul>
 *   <li>Item with a base price: an optional extra on top of it, any number of them
 *       per dish (mixed salad €7 + chicken €3 + salmon €5).</li>
 *   <li>Item without a base price: a choice, exactly one per dish, and the option's
 *       price is the full price (red curry with chicken €11.50 or tofu €10.50).</li>
 * </ul>
 */
@Entity
@Table(name = "item_option")
public class ItemOption {

    public static final int MAX_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    // Order in which the options are listed
    @Column(nullable = false)
    private int position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    public ItemOption() {

    }

    public ItemOption(String name, BigDecimal price) {
        this.name = name;
        this.price = price;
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

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public Item getItem() {
        return item;
    }

    public void setItem(Item item) {
        this.item = item;
    }
}
