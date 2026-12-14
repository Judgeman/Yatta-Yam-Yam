package com.nameapp.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Someone who ate along says thank you for an order: at most once per person and
 * order. The thanks goes to the people who did the work, the order's creator, whoever
 * phoned it through and whoever advanced the money (see ThanksService.recipientsOf),
 * as the order says now: it isn't stored whom it was for. They see it as a card
 * on the dashboard; the order page shows 🙏 next to everyone who said thanks.
 */
@Entity
@Table(name = "order_thanks",
        uniqueConstraints = @UniqueConstraint(columnNames = {"order_id", "user_id"}))
public class OrderThanks {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private FoodOrder order;

    // Who says thanks
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public OrderThanks() {
    }

    public OrderThanks(FoodOrder order, AppUser user) {
        this.order = order;
        this.user = user;
    }

    @PrePersist
    public void prePersist() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public FoodOrder getOrder() {
        return order;
    }

    public AppUser getUser() {
        return user;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
