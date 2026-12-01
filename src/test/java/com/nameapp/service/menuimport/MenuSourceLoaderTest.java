package com.nameapp.service.menuimport;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class MenuSourceLoaderTest {

    private final MenuSourceLoader loader = new MenuSourceLoader(new WebPageFetcher());

    /** A JPEG with an EXIF block that only holds the orientation tag. */
    private static byte[] jpegWithOrientation(int width, int height, int orientation) throws Exception {
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpeg", plain);
        byte[] jpeg = plain.toByteArray();
        byte[] tiff = {'M', 'M', 0, 42, 0, 0, 0, 8,            // big endian, IFD0 at offset 8
                0, 1,                                           // one entry
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0,
                0, 0, 0, 0};                                    // no next IFD
        int length = 2 + 6 + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);                                  // FFD8
        out.write(new byte[]{(byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length});
        out.write("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
        out.write(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    @Test
    void readsExifOrientation() throws Exception {
        assertEquals(6, MenuSourceLoader.exifOrientation(jpegWithOrientation(40, 20, 6)));
        assertEquals(1, MenuSourceLoader.exifOrientation(jpegWithOrientation(40, 20, 1)));
        assertEquals(1, MenuSourceLoader.exifOrientation("not a jpeg".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void turnsPhotosUprightAndScalesThemDown() throws Exception {
        MenuSource source = loader.fromUpload(new MockMultipartFile("file", "menu.jpg", "image/jpeg",
                jpegWithOrientation(4000, 3000, 6)));
        assertEquals(MenuSource.Kind.IMAGE, source.getKind());
        assertEquals("image/jpeg", source.getMediaType());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(source.getBytes()));
        assertEquals(1500, img.getWidth());                      // portrait now: 2000 x 1500 turned
        assertEquals(2000, img.getHeight());
    }

    @Test
    void recognisesPdfByContentAndRefusesOtherFiles() {
        MenuSource pdf = loader.fromUpload(new MockMultipartFile("file", "karte", "application/octet-stream",
                "%PDF-1.4".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(MenuSource.Kind.PDF, pdf.getKind());
        assertThrows(MenuImportException.class, () -> loader.fromUpload(new MockMultipartFile("file", "menu.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", new byte[]{1, 2, 3})));
    }

    @Test
    void pageTextKeepsTableRowsTogether() {
        String text = MenuSourceLoader.toText(Jsoup.parse("""
                <h2>Pizza</h2>
                <table><tr><td>Margherita</td><td>7,50 €</td></tr><tr><td>Salami</td><td>8,50 €</td></tr></table>
                <ul><li>Cola <b>2,50</b></li></ul>""").body());
        assertTrue(text.contains("Margherita 7,50 €"), text);
        assertTrue(text.contains("Salami 8,50 €"), text);
        assertTrue(text.contains("Cola 2,50"), text);
        assertEquals(3, new MenuTextParser().parse(text).items.size(), text);
    }
}
