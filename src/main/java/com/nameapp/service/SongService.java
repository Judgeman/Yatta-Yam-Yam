package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.Song;
import com.nameapp.model.SongAlbum;
import com.nameapp.repository.SongRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Songs for the jukebox (hidden page /music, link parameter ?music=1,2,3).
 * Files are stored under music/ in the working directory with a generated name and an
 * extension that matches their actual content, so nothing but audio is ever served.
 * That folder is not under uploads/ on purpose: /uploads/** is reachable without the
 * password, the songs only via MusicController for logged-in users.
 * Albums (SongAlbumService) group the songs; a song without an album is "Unsorted".
 */
@Service
@Transactional
public class SongService {

    static final long MAX_FILE_BYTES = 50L * 1024 * 1024;
    /** At most this many songs in one jukebox link */
    public static final int MAX_PLAYLIST = 50;

    private static final Map<String, String> EXTENSIONS = Map.of(
            "audio/mpeg", ".mp3",
            "audio/mp4", ".m4a",
            "audio/aac", ".aac",
            "audio/ogg", ".ogg",
            "audio/wav", ".wav",
            "audio/flac", ".flac",
            "audio/webm", ".webm");

    // MP4 brands of audio files and of plain MP4 containers (whose sound plays, too);
    // not those of pictures (heic, avif, ...)
    private static final Set<String> MP4_BRANDS = Set.of(
            "M4A ", "M4B ", "M4P ", "F4A ", "mp41", "mp42", "isom", "iso2", "iso4", "iso5", "iso6",
            "dash", "3gp4", "3gp5", "3gp6", "3g2a", "qt  ");

    private final SongRepository repo;
    private final Path dir;

    @Autowired
    public SongService(SongRepository repo) {
        this(repo, Paths.get("music"));
    }

    SongService(SongRepository repo, Path musicDir) {
        this.repo = repo;
        this.dir = musicDir.toAbsolutePath().normalize();
    }

    /** A song could not be added or changed; the message is shown to the user as is. */
    public static class SongException extends RuntimeException {
        public SongException(String message) {
            super(message);
        }
    }

    /** What was added, or the song that already had the same content. */
    public static class Added {
        private final Song song;
        private final boolean duplicate;

        Added(Song song, boolean duplicate) {
            this.song = song;
            this.duplicate = duplicate;
        }

        public Song getSong() { return song; }
        public boolean isDuplicate() { return duplicate; }
    }

    /** Result of uploading several files at once. */
    public static class UploadResult {
        private int added;
        private final List<String> duplicates = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();

        public int getAdded() { return added; }
        /** Titles of the songs that were already there */
        public List<String> getDuplicates() { return duplicates; }
        public List<String> getErrors() { return errors; }
    }

    // ── Reading ──────────────────────────────────────────────────────────────

    /** Newest song date first */
    @Transactional(readOnly = true)
    public List<Song> findAll() {
        return repo.findAllByOrderBySongDateDescIdDesc();
    }

    @Transactional(readOnly = true)
    public Optional<Song> find(Long id) {
        return id == null ? Optional.empty() : repo.findById(id);
    }

    /** The songs of a jukebox link in the link's order; unknown ids are left out. */
    @Transactional(readOnly = true)
    public List<Song> playlist(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        Map<Long, Song> byId = repo.findAllById(ids).stream()
                .collect(Collectors.toMap(Song::getId, Function.identity()));
        return ids.stream().map(byId::get).filter(Objects::nonNull).collect(Collectors.toList());
    }

    /**
     * The "jukebox" easter egg: for an empty jukebox the first song (oldest date), otherwise a
     * random song that isn't in it yet. Empty when there is none left or the jukebox is full.
     */
    @Transactional(readOnly = true)
    public Optional<Song> pick(List<Long> have) {
        return pick(have, ThreadLocalRandom.current());
    }

    Optional<Song> pick(List<Long> have, Random random) {
        if (have == null || have.isEmpty()) return repo.findFirstByOrderBySongDateAscIdAsc();
        if (have.size() >= MAX_PLAYLIST) return Optional.empty();
        Set<Long> taken = new HashSet<>(have);
        List<Long> left = repo.findAllIds().stream()
                .filter(id -> !taken.contains(id))
                .sorted()
                .collect(Collectors.toList());
        if (left.isEmpty()) return Optional.empty();
        return repo.findById(left.get(random.nextInt(left.size())));
    }

    /** The stored file, if it is still there. */
    @Transactional(readOnly = true)
    public Optional<Path> file(Song song) {
        Path file = dir.resolve(song.getFileName()).normalize();
        if (!file.startsWith(dir) || !Files.isRegularFile(file)) return Optional.empty();
        return Optional.of(file);
    }

    // ── Changing ─────────────────────────────────────────────────────────────

