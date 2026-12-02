package com.nameapp.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * One line of a participant's selection: an item with the options picked for it,
 * and how many of exactly that. Two curries with chicken are one line with quantity 2;
 * a curry with chicken and one with tofu are two lines.
 */
@Entity
@Table(name = "selection_item")
public class SelectionItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "selection_id", nullable = false)
    private UserOrderSelection selection;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(nullable = false)
    private int quantity = 1;

    // Chosen option or extras of the item; empty for items without options
    @ManyToMany
    @JoinTable(name = "selection_item_option",
            joinColumns = @JoinColumn(name = "selection_item_id"),
            inverseJoinColumns = @JoinColumn(name = "item_option_id"))
    @OrderBy("position ASC, id ASC")
    private Set<ItemOption> options = new LinkedHashSet<>();

    public SelectionItem() {

    }

    /** Price of one dish: the item's base price plus the picked options. */
    public BigDecimal getUnitPrice() {
        return options.stream()
                .map(ItemOption::getPrice)
                .reduce(item.getBasePrice(), BigDecimal::add);
    }

    public BigDecimal getLineTotal() {
        return getUnitPrice().multiply(BigDecimal.valueOf(quantity));
    }

    /**
     * Name with the picked options, as said on the phone:
     * "Red curry (Chicken)" for a choice, "Mixed salad + Chicken + Salmon" for extras.
     */
    public String getDisplayName() {
        if (options.isEmpty()) return item.getName();
        if (item.getPrice() == null) {
            return item.getName() + " (" + options.stream().map(ItemOption::getName)
                    .collect(Collectors.joining(", ")) + ")";
        }
        return item.getName() + options.stream().map(o -> " + " + o.getName()).collect(Collectors.joining());
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UserOrderSelection getSelection() {
        return selection;
    }

    public void setSelection(UserOrderSelection selection) {
        this.selection = selection;
    }

    public Item getItem() {
        return item;
    }

    public void setItem(Item item) {
        this.item = item;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public Set<ItemOption> getOptions() {
        return options;
    }

    public void setOptions(Set<ItemOption> options) {
        this.options = options;
    }
}
