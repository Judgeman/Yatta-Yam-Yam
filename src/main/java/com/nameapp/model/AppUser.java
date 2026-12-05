package com.nameapp.model;

import jakarta.persistence.*;

import java.time.LocalDate;

@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String name;

    //@Column(nullable = false)
    private java.time.LocalDate registeredAt;

    // Until when the user has seen the thanks for their orders (the card on the
    // dashboard shows newer ones); null = never closed the card
    private java.time.LocalDateTime thanksSeenAt;

    // The highest milestone (10th, 25th, 50th … order) celebrated so far, so taking
    // all dishes out and putting them back in doesn't celebrate the same one twice;
    // null = none yet
    private Integer milestoneCelebrated;

    public AppUser() {

    }

    public AppUser(String name) {
        this.name = name;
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

    public LocalDate getRegisteredAt() {
        return registeredAt;
    }

    public void setRegisteredAt(LocalDate registeredAt) {
        this.registeredAt = registeredAt;
    }

    public java.time.LocalDateTime getThanksSeenAt() {
        return thanksSeenAt;
    }

    public void setThanksSeenAt(java.time.LocalDateTime thanksSeenAt) {
        this.thanksSeenAt = thanksSeenAt;
    }

    /** The highest milestone celebrated so far, 0 if none. */
    public int getMilestoneCelebrated() {
        return milestoneCelebrated != null ? milestoneCelebrated : 0;
    }

    public void setMilestoneCelebrated(int milestoneCelebrated) {
        this.milestoneCelebrated = milestoneCelebrated;
    }

    @PrePersist
    public void prePersist() {
        if (registeredAt == null) registeredAt = java.time.LocalDate.now();
    }
}
