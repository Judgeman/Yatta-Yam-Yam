package com.nameapp.service.menuimport;

import java.util.ArrayList;
import java.util.List;

/** What a menu is read from: a PDF, a photo or the text of a web page. */
public class MenuSource {

    public enum Kind { PDF, IMAGE, TEXT }

    private final Kind kind;
    private final byte[] bytes;
    private final String mediaType;
    private final String text;
    private final String label;
    private final List<String> pdfLinks = new ArrayList<>();
    private boolean truncated;

    private MenuSource(Kind kind, byte[] bytes, String mediaType, String text, String label) {
        this.kind = kind;
        this.bytes = bytes;
        this.mediaType = mediaType;
        this.text = text;
        this.label = label;
    }

    public static MenuSource pdf(byte[] bytes, String label) {
        return new MenuSource(Kind.PDF, bytes, "application/pdf", null, label);
    }

    public static MenuSource image(byte[] bytes, String mediaType, String label) {
        return new MenuSource(Kind.IMAGE, bytes, mediaType, null, label);
    }

    public static MenuSource text(String text, String label) {
        return new MenuSource(Kind.TEXT, null, "text/plain", text, label);
    }

    public Kind getKind() { return kind; }
    public byte[] getBytes() { return bytes; }
    public String getMediaType() { return mediaType; }
    public String getText() { return text; }
    /** File name or URL, shown to the user. */
    public String getLabel() { return label; }
    /** Web pages only: links to PDF files on the page (menus are often linked as PDF). */
    public List<String> getPdfLinks() { return pdfLinks; }
    /** Web pages only: the text was too long and only the start is used. */
    public boolean isTruncated() { return truncated; }
    public void setTruncated(boolean truncated) { this.truncated = truncated; }
}
