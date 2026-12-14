package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.Song;
import com.nameapp.model.SongAlbum;
import com.nameapp.service.AppUserService;
import com.nameapp.service.SongAlbumService;
import com.nameapp.service.SongService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * The jukebox (hidden page /music, not linked anywhere): upload songs, play and
 * download them, and build links with ?music=1,2,3 that open a small jukebox at the
 * bottom right of any page (js/jukebox.js, which also reports each play here).
 * Everyone with the name login can listen; only the uploader may rename or delete a song.
 * Songs are grouped in albums that anyone can create; anyone may upload into an album or
 * move songs between albums and "Unsorted" (songs without an album). Only an album's
 * creator may rename or delete it; deleting it puts its songs back under "Unsorted".
 */
@Controller
@RequestMapping("/music")
public class MusicController {

    private final SongService songService;
    private final SongAlbumService albumService;
    private final AppUserService userService;

    public MusicController(SongService songService, SongAlbumService albumService, AppUserService userService) {
        this.songService = songService;
        this.albumService = albumService;
        this.userService = userService;
    }

    // ── Helper: get current user from cookie ─────────────────────────────────

    private Optional<AppUser> currentUser(HttpServletRequest request) {
        if (request.getCookies() == null) return Optional.empty();
        return Arrays.stream(request.getCookies())
                .filter(c -> "nameapp_user".equals(c.getName()))
                .map(c -> {
                    try {
                        String name = java.net.URLDecoder.decode(c.getValue(), StandardCharsets.UTF_8);
                        return userService.findByName(name).orElse(null);
                    } catch (Exception e) { return null; }
                })
                .filter(Objects::nonNull)
                .findFirst();
    }

    private static boolean isUploader(Song song, AppUser user) {
        return song.getAddedBy() != null && song.getAddedBy().getId().equals(user.getId());
    }

    private static boolean isCreator(SongAlbum album, AppUser user) {
        return album.getCreatedBy() != null && album.getCreatedBy().getId().equals(user.getId());
    }

