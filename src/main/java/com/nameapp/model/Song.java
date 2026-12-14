package com.nameapp.model;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;

/**
 * A song for the jukebox, uploaded on the hidden page /music. The file is kept under
 * music/ in the working directory (not under uploads/, which is public) and only
 * served to logged-in users via /music/{id}/audio. It may be sorted into an album
 * (SongAlbum); without one it is shown under "Unsorted".
 */
@Entity
@Table(name = "song")
public class Song {

    public static final int MAX_TITLE_LENGTH = 200;

    private static final Map<String, String> FORMATS = Map.of(
            "audio/mpeg", "MP3",
            "audio/mp4", "M4A",
            "audio/aac", "AAC",
            "audio/ogg", "OGG",
            "audio/wav", "WAV",
            "audio/flac", "FLAC",
            "audio/webm", "WebM");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Shown in the list and in the jukebox; the file name without its extension at first
    @Column(nullable = false, length = MAX_TITLE_LENGTH)
    private String title;

    // The song's own date (when it was made, released, ...); the upload day unless set otherwise
    @Column(nullable = false)
    private LocalDate songDate;

    // "<uuid>.mp3" in the music folder; the extension matches the detected content
    @Column(nullable = false)
    private String fileName;

    // audio/mpeg, audio/mp4, audio/aac, audio/ogg, audio/wav, audio/flac or audio/webm
    @Column(nullable = false)
    private String contentType;

    private long fileSize;

    // To notice when the same file is uploaded twice
    @Column(length = 64)
    private String sha256;

    // How often the song was played in the jukebox (see SongService.countPlay)
    @Column(nullable = false, columnDefinition = "INTEGER DEFAULT 0")
    private int playCount;

    private LocalDateTime lastPlayedAt;

    @Column(nullable = false)
    private LocalDateTime addedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "added_by_id")
    private AppUser addedBy;

    // The album it is sorted into; null = "Unsorted" (like all songs from before albums existed)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "album_id")
    private SongAlbum album;

    public Song() {
    }

    /** "MP3", "M4A", ... */
    public String getFormat() {
        return FORMATS.getOrDefault(contentType, "Audio");
    }

    /** "MP3 · 4.2 MB" */
    public String getDetails() {
        if (fileSize >= 1024 * 1024) {
            return getFormat() + " · " + String.format(Locale.ENGLISH, "%.1f MB", fileSize / (1024.0 * 1024));
        }
        return getFormat() + " · " + Math.max(1, Math.round(fileSize / 1024.0)) + " KB";
    }

    /** File name for downloads: the title (without characters file systems don't like) plus the extension */
    public String getDownloadName() {
        String base = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ")
                .replaceAll("\\s+", " ").trim();
        if (base.isEmpty()) base = "song";
        int dot = fileName == null ? -1 : fileName.lastIndexOf('.');
        return dot >= 0 ? base + fileName.substring(dot) : base;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public LocalDate getSongDate() { return songDate; }
    public void setSongDate(LocalDate songDate) { this.songDate = songDate; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public long getFileSize() { return fileSize; }
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }
    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }
    public int getPlayCount() { return playCount; }
    public void setPlayCount(int playCount) { this.playCount = playCount; }
    public LocalDateTime getLastPlayedAt() { return lastPlayedAt; }
    public void setLastPlayedAt(LocalDateTime lastPlayedAt) { this.lastPlayedAt = lastPlayedAt; }
    public LocalDateTime getAddedAt() { return addedAt; }
    public void setAddedAt(LocalDateTime addedAt) { this.addedAt = addedAt; }
    public AppUser getAddedBy() { return addedBy; }
    public void setAddedBy(AppUser addedBy) { this.addedBy = addedBy; }
    public SongAlbum getAlbum() { return album; }
    public void setAlbum(SongAlbum album) { this.album = album; }
}
