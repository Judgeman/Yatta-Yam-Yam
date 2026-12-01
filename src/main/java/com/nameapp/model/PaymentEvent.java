package com.nameapp.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One change of a participant's payment status: marked as paid (by the participant or
 * by the order's creator) or taken back. OrderService writes one whenever the status
 * changes; the hidden page /orders/last-transactions lists them, so whoever receives
 * the money can check every marking against PayPal, Wero or the cash box.
 * Names and the amount are stored as they were at that moment.
 */
@Entity
@Table(name = "payment_event")
public class PaymentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private FoodOrder order;

    // Plain id instead of a foreign key: the selection may be deleted later
    // (all items removed, left a cost split), the event stays
    @Column(nullable = false)
    private Long selectionId;

    // Whose share it is
    @Column(nullable = false)
    private String participant;

    // Who clicked: the participant, or the order's creator
    @Column(nullable = false)
    private String markedBy;

    // Who should have received the money (OrderService.getPayee)
    @Column(nullable = false)
    private String payee;

    // Own items + tip share or cost share at that moment
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    // On UNDONE / UNDONE_BY_OWNER: the method that was taken back
    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "VARCHAR(255)")
    private UserOrderSelection.PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "VARCHAR(255)")
    private Action action;

    public enum Action {
        // The participant marked their share as paid
        PAID,
        // The order's creator marked the share as paid
        PAID_BY_OWNER,
        // The participant took their marking back
        UNDONE,
        // The order's creator unmarked the share
        UNDONE_BY_OWNER;

        public boolean isPaid() {
            return this == PAID || this == PAID_BY_OWNER;
        }

        public boolean isByOwner() {
            return this == PAID_BY_OWNER || this == UNDONE_BY_OWNER;
        }
    }

    public PaymentEvent() {
    }

    public PaymentEvent(UserOrderSelection selection, Action action, String markedBy,
                        String payee, BigDecimal amount, UserOrderSelection.PaymentMethod method) {
        this.order = selection.getOrder();
        this.selectionId = selection.getId();
        this.participant = selection.getUser().getName();
        this.action = action;
        this.markedBy = markedBy;
        this.payee = payee;
        this.amount = amount;
        this.method = method;
    }

    @PrePersist
    public void prePersist() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public FoodOrder getOrder() {
        return order;
    }

    public Long getSelectionId() {
        return selectionId;
    }

    public String getParticipant() {
        return participant;
    }

    public String getMarkedBy() {
        return markedBy;
    }

    public String getPayee() {
        return payee;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public UserOrderSelection.PaymentMethod getMethod() {
        return method;
    }

    public Action getAction() {
        return action;
    }
}
