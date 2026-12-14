package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.Song;
import com.nameapp.model.SongAlbum;
import com.nameapp.repository.SongRepository;
import com.nameapp.service.SongService.SongException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class SongServiceTest {

    private static final byte[] MP3_ID3 = "ID3\u0004\0\0\0\0\0\0 broiler".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] MP3_FRAME = {(byte) 0xFF, (byte) 0xFB, (byte) 0x90, 0x64, 0, 0, 0, 0, 0, 0, 0, 0};

    @TempDir
    Path music;

    private SongRepository repo;
    private SongService service;
    private final AppUser user = new AppUser();

    @BeforeEach
    void setUp() {
        repo = mock(SongRepository.class);
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(repo.findFirstBySha256(any())).thenReturn(Optional.empty());
        service = new SongService(repo, music);
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    @Test
    void detectsAudioFromContentNotName() {
        assertEquals("audio/mpeg", SongService.detectType(MP3_ID3));
        assertEquals("audio/mpeg", SongService.detectType(MP3_FRAME));
        assertEquals("audio/aac", SongService.detectType(
                new byte[]{(byte) 0xFF, (byte) 0xF1, 0x50, (byte) 0x80, 0, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals("audio/mp4", SongService.detectType(ascii("\0\0\0\u0020ftypM4A \0\0\0\0")));
        assertEquals("audio/ogg", SongService.detectType(ascii("OggS\0\u0002\0\0\0\0\0\0")));
        assertEquals("audio/wav", SongService.detectType(ascii("RIFF\0\0\0\0WAVEfmt ")));
        assertEquals("audio/flac", SongService.detectType(ascii("fLaC\0\0\0x\0\0\0\0")));
        assertEquals("audio/webm", SongService.detectType(
                new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0, 0, 0, 0, 0, 0, 0, 0}));

        // Pictures, pages and too little data are no songs
        assertNull(SongService.detectType(ascii("\0\0\0\u0018ftypheic\0\0\0\0")));
        assertNull(SongService.detectType(ascii("RIFF\0\0\0\0WEBPVP8 ")));
        assertNull(SongService.detectType(
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0}));
        assertNull(SongService.detectType(ascii("<html><script>alert(1)</script>")));
        assertNull(SongService.detectType(new byte[3]));
    }

    @Test
    void storesSongUnderGeneratedNameWithTitleFromFileName() throws Exception {
        LocalDate date = LocalDate.of(2025, 6, 13);
        Song song = service.addFile(MP3_ID3, "C:\\Music\\Broiler_Blues.mp3", date, null, user).getSong();

        assertEquals("Broiler Blues", song.getTitle());
        assertEquals(date, song.getSongDate());
        assertEquals("audio/mpeg", song.getContentType());
        assertEquals("MP3", song.getFormat());
        assertEquals(0, song.getPlayCount());
        assertSame(user, song.getAddedBy());
        assertTrue(song.getFileName().matches("[0-9a-f-]{36}\\.mp3"), song.getFileName());
        assertArrayEquals(MP3_ID3, Files.readAllBytes(music.resolve(song.getFileName())));
        assertEquals(Optional.of(music.resolve(song.getFileName()).toAbsolutePath().normalize()), service.file(song));
        assertEquals("Broiler Blues.mp3", song.getDownloadName());
    }

    @Test
    void dateDefaultsToToday() {
        Song song = service.addFile(MP3_FRAME, "song.mp3", null, null, user).getSong();
        assertEquals(LocalDate.now(), song.getSongDate());
    }

    @Test
    void refusesOtherFilesEvenWithASongName() {
        SongException e = assertThrows(SongException.class, () ->
                service.addFile(ascii("<html>evil</html>xxxx"), "hit.mp3", null, null, user));
        assertTrue(e.getMessage().contains("hit.mp3"), e.getMessage());
        verify(repo, never()).save(any());
    }

    @Test
    void sameFileTwiceIsKeptOnce() {
        Song first = service.addFile(MP3_ID3, "a.mp3", null, null, user).getSong();
        when(repo.findFirstBySha256(first.getSha256())).thenReturn(Optional.of(first));

        SongService.Added again = service.addFile(MP3_ID3, "copy of a.mp3", null, null, user);

        assertTrue(again.isDuplicate());
        assertSame(first, again.getSong());
        verify(repo, times(1)).save(any());
    }

    @Test
    void uploadReportsAddedDuplicatesAndErrors() {
        SongService.UploadResult result = service.addFiles(List.of(
                new MockMultipartFile("files", "one.mp3", "audio/mpeg", MP3_FRAME),
                new MockMultipartFile("files", "notes.txt", "text/plain", ascii("just some text here")),
                new MockMultipartFile("files", "empty.mp3", "audio/mpeg", new byte[0])), null, null, user);

        assertEquals(1, result.getAdded());
        assertEquals(1, result.getErrors().size());
        assertTrue(result.getErrors().get(0).contains("notes.txt"));
        assertTrue(result.getDuplicates().isEmpty());
    }

    @Test
    void uploadGoesStraightIntoTheChosenAlbum() {
        SongAlbum album = new SongAlbum();
        album.setId(3L);
        album.setName("Christmas party");

        SongService.UploadResult result = service.addFiles(List.of(
                new MockMultipartFile("files", "one.mp3", "audio/mpeg", MP3_FRAME),
                new MockMultipartFile("files", "two.mp3", "audio/mpeg", MP3_ID3)), null, album, user);

        assertEquals(2, result.getAdded());
        verify(repo, times(2)).save(argThat(song -> song.getAlbum() == album));
        assertNull(service.addFile(ascii("ID3\u0004\0\0\0\0\0\0 other"), "three.mp3", null, null, user)
                .getSong().getAlbum(), "without an album a song is unsorted");
    }

    @Test
    void aFileThatIsAlreadyThereStaysInItsAlbum() {
        SongAlbum before = new SongAlbum();
        before.setId(1L);
        SongAlbum chosen = new SongAlbum();
        chosen.setId(2L);
        Song first = service.addFile(MP3_ID3, "a.mp3", null, before, user).getSong();
        when(repo.findFirstBySha256(first.getSha256())).thenReturn(Optional.of(first));

        SongService.Added again = service.addFile(MP3_ID3, "a.mp3", null, chosen, user);

        assertTrue(again.isDuplicate());
        assertSame(before, again.getSong().getAlbum());
    }

    @Test
    void movesSongsIntoAnAlbumAndBack() {
        SongAlbum album = new SongAlbum();
        album.setId(3L);
        Song song = service.addFile(MP3_ID3, "a.mp3", null, null, user).getSong();

        service.move(song, album);
        assertSame(album, song.getAlbum());

        service.move(song, null);
        assertNull(song.getAlbum());
    }

    @Test
    void movesSeveralSongsAtOnceAndSkipsUnknownOnes() {
        SongAlbum album = new SongAlbum();
        album.setId(3L);
        Song a = new Song();
        a.setId(1L);
        Song b = new Song();
        b.setId(2L);
        when(repo.findAllById(List.of(1L, 2L, 9L))).thenReturn(List.of(a, b));

        assertEquals(2, service.moveAll(List.of(1L, 2L, 9L), album));
        assertSame(album, a.getAlbum());
        assertSame(album, b.getAlbum());
        verify(repo).saveAll(List.of(a, b));

        assertEquals(0, service.moveAll(List.of(), album));
        assertEquals(0, service.moveAll(null, album));
    }

    @Test
    void updateKeepsOldValuesForEmptyInput() {
        Song song = service.addFile(MP3_ID3, "a.mp3", LocalDate.of(2024, 1, 1), null, user).getSong();

        service.update(song, "  Broiler\nHymne  ", null);
        assertEquals("Broiler Hymne", song.getTitle());
        assertEquals(LocalDate.of(2024, 1, 1), song.getSongDate());

        service.update(song, "   ", LocalDate.of(2026, 12, 4));
        assertEquals("Broiler Hymne", song.getTitle());
        assertEquals(LocalDate.of(2026, 12, 4), song.getSongDate());
    }

    @Test
    void deleteRemovesTheFile() {
        Song song = service.addFile(MP3_ID3, "a.mp3", null, null, user).getSong();
        Path file = music.resolve(song.getFileName());
        assertTrue(Files.exists(file));

        service.delete(song);

        assertFalse(Files.exists(file));
        verify(repo).delete(song);
    }

    @Test
    void fileOutsideTheMusicFolderIsNeverServed() {
        Song song = new Song();
        song.setFileName("../data/yatta_yam_yam_db.mv.db");
        assertEquals(Optional.empty(), service.file(song));
    }

    @Test
    void parsesIdsOfAJukeboxLink() {
        assertEquals(List.of(3L, 7L, 12L), SongService.parseIds("3,7,12"));
        assertEquals(List.of(3L, 7L, 12L), SongService.parseIds(" 3 - 7 ; 12,"));
        assertEquals(List.of(5L, 2L), SongService.parseIds("5,2,5,0,2"));
        assertEquals(List.of(), SongService.parseIds("off"));
        assertEquals(List.of(), SongService.parseIds(null));
        assertEquals(List.of(), SongService.parseIds("99999999999999999999999"));
        assertEquals(SongService.MAX_PLAYLIST, SongService.parseIds(
                String.join(",", java.util.stream.IntStream.rangeClosed(1, 80).mapToObj(String::valueOf).toList())).size());
        // Moving the ticked songs isn't limited like a jukebox link
        assertEquals(80, SongService.parseIds(
                String.join(",", java.util.stream.IntStream.rangeClosed(1, 80).mapToObj(String::valueOf).toList()),
                Integer.MAX_VALUE).size());
    }

    @Test
    void playlistKeepsTheLinksOrderAndSkipsUnknownSongs() {
        Song a = new Song();
        a.setId(1L);
        Song b = new Song();
        b.setId(2L);
        when(repo.findAllById(List.of(2L, 9L, 1L))).thenReturn(List.of(a, b));

        assertEquals(List.of(b, a), service.playlist(List.of(2L, 9L, 1L)));
    }

    @Test
    void jukeboxEasterEggStartsWithTheFirstSong() {
        Song first = new Song();
        first.setId(4L);
        when(repo.findFirstByOrderBySongDateAscIdAsc()).thenReturn(Optional.of(first));

        assertEquals(Optional.of(first), service.pick(List.of()));
        verify(repo, never()).findAllIds();
    }

    @Test
    void jukeboxEasterEggAddsARandomSongItDoesNotHaveYet() {
        Song two = new Song();
        two.setId(2L);
        Song four = new Song();
        four.setId(4L);
        when(repo.findAllIds()).thenReturn(List.of(4L, 1L, 3L, 2L));
        when(repo.findById(2L)).thenReturn(Optional.of(two));
        when(repo.findById(4L)).thenReturn(Optional.of(four));
        java.util.Random random = mock(java.util.Random.class);

        // Left are 2 and 4 (sorted); the dice decide which
        when(random.nextInt(2)).thenReturn(0);
        assertEquals(Optional.of(two), service.pick(List.of(1L, 3L), random));
        when(random.nextInt(2)).thenReturn(1);
        assertEquals(Optional.of(four), service.pick(List.of(3L, 1L), random));

        // Every song is in already
        assertEquals(Optional.empty(), service.pick(List.of(1L, 2L, 3L, 4L), random));
    }

    @Test
    void jukeboxEasterEggStopsWhenTheJukeboxIsFull() {
        List<Long> full = java.util.stream.LongStream.rangeClosed(1, SongService.MAX_PLAYLIST).boxed().toList();
        assertEquals(Optional.empty(), service.pick(full));
        verify(repo, never()).findAllIds();
    }

    @Test
    void titleFromFileName() {
        assertEquals("Broiler Blues", SongService.titleFromFileName("/x/Broiler_Blues.MP3"));
        assertEquals("Untitled song", SongService.titleFromFileName(".mp3"));
        assertEquals("Song v1.2", SongService.titleFromFileName("Song v1.2.flac"));
    }

    @Test
    void downloadNameHasNoCharactersFileSystemsDislike() {
        Song song = new Song();
        song.setTitle("AC/DC: \"Broiler\"?");
        song.setFileName("x.m4a");
        assertEquals("AC DC Broiler.m4a", song.getDownloadName());
    }
}
