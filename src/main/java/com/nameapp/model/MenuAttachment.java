package com.nameapp.model;

import jakarta.persistence.*;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * The restaurant's own menu, kept with an item list so everyone can compare it with
 * the items: an uploaded PDF or picture, or a link to the menu on a website.
 */
@Entity
@Table(name = "menu_attachment")
public class MenuAttachment {

    public enum Kind {
        FILE, LINK
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_list_id", nullable = false)
    private ItemList itemList;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "VARCHAR(255)")
    private Kind kind;

    // File name as uploaded, or the link's title (shown in the list)
    @Column(nullable = false)
    private String title;

    // Files: "/uploads/menus/<uuid>.pdf"; links: the web address (http/https only)
    @Column(nullable = false, length = 2000)
    private String url;

    // Files only: application/pdf, image/jpeg, image/png, image/gif or image/webp
    private String contentType;

    private long fileSize;

    // Files only: to notice when the same file is added twice
    @Column(length = 64)
    private String sha256;

    @Column(nullable = false)
    private LocalDateTime addedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "added_by_id")
    private AppUser addedBy;

    public MenuAttachment() {
    }

    public boolean isLink() {
        return kind == Kind.LINK;
    }

    public boolean isPdf() {
        return kind == Kind.FILE && "application/pdf".equals(contentType);
    }

    public boolean isImage() {
        return kind == Kind.FILE && contentType != null && contentType.startsWith("image/");
    }

    /** "PDF · 1.2 MB", "Picture · 350 KB" or the host of a link ("pizzeria-mario.de"). */
    public String getDetails() {
        if (isLink()) {
            try {
                String host = URI.create(url).getHost();
                return host != null ? host.replaceFirst("^www\\.", "") : url;
            } catch (IllegalArgumentException e) {
                return url;
            }
        }
        String type = isPdf() ? "PDF" : "Picture";
        if (fileSize >= 1024 * 1024) {
            return type + " · " + String.format(Locale.ENGLISH, "%.1f MB", fileSize / (1024.0 * 1024));
        }
        return type + " · " + Math.max(1, Math.round(fileSize / 1024.0)) + " KB";
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public ItemList getItemList() { return itemList; }
    public void setItemList(ItemList itemList) { this.itemList = itemList; }
    public Kind getKind() { return kind; }
    public void setKind(Kind kind) { this.kind = kind; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public long getFileSize() { return fileSize; }
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }
    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }
    public LocalDateTime getAddedAt() { return addedAt; }
    public void setAddedAt(LocalDateTime addedAt) { this.addedAt = addedAt; }
    public AppUser getAddedBy() { return addedBy; }
    public void setAddedBy(AppUser addedBy) { this.addedBy = addedBy; }
}
