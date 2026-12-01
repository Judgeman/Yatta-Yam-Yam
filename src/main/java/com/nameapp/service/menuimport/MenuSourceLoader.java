package com.nameapp.service.menuimport;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Turns an uploaded file or a downloaded web page into a {@link MenuSource}. */
@Component
public class MenuSourceLoader {

    /** Longest text of a web page that is used (a menu is far shorter). */
    static final int MAX_TEXT_CHARS = 200_000;
    /** Photos are scaled down to this many pixels on the long edge before they are sent. */
    private static final int MAX_IMAGE_EDGE = 2000;

    private final WebPageFetcher fetcher;

    public MenuSourceLoader(WebPageFetcher fetcher) {
        this.fetcher = fetcher;
    }

    // ── Uploads ───────────────────────────────────────────────────────────────

    public MenuSource fromUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new MenuImportException("Please choose a file.");
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload";
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new MenuImportException("The file could not be read.", e);
        }
        return fromBytes(bytes, file.getContentType(), name);
    }

    // ── Web pages ─────────────────────────────────────────────────────────────

    public MenuSource fromUrl(String url) {
        WebPageFetcher.Page page = fetcher.fetch(url);
        String type = page.getContentType();
        if (isPdf(page.getBody(), type, page.getUrl()) || type.startsWith("image/")) {
            return fromBytes(page.getBody(), type, page.getUrl());
        }
        if (!type.isEmpty() && !type.contains("html") && !type.startsWith("text/")) {
            throw new MenuImportException("The address doesn't lead to a web page, PDF or picture (" + type + ").");
        }
        Document doc;
        try {
            // Charset from the page's meta tag, else UTF-8
            doc = Jsoup.parse(new ByteArrayInputStream(page.getBody()), null, page.getUrl());
        } catch (IOException e) {
            throw new MenuImportException("The web page could not be read.", e);
        }
        return fromHtml(doc, page.getUrl());
    }

    private static boolean isPdf(byte[] bytes, String contentType, String name) {
        if (bytes.length >= 4 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F') return true;
        return "application/pdf".equals(contentType)
                || name.toLowerCase(Locale.ROOT).replaceAll("[?#].*$", "").endsWith(".pdf");
    }

    private MenuSource fromBytes(byte[] bytes, String contentType, String label) {
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (isPdf(bytes, type, label)) return MenuSource.pdf(bytes, label);
        String lower = label.toLowerCase(Locale.ROOT);
        if (type.startsWith("image/") || lower.matches(".*\\.(jpe?g|png|gif|webp|heic|heif)$")) {
            return image(bytes, type, label);
        }
        if (type.contains("html") || lower.endsWith(".html") || lower.endsWith(".htm")) {
            Document doc = Jsoup.parse(new String(bytes, StandardCharsets.UTF_8));
            return fromHtml(doc, label);
        }
        if (type.startsWith("text/") || lower.endsWith(".txt")) {
            return limitedText(new String(bytes, guessCharset(bytes)), label);
        }
        throw new MenuImportException("Please upload a PDF or a picture (JPG, PNG) of the menu.");
    }

    private static Charset guessCharset(byte[] bytes) {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes));
            return StandardCharsets.UTF_8;
        } catch (java.nio.charset.CharacterCodingException e) {
            return StandardCharsets.ISO_8859_1;
        }
    }

    private static MenuSource limitedText(String text, String label) {
        boolean truncated = text.length() > MAX_TEXT_CHARS;
        MenuSource source = MenuSource.text(truncated ? text.substring(0, MAX_TEXT_CHARS) : text, label);
        source.setTruncated(truncated);
        return source;
    }

    private MenuSource fromHtml(Document doc, String label) {
        Set<String> pdfLinks = new LinkedHashSet<>();
        for (Element link : doc.select("a[href]")) {
            String href = link.absUrl("href");
            if (href.matches("(?i)^https?://.*") && href.toLowerCase(Locale.ROOT).replaceAll("[?#].*$", "").endsWith(".pdf")) {
                pdfLinks.add(href);
            }
            if (pdfLinks.size() >= 8) break;
        }
        doc.select("script, style, noscript, template, svg, iframe, head").remove();
        String title = doc.title();
        String text = toText(doc.body() != null ? doc.body() : doc);
        if (title != null && !title.isBlank()) text = title.trim() + "\n\n" + text;
        MenuSource source = limitedText(text, label);
        source.getPdfLinks().addAll(pdfLinks);
        return source;
    }

    /** Text of a page with line breaks where the layout has them; table cells side by side. */
    static String toText(Element root) {
        StringBuilder out = new StringBuilder();
        NodeTraversor.traverse(new NodeVisitor() {
            @Override
            public void head(Node node, int depth) {
                if (node instanceof TextNode textNode) {
                    String t = textNode.text().replace(' ', ' ');
                    if (!t.isBlank()) out.append(t.replaceAll("\\s+", " "));
                } else if (node instanceof Element el) {
                    String tag = el.normalName();
                    if (tag.equals("br")) out.append('\n');
                    else if (tag.equals("td") || tag.equals("th")) out.append("   ");
                    else if (el.isBlock() || tag.equals("li") || tag.equals("tr")) out.append('\n');
                }
            }

            @Override
            public void tail(Node node, int depth) {
                if (!(node instanceof Element el)) return;
                String tag = el.normalName();
                // Table cells count as blocks in jsoup, but a row ("Margherita | 7,50 €") is one line
                if (tag.equals("td") || tag.equals("th")) return;
                if (el.isBlock() || tag.equals("li")) out.append('\n');
            }
        }, root);
        return out.toString()
                .replaceAll("[ \\t]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    // ── Photos ────────────────────────────────────────────────────────────────

    /**
     * Photos are scaled down and stored as JPEG: phone pictures are often far larger
     * than what helps reading a menu (and than the API accepts).
     */
    private static MenuSource image(byte[] bytes, String contentType, String label) {
        BufferedImage img;
        try {
            img = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            img = null;
        }
        if (img == null) {
            // Formats Java can't decode but the API reads directly
            if ((contentType.equals("image/webp") || contentType.equals("image/gif")) && bytes.length <= 4_500_000) {
                return MenuSource.image(bytes, contentType, label);
            }
            throw new MenuImportException("This picture format can't be read. Please use JPG or PNG "
                    + "(on an iPhone: share the photo as JPG or take a screenshot).");
        }
        int w = img.getWidth();
        int h = img.getHeight();
        double scale = Math.min(1.0, (double) MAX_IMAGE_EDGE / Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * scale));
        int nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, nw, nh);
        g.drawImage(img, 0, 0, nw, nh, null);
        g.dispose();
        // The new JPEG has no EXIF data: turn the pixels the way the phone meant them to be shown
        return MenuSource.image(jpeg(rotate(out, exifOrientation(bytes))), "image/jpeg", label);
    }

    /**
     * EXIF orientation of a JPEG (1 = upright, 3 = upside down, 6 = turned right, 8 = turned left),
     * 1 if there is none. Phones store photos as taken and only set this flag.
     */
    static int exifOrientation(byte[] jpeg) {
        try {
            if (jpeg.length < 4 || (jpeg[0] & 0xff) != 0xFF || (jpeg[1] & 0xff) != 0xD8) return 1;
            int pos = 2;
            while (pos + 4 <= jpeg.length && (jpeg[pos] & 0xff) == 0xFF) {
                int marker = jpeg[pos + 1] & 0xff;
                int length = ((jpeg[pos + 2] & 0xff) << 8) | (jpeg[pos + 3] & 0xff);
                if (marker == 0xDA || length < 2) return 1;            // image data starts: no EXIF
                int start = pos + 4;
                if (marker == 0xE1 && start + 14 <= jpeg.length
                        && new String(jpeg, start, 4, StandardCharsets.US_ASCII).equals("Exif")) {
                    int tiff = start + 6;
                    boolean little = jpeg[tiff] == 'I';
                    int ifd = tiff + read(jpeg, tiff + 4, 4, little);
                    int entries = read(jpeg, ifd, 2, little);
                    for (int i = 0; i < entries; i++) {
                        int entry = ifd + 2 + i * 12;
                        if (entry + 12 > jpeg.length) break;
                        if (read(jpeg, entry, 2, little) == 0x0112) return read(jpeg, entry + 8, 2, little);
                    }
                    return 1;
                }
                pos = start + length - 2;
            }
        } catch (RuntimeException ignored) {
            // Broken EXIF data: leave the picture as it is
        }
        return 1;
    }

    private static int read(byte[] b, int offset, int bytes, boolean littleEndian) {
        int value = 0;
        for (int i = 0; i < bytes; i++) {
            int v = b[offset + (littleEndian ? bytes - 1 - i : i)] & 0xff;
            value = (value << 8) | v;
        }
        return value;
    }

    private static BufferedImage rotate(BufferedImage img, int orientation) {
        int quarterTurns = orientation == 6 ? 1 : orientation == 3 ? 2 : orientation == 8 ? 3 : 0;
        if (quarterTurns == 0) return img;
        int w = img.getWidth();
        int h = img.getHeight();
        boolean swap = quarterTurns % 2 == 1;
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.translate(out.getWidth() / 2.0, out.getHeight() / 2.0);
        g.rotate(Math.PI / 2 * quarterTurns);
        g.translate(-w / 2.0, -h / 2.0);
        g.drawImage(img, 0, 0, null);
        g.dispose();
        return out;
    }

    private static byte[] jpeg(BufferedImage img) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             ImageOutputStream ios = ImageIO.createImageOutputStream(bytes)) {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.9f);
            writer.setOutput(ios);
            writer.write(null, new IIOImage(img, null, null), param);
            writer.dispose();
            ios.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new MenuImportException("The picture could not be prepared.", e);
        }
    }

    // ── PDF text ──────────────────────────────────────────────────────────────

    /** Text layer of a PDF, in reading order; empty for scanned PDFs without one. */
    public static String pdfText(byte[] bytes) {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(pdf);
        } catch (IOException e) {
            throw new MenuImportException("The PDF could not be opened. Is it damaged or password protected?", e);
        }
    }
}