    /**
     * Uploads several files; songDate (may be null: today) and album (may be null:
     * "Unsorted") apply to all of them.
     */
    public UploadResult addFiles(List<MultipartFile> files, LocalDate songDate, SongAlbum album, AppUser user) {
        UploadResult result = new UploadResult();
        if (files == null) return result;
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) continue;
            String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "song";
            try {
                if (file.getSize() > MAX_FILE_BYTES) {
                    throw new SongException("“" + cleanFileName(name) + "” is larger than 50 MB.");
                }
                Added added = addFile(file.getBytes(), name, songDate, album, user);
                if (added.isDuplicate()) result.duplicates.add(added.getSong().getTitle());
                else result.added++;
            } catch (SongException e) {
                result.errors.add(e.getMessage());
            } catch (IOException e) {
                result.errors.add("“" + cleanFileName(name) + "” could not be read.");
            }
        }
        return result;
    }

    /**
     * Stores one song in the album (null: "Unsorted"). A file that is already there is not
     * stored again and stays where it is.
     */
    public Added addFile(byte[] bytes, String fileName, LocalDate songDate, SongAlbum album, AppUser user) {
        String shown = cleanFileName(fileName);
        String type = detectType(bytes);
        if (type == null) {
            throw new SongException("“" + shown + "” is not a song we can play (MP3, M4A, AAC, OGG, WAV, FLAC or WebM).");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new SongException("“" + shown + "” is larger than 50 MB.");
        }
        String sha256 = sha256(bytes);
        Optional<Song> same = repo.findFirstBySha256(sha256);
        if (same.isPresent()) return new Added(same.get(), true);

        String storedName = UUID.randomUUID() + EXTENSIONS.get(type);
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(storedName), bytes);
        } catch (IOException e) {
            throw new SongException("“" + shown + "” could not be saved.");
        }

        Song song = new Song();
        song.setTitle(titleFromFileName(fileName));
        song.setSongDate(songDate != null ? songDate : LocalDate.now());
        song.setFileName(storedName);
        song.setContentType(type);
        song.setFileSize(bytes.length);
        song.setSha256(sha256);
        song.setAddedAt(LocalDateTime.now());
        song.setAddedBy(user);
        song.setAlbum(album);
        return new Added(repo.save(song), false);
    }

    /** New title and date; an empty title or a missing date keeps the old one. */
    public Song update(Song song, String title, LocalDate songDate) {
        String cleaned = cleanTitle(title);
        if (!cleaned.isEmpty()) song.setTitle(cleaned);
        if (songDate != null) song.setSongDate(songDate);
        return repo.save(song);
    }

    /** Into the album, or back to "Unsorted" with null. Anyone may sort songs; it changes nothing else. */
    public Song move(Song song, SongAlbum album) {
        song.setAlbum(album);
        return repo.save(song);
    }

    /** Moves the songs with these ids (unknown ones are left out); returns how many there were. */
    public int moveAll(List<Long> ids, SongAlbum album) {
        if (ids == null || ids.isEmpty()) return 0;
        List<Song> songs = repo.findAllById(ids);
        for (Song song : songs) song.setAlbum(album);
        repo.saveAll(songs);
        return songs.size();
    }

    public void delete(Song song) {
        Path file = dir.resolve(song.getFileName()).normalize();
        if (file.startsWith(dir)) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // The song goes away anyway; a leftover file is harmless
            }
        }
        repo.delete(song);
    }

    /** One more play in the jukebox. Returns false if there is no such song. */
    public boolean countPlay(Long id) {
        return id != null && repo.countPlay(id, LocalDateTime.now()) > 0;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /**
     * The song ids of a jukebox link: "3,7,12" (any other separator works, too: "3-7-12",
     * "3 7 12"). Repeated ids count once, at most MAX_PLAYLIST.
     */
    public static List<Long> parseIds(String value) {
        return parseIds(value, MAX_PLAYLIST);
    }

    /** Like {@link #parseIds(String)}, with at most max ids (for moving the ticked songs). */
    public static List<Long> parseIds(String value, int max) {
        if (value == null) return List.of();
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (String part : value.split("[^0-9]+")) {
            if (part.isEmpty() || part.length() > 18) continue;
            long id = Long.parseLong(part);
            if (id > 0) ids.add(id);
            if (ids.size() >= max) break;
        }
        return new ArrayList<>(ids);
    }

    /** Media type from the first bytes of a file; null if it is no audio format a browser plays. */
    static String detectType(byte[] b) {
        if (b == null || b.length < 12) return null;
        if (startsWith(b, 0, "ID3")) return "audio/mpeg";
        if (startsWith(b, 0, "OggS")) return "audio/ogg";
        if (startsWith(b, 0, "fLaC")) return "audio/flac";
        if (startsWith(b, 0, "RIFF") && startsWith(b, 8, "WAVE")) return "audio/wav";
        if (startsWith(b, 4, "ftyp")) {
            String brand = new String(b, 8, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            return MP4_BRANDS.contains(brand) ? "audio/mp4" : null;
        }
        if ((b[0] & 0xff) == 0x1A && (b[1] & 0xff) == 0x45 && (b[2] & 0xff) == 0xDF && (b[3] & 0xff) == 0xA3) {
            return "audio/webm";
        }
        // MPEG frame sync (11 bits set): layer bits 00 = AAC in ADTS frames, otherwise MP3
        if ((b[0] & 0xff) == 0xFF && (b[1] & 0xE0) == 0xE0) {
            int layer = (b[1] >> 1) & 0x03;
            return layer == 0 ? "audio/aac" : "audio/mpeg";
        }
        return null;
    }

    private static boolean startsWith(byte[] b, int offset, String ascii) {
        if (b.length < offset + ascii.length()) return false;
        for (int i = 0; i < ascii.length(); i++) {
            if (b[offset + i] != ascii.charAt(i)) return false;
        }
        return true;
    }

    /** "C:\Music\broiler_blues.mp3" → "broiler blues" */
    static String titleFromFileName(String fileName) {
        String name = cleanFileName(fileName);
        name = name.replaceFirst("\\.[A-Za-z0-9]{1,5}$", "").replace('_', ' ');
        String title = cleanTitle(name);
        return title.isEmpty() ? "Untitled song" : title;
    }

    /** File name for messages: without a path some browsers send */
    static String cleanFileName(String fileName) {
        String name = fileName == null ? "" : fileName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        return name.isEmpty() ? "song" : limit(name, Song.MAX_TITLE_LENGTH);
    }

    /** One line, no control characters, at most 200 characters; "" if nothing is left */
    static String cleanTitle(String title) {
        if (title == null) return "";
        String cleaned = title.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        return limit(cleaned, Song.MAX_TITLE_LENGTH);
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
