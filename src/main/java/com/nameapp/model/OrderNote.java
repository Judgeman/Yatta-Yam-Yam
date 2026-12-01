package com.nameapp.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * A user's note on an order: at most one per user and order. A private note
 * is only shown to its author, a public one to everyone who opens the order.
 */
@Entity
@Table(name = "order_note",
        uniqueConstraints = @UniqueConstraint(columnNames = {"order_id", "user_id"}))
public class OrderNote {

    public static final int MAX_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private FoodOrder order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(nullable = false, length = MAX_LENGTH)
    private String text;

    // Visible to everyone (true) or only to the author (false)
    @Column(nullable = false)
    private boolean publicNote = false;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public OrderNote() {
    }

    public OrderNote(FoodOrder order, AppUser user) {
        this.order = order;
        this.user = user;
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

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public boolean isPublicNote() {
        return publicNote;
    }

    public void setPublicNote(boolean publicNote) {
        this.publicNote = publicNote;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public boolean isVisibleTo(AppUser viewer) {
        return publicNote || isWrittenBy(viewer);
    }

    public boolean isWrittenBy(AppUser viewer) {
        return viewer != null && user.getId().equals(viewer.getId());
    }

    @PrePersist
    @PreUpdate
    public void touch() {
        updatedAt = LocalDateTime.now();
    }
}