    /** The album of a form field ("3"); null for "" (Unsorted), a missing or an unknown album */
    private SongAlbum album(String albumId) {
        if (albumId == null || albumId.isBlank()) return null;
        try {
            return albumService.find(Long.valueOf(albumId.trim())).orElse(null);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Where to show an album on the page */
    private static String anchor(SongAlbum album) {
        return album != null ? "album-" + album.getId() : "unsorted";
    }

    /** "2026-12-04" from the date field; null if empty or not a date */
    private static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    // ── The hidden page ──────────────────────────────────────────────────────

    /** album: preselected in the upload form (from an album's "Upload here") */
    @GetMapping
    public String page(@RequestParam(required = false) String album,
                       HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) {
            // Come back here after the name login
            request.getSession().setAttribute("redirectAfterLogin", "/music");
            return "redirect:/";
        }
        model.addAttribute("user", user.get());
        List<Song> songs = songService.findAll();
        SongAlbum uploadAlbum = album(album);
        model.addAttribute("songs", songs);
        model.addAttribute("shelves", albumService.shelves(songs));
        model.addAttribute("albums", albumService.findAll());
        model.addAttribute("uploadAlbumId", uploadAlbum != null ? uploadAlbum.getId() : null);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("maxPlaylist", SongService.MAX_PLAYLIST);
        return "music";
    }

    /** albumId: the album to upload into; empty for "Unsorted" */
    @PostMapping("/upload")
    public String upload(@RequestParam(required = false) List<MultipartFile> files,
                         @RequestParam(required = false) String songDate,
                         @RequestParam(required = false) String albumId,
                         HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";

        SongAlbum album = album(albumId);
        SongService.UploadResult result = songService.addFiles(files, parseDate(songDate), album, user.get());
        List<String> notes = new ArrayList<>();
        if (result.getAdded() > 0) {
            String where = album != null ? " to “" + album.getName() + "”." : ".";
            notes.add((result.getAdded() == 1 ? "1 song added" : result.getAdded() + " songs added") + where);
        }
        for (String title : result.getDuplicates()) notes.add("“" + title + "” was already there.");
        if (notes.isEmpty() && result.getErrors().isEmpty()) notes.add("Please choose a song.");
        redirect.addFlashAttribute("musicNotice", String.join(" ", notes));
        redirect.addFlashAttribute("musicErrors", result.getErrors());
        return result.getAdded() > 0 ? "redirect:/music#" + anchor(album) : "redirect:/music";
    }

    @PostMapping("/{id}/edit")
    public String edit(@PathVariable Long id,
                       @RequestParam(required = false) String title,
                       @RequestParam(required = false) String songDate,
                       HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        songService.find(id).filter(song -> isUploader(song, user.get())).ifPresent(song -> {
            songService.update(song, title, parseDate(songDate));
            redirect.addFlashAttribute("musicNotice", "“" + song.getTitle() + "” saved.");
        });
        return "redirect:/music";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        songService.find(id).filter(song -> isUploader(song, user.get())).ifPresent(song -> {
            songService.delete(song);
            redirect.addFlashAttribute("musicNotice", "“" + song.getTitle() + "” deleted.");
        });
        return "redirect:/music";
    }

    /** Into an album (albumId), or back to "Unsorted" (albumId empty). Anyone may sort songs. */
    @PostMapping("/{id}/move")
    public String move(@PathVariable Long id, @RequestParam(required = false) String albumId,
                       HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<Song> song = songService.find(id);
        if (song.isEmpty()) return "redirect:/music";
        SongAlbum album = album(albumId);
        songService.move(song.get(), album);
        redirect.addFlashAttribute("musicNotice", "“" + song.get().getTitle() + "” moved to “"
                + (album != null ? album.getName() : SongAlbumService.UNSORTED) + "”.");
        return "redirect:/music#song-" + id;
    }

    /** The songs ticked on the page (ids=3,7,12) into an album, or back to "Unsorted". */
    @PostMapping("/move")
    public String moveSeveral(@RequestParam(required = false) String ids,
                              @RequestParam(required = false) String albumId,
                              HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        SongAlbum album = album(albumId);
        int moved = songService.moveAll(SongService.parseIds(ids, Integer.MAX_VALUE), album);
        if (moved == 0) {
            redirect.addFlashAttribute("musicNotice", "Please tick the songs to move first.");
            return "redirect:/music";
        }
        redirect.addFlashAttribute("musicNotice", (moved == 1 ? "1 song" : moved + " songs") + " moved to “"
                + (album != null ? album.getName() : SongAlbumService.UNSORTED) + "”.");
        return "redirect:/music#" + anchor(album);
    }

    // ── Albums ───────────────────────────────────────────────────────────────

    @PostMapping("/albums")
    public String createAlbum(@RequestParam(required = false) String name,
                              HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        try {
            SongAlbum album = albumService.create(name, user.get());
            redirect.addFlashAttribute("musicNotice", "Album “" + album.getName()
                    + "” created. Upload songs into it or move songs there.");
            return "redirect:/music#" + anchor(album);
        } catch (SongAlbumService.AlbumException e) {
            redirect.addFlashAttribute("musicErrors", List.of(e.getMessage()));
            return "redirect:/music";
        }
    }

    @PostMapping("/albums/{id}/rename")
    public String renameAlbum(@PathVariable Long id, @RequestParam(required = false) String name,
                              HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<SongAlbum> album = albumService.find(id).filter(a -> isCreator(a, user.get()));
        if (album.isEmpty()) return "redirect:/music";
        try {
            albumService.rename(album.get(), name);
            redirect.addFlashAttribute("musicNotice", "Album “" + album.get().getName() + "” saved.");
        } catch (SongAlbumService.AlbumException e) {
            redirect.addFlashAttribute("musicErrors", List.of(e.getMessage()));
        }
        return "redirect:/music#" + anchor(album.get());
    }

    @PostMapping("/albums/{id}/delete")
    public String deleteAlbum(@PathVariable Long id, HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        albumService.find(id).filter(album -> isCreator(album, user.get())).ifPresent(album -> {
            int songs = albumService.delete(album);
            String moved = songs == 0 ? "" : songs == 1
                    ? " Its song is under “" + SongAlbumService.UNSORTED + "” now."
                    : " Its " + songs + " songs are under “" + SongAlbumService.UNSORTED + "” now.";
            redirect.addFlashAttribute("musicNotice", "Album “" + album.getName() + "” deleted." + moved);
        });
        return "redirect:/music";
    }

    // ── The song files ───────────────────────────────────────────────────────

    /** Plays in the browser; Spring answers range requests (seeking) with 206 by itself. */
    @GetMapping("/{id}/audio")
    public ResponseEntity<Resource> audio(@PathVariable Long id, HttpServletRequest request) {
        return file(id, request, false);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id, HttpServletRequest request) {
        return file(id, request, true);
    }

    private ResponseEntity<Resource> file(Long id, HttpServletRequest request, boolean download) {
        if (currentUser(request).isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        Optional<Song> song = songService.find(id);
        Optional<Path> path = song.flatMap(songService::file);
        if (path.isEmpty()) return ResponseEntity.notFound().build();

        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(song.get().getDownloadName(), StandardCharsets.UTF_8)
                .build();
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(song.get().getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                // A song's file never changes, so the browser may keep it (only for this user)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate());
        if (song.get().getSha256() != null) response.eTag(song.get().getSha256());
        return response.body(new FileSystemResource(path.get()));
    }

    // ── For the jukebox (js/jukebox.js) ──────────────────────────────────────

    /** The songs of a jukebox link (?ids=3,7,12) in the link's order; unknown ids are left out. */
    @GetMapping(value = "/playlist", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<List<Map<String, Object>>> playlist(@RequestParam(required = false) String ids,
                                                              HttpServletRequest request) {
        if (currentUser(request).isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        List<Map<String, Object>> songs = new ArrayList<>();
        for (Song song : songService.playlist(SongService.parseIds(ids))) {
            songs.add(entry(song, request));
        }
        return ResponseEntity.ok(songs);
    }

    /**
     * The "jukebox" easter egg (typed on any page, or JUKEBOX in the Symbolics command line):
     * the first song for an empty jukebox, otherwise a random song it doesn't have yet
     * (have=3,7,12). 204 when there is none left.
     */
    @GetMapping(value = "/pick", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> pick(@RequestParam(required = false) String have,
                                                    HttpServletRequest request) {
        if (currentUser(request).isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return songService.pick(SongService.parseIds(have))
                .map(song -> ResponseEntity.ok(entry(song, request)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    private static Map<String, Object> entry(Song song, HttpServletRequest request) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", song.getId());
        entry.put("title", song.getTitle());
        entry.put("date", song.getSongDate() != null ? song.getSongDate().toString() : null);
        entry.put("url", request.getContextPath() + "/music/" + song.getId() + "/audio");
        return entry;
    }

    /** The jukebox reports a play (after 30 seconds of listening, or the whole song if it is shorter). */
    @PostMapping("/{id}/played")
    @ResponseBody
    public ResponseEntity<Void> played(@PathVariable Long id, HttpServletRequest request) {
        if (currentUser(request).isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return songService.countPlay(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }
}
