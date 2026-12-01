package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.ItemList;
import com.nameapp.model.MenuAttachment;
import com.nameapp.repository.MenuAttachmentRepository;
import com.nameapp.service.MenuAttachmentService.MenuAttachmentException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MenuAttachmentServiceTest {

    private static final byte[] PDF = "%PDF-1.4 a small menu".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 1, 2};

    @TempDir
    Path uploads;

    private MenuAttachmentRepository repo;
    private MenuAttachmentService service;
    private ItemList list;
    private final AppUser user = new AppUser();

    @BeforeEach
    void setUp() {
        repo = mock(MenuAttachmentRepository.class);
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new MenuAttachmentService(repo, uploads);
        list = new ItemList();
        list.setId(1L);
    }

    @Test
    void detectsTypeFromContentNotName() {
        assertEquals("application/pdf", MenuAttachmentService.detectType(PDF));
        assertEquals("image/png", MenuAttachmentService.detectType(PNG));
        assertEquals("image/jpeg", MenuAttachmentService.detectType(
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals("image/webp", MenuAttachmentService.detectType("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.US_ASCII)));
        assertNull(MenuAttachmentService.detectType("<html><script>alert(1)</script>".getBytes(StandardCharsets.US_ASCII)));
        assertNull(MenuAttachmentService.detectType(new byte[3]));
    }

    @Test
    void storesFileUnderGeneratedNameWithMatchingExtension() throws Exception {
        MenuAttachment a = service.addFile(list, PDF, "C:\\Users\\x\\Speisekarte Mario.pdf", user).getAttachment();

        assertEquals(MenuAttachment.Kind.FILE, a.getKind());
        assertEquals("Speisekarte Mario.pdf", a.getTitle());
        assertEquals("application/pdf", a.getContentType());
        assertTrue(a.getUrl().matches("/uploads/menus/[0-9a-f-]{36}\\.pdf"), a.getUrl());
        Path stored = uploads.resolve("menus").resolve(a.getUrl().substring("/uploads/menus/".length()));
        assertArrayEquals(PDF, Files.readAllBytes(stored));
        assertEquals(List.of(a), list.getAttachments());
        assertTrue(a.isPdf());
        assertEquals("PDF · 1 KB", a.getDetails());
    }

    @Test
    void refusesOtherFilesEvenWithAHarmlessName() {
        MenuAttachmentException e = assertThrows(MenuAttachmentException.class, () ->
                service.addFile(list, "<html>evil</html>xxxx".getBytes(StandardCharsets.US_ASCII), "menu.pdf", user));
        assertTrue(e.getMessage().contains("menu.pdf"), e.getMessage());
        verify(repo, never()).save(any());
    }

    @Test
    void sameFileTwiceIsKeptOnce() {
        MenuAttachment first = service.addFile(list, PDF, "a.pdf", user).getAttachment();
        MenuAttachmentService.Added second = service.addFile(list, PDF, "copy.pdf", user);
        assertTrue(second.isDuplicate());
        assertSame(first, second.getAttachment());
        assertEquals(1, list.getAttachments().size());
    }

    @Test
    void uploadsSeveralFilesAndReportsErrors() {
        MenuAttachmentService.UploadResult result = service.addFiles(list, List.of(
                new MockMultipartFile("files", "karte.pdf", "application/pdf", PDF),
                new MockMultipartFile("files", "foto.png", "image/png", PNG),
                new MockMultipartFile("files", "notes.txt", "text/plain", "hello world!".getBytes(StandardCharsets.US_ASCII))),
                user);
        assertEquals(2, result.getAdded());
        assertEquals(1, result.getErrors().size());
        assertTrue(result.getErrors().get(0).contains("notes.txt"));
    }

    @Test
    void linksMustBeWebAddresses() {
        MenuAttachment link = service.addLink(list, "www.pizzeria-mario.de/karte", null, user).getAttachment();
        assertEquals("https://www.pizzeria-mario.de/karte", link.getUrl());
        assertEquals("Menu on pizzeria-mario.de", link.getTitle());
        assertEquals("pizzeria-mario.de", link.getDetails());
        assertTrue(service.addLink(list, "https://www.pizzeria-mario.de/karte", "Again", user).isDuplicate());
        assertEquals("Lunch", service.addLink(list, "http://example.com:8080/x", "Lunch", user).getAttachment().getTitle());

        for (String bad : new String[]{"javascript:alert(1)", "file:///etc/passwd", "data:text/html,hi", "", "not a url"}) {
            assertThrows(MenuAttachmentException.class, () -> service.addLink(list, bad, null, user), bad);
        }
    }

    @Test
    void deleteRemovesEntryAndFile() throws Exception {
        MenuAttachment a = service.addFile(list, PNG, "foto.png", user).getAttachment();
        Path stored = uploads.resolve("menus").resolve(a.getUrl().substring("/uploads/menus/".length()));
        assertTrue(Files.exists(stored));

        service.delete(a);
        assertFalse(Files.exists(stored));
        assertTrue(list.getAttachments().isEmpty());
        verify(repo).delete(a);
    }

    @Test
    void keepsAtMostThirtyEntriesPerList() {
        for (int i = 0; i < MenuAttachmentService.MAX_PER_LIST; i++) {
            service.addLink(list, "https://example.com/" + i, null, user);
        }
        assertThrows(MenuAttachmentException.class, () -> service.addLink(list, "https://example.com/more", null, user));
    }
}
