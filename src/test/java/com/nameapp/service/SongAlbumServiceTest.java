package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.Song;
import com.nameapp.model.SongAlbum;
import com.nameapp.repository.SongAlbumRepository;
import com.nameapp.repository.SongRepository;
import com.nameapp.service.SongAlbumService.AlbumException;
import com.nameapp.service.SongAlbumService.Shelf;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SongAlbumServiceTest {

    private SongAlbumRepository albumRepo;
    private SongRepository songRepo;
    private SongAlbumService service;
    private final List<SongAlbum> albums = new ArrayList<>();
    private final AppUser user = new AppUser();

    @BeforeEach
    void setUp() {
        albumRepo = mock(SongAlbumRepository.class);
        songRepo = mock(SongRepository.class);
        when(albumRepo.findAll()).thenReturn(albums);
        when(albumRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new SongAlbumService(albumRepo, songRepo);
    }

    private SongAlbum album(long id, String name) {
        SongAlbum album = new SongAlbum();
        album.setId(id);
        album.setName(name);
        albums.add(album);
        return album;
    }

    private static Song song(long id, SongAlbum album) {
        Song song = new Song();
        song.setId(id);
        song.setAlbum(album);
        return song;
    }

    @Test
    void createsAnAlbumWithACleanName() {
        SongAlbum album = service.create("  Christmas\tparty \n 2026 ", user);

        assertEquals("Christmas party 2026", album.getName());
        assertSame(user, album.getCreatedBy());
        assertNotNull(album.getCreatedAt());
        verify(albumRepo).save(album);
    }

    @Test
    void namesAreUniqueIgnoringCaseAndSpaces() {
        album(1L, "Broiler Classics");

        AlbumException e = assertThrows(AlbumException.class, () -> service.create("broiler   classics", user));
        assertTrue(e.getMessage().contains("Broiler Classics"), e.getMessage());
        verify(albumRepo, never()).save(any());
    }

    @Test
    void refusesAnEmptyNameAndTheNameOfUnsorted() {
        assertThrows(AlbumException.class, () -> service.create("   ", user));
        assertThrows(AlbumException.class, () -> service.create(null, user));
        assertThrows(AlbumException.class, () -> service.create(" unsorted ", user));
        verify(albumRepo, never()).save(any());
    }

    @Test
    void longNamesAreCut() {
        SongAlbum album = service.create("x".repeat(150), user);
        assertEquals(SongAlbum.MAX_NAME_LENGTH, album.getName().length());
    }

    @Test
    void renameMayKeepItsOwnNameButNotTakeAnother() {
        SongAlbum mine = album(1L, "Summer");
        album(2L, "Winter");

        service.rename(mine, "SUMMER");
        assertEquals("SUMMER", mine.getName());

        assertThrows(AlbumException.class, () -> service.rename(mine, "winter"));
        assertEquals("SUMMER", mine.getName());
    }

    @Test
    void deletingAnAlbumKeepsItsSongsAsUnsorted() {
        SongAlbum album = album(5L, "Old stuff");
        when(songRepo.clearAlbum(5L)).thenReturn(3);

        assertEquals(3, service.delete(album));

        var order = inOrder(songRepo, albumRepo);
        order.verify(songRepo).clearAlbum(5L);
        order.verify(albumRepo).delete(album);
        verify(songRepo, never()).delete(any());
    }

    @Test
    void shelvesListAlbumsByNameThenUnsorted() {
        SongAlbum winter = album(1L, "winter");
        SongAlbum autumn = album(2L, "Autumn");
        SongAlbum empty = album(3L, "Summer");
        Song a = song(10L, winter);
        Song b = song(11L, null);
        Song c = song(12L, autumn);
        Song d = song(13L, winter);

        List<Shelf> shelves = service.shelves(List.of(a, b, c, d));

        assertEquals(List.of("Autumn", "Summer", "winter", "Unsorted"),
                shelves.stream().map(Shelf::getName).collect(Collectors.toList()));
        assertEquals(List.of(c), shelves.get(0).getSongs());
        assertTrue(shelves.get(1).getSongs().isEmpty(), "empty albums are shown, to upload or move songs into");
        assertSame(empty, shelves.get(1).getAlbum());
        assertEquals(List.of(a, d), shelves.get(2).getSongs(), "songs keep their order within an album");
        assertEquals(List.of(b), shelves.get(3).getSongs());
        assertTrue(shelves.get(3).isUnsorted());
        assertEquals("album-2", shelves.get(0).getKey());
        assertEquals("unsorted", shelves.get(3).getKey());
    }

    @Test
    void unsortedIsLeftOutWhenEmptyUnlessThereIsNothingElse() {
        SongAlbum album = album(1L, "All of them");
        assertEquals(List.of("All of them"), service.shelves(List.of(song(1L, album))).stream()
                .map(Shelf::getName).collect(Collectors.toList()));

        albums.clear();
        List<Shelf> nothing = service.shelves(List.of());
        assertEquals(1, nothing.size());
        assertTrue(nothing.get(0).isUnsorted());

        List<Shelf> before = service.shelves(List.of(song(1L, null), song(2L, null)));
        assertEquals(1, before.size(), "songs from before albums existed are all unsorted");
        assertEquals(2, before.get(0).getSongs().size());
    }
}
