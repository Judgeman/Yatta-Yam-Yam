package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.ItemList;
import com.nameapp.model.MenuAttachment;
import com.nameapp.repository.MenuAttachmentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;

/**
 * The restaurant's own menu kept with an item list: PDFs, pictures and links.
 * Files are stored under uploads/menus/ with a generated name and an extension that
 * matches their actual content, so nothing but PDFs and pictures is ever served.
 */
@Service
@Transactional
public class MenuAttachmentService {

    static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    static final int MAX_PER_LIST = 30;
    private static final String URL_PREFIX = "/uploads/menus/";

    private static final Map<String, String> EXTENSIONS = Map.of(
            "application/pdf", ".pdf",
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/gif", ".gif",
            "image/webp", ".webp");

    private final MenuAttachmentRepository repo;
    private final Path dir;

    @Autowired
    public MenuAttachmentService(MenuAttachmentRepository repo) {
        // Same folder that WebConfig serves under /uploads/**
        this(repo, Paths.get("uploads"));
    }

    MenuAttachmentService(MenuAttachmentRepository repo, Path uploadsDir) {
        this.repo = repo;
        this.dir = uploadsDir.resolve("menus").toAbsolutePath().normalize();
    }

    /** A file or link could not be added; the message is shown to the user as is. */
    public static class MenuAttachmentException extends RuntimeException {
        public MenuAttachmentException(String message) {
            super(message);
        }
    }

    /** What was added, or the entry that already had the same content. */
    public static class Added {
        private final MenuAttachment attachment;
        private final boolean duplicate;

        Added(MenuAttachment attachment, boolean duplicate) {
            this.attachment = attachment;
            this.duplicate = duplicate;
        }

        public MenuAttachment getAttachment() { return attachment; }
        public boolean isDuplicate() { return duplicate; }
    }

    /** Result of uploading several files at once. */
    public static class UploadResult {
        private int added;
        private int duplicates;
        private final List<String> errors = new ArrayList<>();

        public int getAdded() { return added; }
        public int getDuplicates() { return duplicates; }
        public List<String> getErrors() { return errors; }
    }

    public Optional<MenuAttachment> find(Long id) {
        return repo.findById(id);
    }

