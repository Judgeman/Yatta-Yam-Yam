package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.Song;
import com.nameapp.model.SongAlbum;
import com.nameapp.repository.SongAlbumRepository;
import com.nameapp.repository.SongRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Albums on the hidden page /music: created by hand, one per name (case and spaces
 * ignored). Songs are uploaded straight into an album or moved there later
 * (SongService.move); songs without an album are shown under "Unsorted". Deleting an
 * album keeps its songs and puts them back under "Unsorted".
 */
@Service
@Transactional
public class SongAlbumService {

    /** The name of the group of songs without an album; no album may be called like this */
    public static final String UNSORTED = "Unsorted";

    private final SongAlbumRepository albumRepo;
    private final SongRepository songRepo;

    public SongAlbumService(SongAlbumRepository albumRepo, SongRepository songRepo) {
        this.albumRepo = albumRepo;
        this.songRepo = songRepo;
    }

    /** An album name that can't be used; the message is shown to the user as is. */
    public static class AlbumException extends RuntimeException {
        public AlbumException(String message) {
            super(message);
        }
    }

    /**
     * The songs of one album on the page, or those without one (album null: "Unsorted").
     * key is the HTML id of its section: "album-3" or "unsorted".
     */
    public static class Shelf {
        private final SongAlbum album;
        private final List<Song> songs;

        Shelf(SongAlbum album, List<Song> songs) {
            this.album = album;
            this.songs = songs;
        }

        public SongAlbum getAlbum() { return album; }
        public List<Song> getSongs() { return songs; }
        public boolean isUnsorted() { return album == null; }
        public String getName() { return album != null ? album.getName() : UNSORTED; }
        public String getKey() { return album != null ? "album-" + album.getId() : "unsorted"; }
    }

    static final Comparator<SongAlbum> BY_NAME = Comparator
            .comparing((SongAlbum a) -> SongAlbum.normalize(a.getName()))
            .thenComparing(SongAlbum::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    // ── Reading ──────────────────────────────────────────────────────────────

    /** All albums by name (case ignored) */
    @Transactional(readOnly = true)
    public List<SongAlbum> findAll() {
        List<SongAlbum> all = new ArrayList<>(albumRepo.findAll());
        all.sort(BY_NAME);
        return all;
    }

    @Transactional(readOnly = true)
    public Optional<SongAlbum> find(Long id) {
        return id == null ? Optional.empty() : albumRepo.findById(id);
    }

    /**
     * The songs grouped for the page: every album by name (empty ones too, so songs can
     * be uploaded or moved into them), then "Unsorted". "Unsorted" is left out when it is
     * empty, unless there is nothing else to show. Within a group the songs keep the
     * order they come in (newest song date first).
     */
    @Transactional(readOnly = true)
    public List<Shelf> shelves(List<Song> songs) {
        Map<Long, List<Song>> byAlbum = new HashMap<>();
        List<Song> unsorted = new ArrayList<>();
        for (Song song : songs) {
            if (song.getAlbum() == null) unsorted.add(song);
            else byAlbum.computeIfAbsent(song.getAlbum().getId(), id -> new ArrayList<>()).add(song);
        }
        List<Shelf> shelves = new ArrayList<>();
        for (SongAlbum album : findAll()) {
            shelves.add(new Shelf(album, byAlbum.getOrDefault(album.getId(), new ArrayList<>())));
        }
        if (!unsorted.isEmpty() || shelves.isEmpty()) shelves.add(new Shelf(null, unsorted));
        return shelves;
    }

    // ── Changing ─────────────────────────────────────────────────────────────

    public SongAlbum create(String name, AppUser user) {
        SongAlbum album = new SongAlbum();
        album.setName(checkedName(name, null));
        album.setCreatedAt(LocalDateTime.now());
        album.setCreatedBy(user);
        return albumRepo.save(album);
    }

    public SongAlbum rename(SongAlbum album, String name) {
        album.setName(checkedName(name, album));
        return albumRepo.save(album);
    }

    /** Deletes the album; its songs stay and go back to "Unsorted". Returns how many there were. */
    public int delete(SongAlbum album) {
        int songs = songRepo.clearAlbum(album.getId());
        albumRepo.delete(album);
        return songs;
    }

    /** The cleaned name, if no other album has it already (case and spaces ignored). */
    private String checkedName(String name, SongAlbum self) {
        String clean = SongAlbum.clean(name);
        if (clean.isEmpty()) throw new AlbumException("Enter a name for the album.");
        String key = SongAlbum.normalize(clean);
        if (key.equals(SongAlbum.normalize(UNSORTED))) {
            throw new AlbumException("“" + UNSORTED + "” is where songs without an album go. Choose another name.");
        }
        albumRepo.findAll().stream()
                .filter(other -> self == null || !other.getId().equals(self.getId()))
                .filter(other -> SongAlbum.normalize(other.getName()).equals(key))
                .findFirst()
                .ifPresent(other -> {
                    throw new AlbumException("There already is an album called “" + other.getName() + "”.");
                });
        return clean;
    }
}
