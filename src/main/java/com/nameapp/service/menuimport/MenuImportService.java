package com.nameapp.service.menuimport;

import com.nameapp.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.*;

/**
 * Creates menu items from a PDF, a photo or a website: with Claude when an API key
 * is configured, otherwise (and as a fallback) with the simple text recognition.
 */
@Service
public class MenuImportService {

    private static final Logger log = LoggerFactory.getLogger(MenuImportService.class);

    private final MenuSourceLoader loader;
    private final ClaudeMenuReader claude;
    private final MenuTextParser textParser;
    private final OrderService orderService;

    public MenuImportService(MenuSourceLoader loader, ClaudeMenuReader claude, MenuTextParser textParser,
                             OrderService orderService) {
        this.loader = loader;
        this.claude = claude;
        this.textParser = textParser;
        this.orderService = orderService;
    }

    /** What a scan found, ready for the review form. */
    public static class ScanResult {
        private final MenuImportForm form = new MenuImportForm();
        private final List<String> warnings = new ArrayList<>();
        private final List<String> pdfLinks = new ArrayList<>();
        private String sourceLabel;
        private String restaurantName;
        private boolean usedAi;

        public MenuImportForm getForm() { return form; }
        public List<String> getWarnings() { return warnings; }
        public List<String> getPdfLinks() { return pdfLinks; }
        public String getSourceLabel() { return sourceLabel; }
        public String getRestaurantName() { return restaurantName; }
        public boolean isUsedAi() { return usedAi; }
        public long getIncludedCount() { return form.getRows().stream().filter(MenuImportForm.Row::isInclude).count(); }
    }

    public boolean isAiEnabled() {
        return claude.isEnabled();
    }

    public ScanResult scanUpload(MultipartFile file, Collection<String> existingNames) {
        return scan(loader.fromUpload(file), existingNames);
    }

    public ScanResult scanUrl(String url, Collection<String> existingNames) {
        if (url == null || url.isBlank()) throw new MenuImportException("Please enter the address of the menu.");
        return scan(loader.fromUrl(url), existingNames);
    }

    private ScanResult scan(MenuSource source, Collection<String> existingNames) {
        ScanResult result = new ScanResult();
        result.sourceLabel = source.getLabel();
        result.pdfLinks.addAll(source.getPdfLinks());
        if (source.isTruncated()) {
            result.warnings.add("The page is very long, only the first "
                    + String.format(Locale.ENGLISH, "%,d", MenuSourceLoader.MAX_TEXT_CHARS)
                    + " characters were read. Items further down may be missing.");
        }

        ScannedMenu menu = null;
        if (claude.isEnabled()) {
            try {
                menu = claude.read(source);
                result.usedAi = true;
            } catch (MenuImportException e) {
                if (source.getKind() == MenuSource.Kind.IMAGE) throw e;
                log.warn("Menu import: AI recognition failed for {}, using text recognition", source.getLabel(), e);
                result.warnings.add(e.getMessage() + " The simple text recognition was used instead.");
            }
        }
        if (menu == null) menu = textParser.parse(textOf(source));

        result.restaurantName = menu.restaurantName != null && !menu.restaurantName.isBlank()
                ? menu.restaurantName.trim() : null;

        Set<String> existing = new HashSet<>();
        existingNames.forEach(n -> existing.add(normalize(n)));
        int withoutPrice = 0;
        int duplicates = 0;
        for (ScannedMenu.ScannedItem item : menu.items) {
            if (item == null || item.name == null || item.name.isBlank()) continue;
            MenuImportForm.Row row = new MenuImportForm.Row();
            row.setName(limit(item.name.trim(), 255));
            BigDecimal price = MenuPrices.parse(item.price);
            row.setPrice(price != null ? price.toPlainString() : "");
            row.setDescription(item.description != null ? limit(item.description.trim(), 500) : "");
            List<DayOfWeek> days = item.days != null ? new ArrayList<>(new TreeSet<>(item.days)) : new ArrayList<>();
            row.setDays(days.size() == 7 ? new ArrayList<>() : days);
            row.setDuplicate(existing.contains(normalize(row.getName())));
            // Ticked unless something needs a look: no price, or already in the list
            row.setInclude(price != null && !row.isDuplicate());
            if (price == null) withoutPrice++;
            if (row.isDuplicate()) duplicates++;
            result.form.getRows().add(row);
        }

        if (result.form.getRows().isEmpty()) {
            result.warnings.add(result.pdfLinks.isEmpty()
                    ? "No dishes with prices were found."
                    : "No dishes with prices were found on the page itself, but it links to PDF files. "
                    + "The menu may be in one of them.");
        }
        if (withoutPrice > 0) {
            result.warnings.add(withoutPrice == 1 ? "1 item has no price and is not ticked."
                    : withoutPrice + " items have no price and are not ticked.");
        }
        if (duplicates > 0) {
            result.warnings.add(duplicates == 1 ? "1 item is already in the list and is not ticked."
                    : duplicates + " items are already in the list and are not ticked.");
        }
        return result;
    }

    private String textOf(MenuSource source) {
        switch (source.getKind()) {
            case PDF: {
                String text = MenuSourceLoader.pdfText(source.getBytes());
                if (text.isBlank()) {
                    throw new MenuImportException(claude.isEnabled()
                            ? "This PDF has no text to read."
                            : "This PDF has no text, it is probably a scan. Reading scanned menus and photos "
                            + "needs the AI recognition, which is not set up on this server.");
                }
                return text;
            }
            case IMAGE:
                throw new MenuImportException("Reading photos needs the AI recognition, which is not set up "
                        + "on this server. Please use a PDF or the restaurant's website instead.");
            default:
                return source.getText();
        }
    }

    /** Adds the ticked rows to the item list; returns how many items were added. */
    public int save(Long itemListId, MenuImportForm form) {
        List<OrderService.NewItem> items = new ArrayList<>();
        for (MenuImportForm.Row row : form.getRows()) {
            if (row == null || !row.isInclude() || row.getName() == null || row.getName().isBlank()) continue;
            BigDecimal price = MenuPrices.parse(row.getPrice());
            if (price == null) continue;
            items.add(new OrderService.NewItem(limit(row.getName().trim(), 255), price,
                    row.getDescription() != null ? limit(row.getDescription(), 500) : null, row.getDays()));
        }
        if (items.isEmpty()) return 0;
        return orderService.addItems(itemListId, items);
    }

    private static String normalize(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String limit(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).trim();
    }
}