    public UploadResult addFiles(ItemList list, List<MultipartFile> files, AppUser user) {
        UploadResult result = new UploadResult();
        if (files == null) return result;
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) continue;
            String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "menu";
            try {
                Added added = addFile(list, file.getBytes(), name, user);
                if (added.isDuplicate()) result.duplicates++;
                else result.added++;
            } catch (MenuAttachmentException e) {
                result.errors.add(e.getMessage());
            } catch (IOException e) {
                result.errors.add("“" + cleanTitle(name) + "” could not be read.");
            }
        }
        return result;
    }

    public Added addFile(ItemList list, byte[] bytes, String fileName, AppUser user) {
        String title = cleanTitle(fileName);
        String type = detectType(bytes);
        if (type == null) {
            throw new MenuAttachmentException("“" + title + "” is not a PDF or a picture (JPG, PNG, GIF, WebP).");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new MenuAttachmentException("“" + title + "” is larger than 20 MB.");
        }
        String sha256 = sha256(bytes);
        Optional<MenuAttachment> same = list.getAttachments().stream()
                .filter(a -> sha256.equals(a.getSha256())).findFirst();
        if (same.isPresent()) return new Added(same.get(), true);
        checkRoom(list);

        String storedName = UUID.randomUUID() + EXTENSIONS.get(type);
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(storedName), bytes);
        } catch (IOException e) {
            throw new MenuAttachmentException("“" + title + "” could not be saved.");
        }

        MenuAttachment attachment = newAttachment(list, MenuAttachment.Kind.FILE, title, URL_PREFIX + storedName, user);
        attachment.setContentType(type);
        attachment.setFileSize(bytes.length);
        attachment.setSha256(sha256);
        return new Added(save(list, attachment), false);
    }

    public Added addLink(ItemList list, String url, String title, AppUser user) {
        String link = normalizeLink(url);
        Optional<MenuAttachment> same = list.getAttachments().stream()
                .filter(a -> a.isLink() && link.equals(a.getUrl())).findFirst();
        if (same.isPresent()) return new Added(same.get(), true);
        checkRoom(list);

        String name = title != null && !title.isBlank() ? limit(title.trim(), 200) : defaultLinkTitle(link);
        return new Added(save(list, newAttachment(list, MenuAttachment.Kind.LINK, name, link, user)), false);
    }

    /**
     * Copies a list's menu to another list (copying an item list): links as they are,
     * files as new files, because deleting an entry deletes its file. Who added an entry
     * and when stays. Files that are gone from the disk are left out. Returns how many
     * entries were copied.
     */
    public int copyAll(ItemList source, ItemList target) {
        int copied = 0;
        for (MenuAttachment a : source.getAttachments()) {
            MenuAttachment copy = newAttachment(target, a.getKind(), a.getTitle(), a.getUrl(), a.getAddedBy());
            copy.setAddedAt(a.getAddedAt());
            if (a.getKind() == MenuAttachment.Kind.FILE) {
                String url = copyFile(a);
                if (url == null) continue;
                copy.setUrl(url);
                copy.setContentType(a.getContentType());
                copy.setFileSize(a.getFileSize());
                copy.setSha256(a.getSha256());
            }
            save(target, copy);
            copied++;
        }
        return copied;
    }

    // A copy of the entry's file under a new name; null if the file isn't there (any more)
    private String copyFile(MenuAttachment attachment) {
        if (!attachment.getUrl().startsWith(URL_PREFIX)) return null;
        Path file = dir.resolve(attachment.getUrl().substring(URL_PREFIX.length())).normalize();
        if (!file.startsWith(dir) || !Files.isRegularFile(file)) return null;
        String extension = EXTENSIONS.get(attachment.getContentType());
        if (extension == null) return null;
        String storedName = UUID.randomUUID() + extension;
        try {
            Files.copy(file, dir.resolve(storedName));
        } catch (IOException e) {
            return null;
        }
        return URL_PREFIX + storedName;
    }

    public void delete(MenuAttachment attachment) {
        if (attachment.getKind() == MenuAttachment.Kind.FILE && attachment.getUrl().startsWith(URL_PREFIX)) {
            Path file = dir.resolve(attachment.getUrl().substring(URL_PREFIX.length())).normalize();
            if (file.startsWith(dir)) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException ignored) {
                    // The entry goes away anyway; a leftover file is harmless
                }
            }
        }
        attachment.getItemList().getAttachments().remove(attachment);
        repo.delete(attachment);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void checkRoom(ItemList list) {
        if (list.getAttachments().size() >= MAX_PER_LIST) {
            throw new MenuAttachmentException("A list can keep at most " + MAX_PER_LIST
                    + " menu files and links. Please delete some first.");
        }
    }

    private static MenuAttachment newAttachment(ItemList list, MenuAttachment.Kind kind, String title,
                                                String url, AppUser user) {
        MenuAttachment attachment = new MenuAttachment();
        attachment.setItemList(list);
        attachment.setKind(kind);
        attachment.setTitle(title);
        attachment.setUrl(url);
        attachment.setAddedAt(LocalDateTime.now());
        attachment.setAddedBy(user);
        return attachment;
    }

    private MenuAttachment save(ItemList list, MenuAttachment attachment) {
        MenuAttachment saved = repo.save(attachment);
        list.getAttachments().add(saved);
        return saved;
    }

    /** Media type from the first bytes of a file; null if it is no PDF or picture a browser shows. */
    static String detectType(byte[] b) {
        if (b == null || b.length < 12) return null;
        if (b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        if ((b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) return "image/jpeg";
        if ((b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "image/gif";
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    /** A web address people can open: http(s) only (no javascript: or file:), "https://" added if missing. */
    static String normalizeLink(String url) {
        String trimmed = url == null ? "" : url.trim();
        if (trimmed.isEmpty()) throw new MenuAttachmentException("Please enter the address of the menu.");
        if (!trimmed.matches("(?i)^https?://.*")) {
            if (trimmed.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*") && !trimmed.matches("^[^:/]+:\\d+(/.*)?$")) {
                throw new MenuAttachmentException("Only web addresses (http or https) can be added as a link.");
            }
            trimmed = "https://" + trimmed;
        }
        try {
            URI uri = new URI(trimmed);
            if (uri.getHost() == null || !uri.getHost().contains(".")) {
                throw new URISyntaxException(trimmed, "no host");
            }
        } catch (URISyntaxException e) {
            throw new MenuAttachmentException("That doesn't look like a web address.");
        }
        if (trimmed.length() > 2000) throw new MenuAttachmentException("The address is too long.");
        return trimmed;
    }

    private static String defaultLinkTitle(String link) {
        try {
            String host = URI.create(link).getHost();
            return host != null ? "Menu on " + host.replaceFirst("^www\\.", "") : "Menu online";
        } catch (IllegalArgumentException e) {
            return "Menu online";
        }
    }

    /** File name for display: without a path some browsers send, at most 200 characters. */
    static String cleanTitle(String fileName) {
        String name = fileName == null ? "" : fileName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        return name.isEmpty() ? "Menu" : limit(name, 200);
    }

    private static String limit(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).trim();
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
