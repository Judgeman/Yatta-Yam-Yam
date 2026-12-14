package com.nameapp.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.Locale;

/**
 * An album on the hidden page /music: a group of songs that someone created by hand.
 * Songs without an album are shown under "Unsorted". Deleting an album keeps its songs;
 * they go back to "Unsorted".
 */
@Entity
@Table(name = "song_album")
public class SongAlbum {

    public static final int MAX_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Unique, case and spaces ignored (see SongAlbumService)
    @Column(nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    // Who created it: only they may rename or delete it
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private AppUser createdBy;

    public SongAlbum() {
    }

    /** For comparing names: trimmed, spaces collapsed, lower case */
    public static String normalize(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** The name as stored: one line, no control characters, at most {@link #MAX_NAME_LENGTH} characters */
    public static String clean(String name) {
        String n = name == null ? "" : name.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        return n.length() <= MAX_NAME_LENGTH ? n : n.substring(0, MAX_NAME_LENGTH).trim();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public AppUser getCreatedBy() { return createdBy; }
    public void setCreatedBy(AppUser createdBy) { this.createdBy = createdBy; }
}
