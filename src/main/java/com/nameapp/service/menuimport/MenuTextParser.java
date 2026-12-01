package com.nameapp.service.menuimport;

import com.nameapp.service.menuimport.ScannedMenu.ScannedItem;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.*;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Simple menu recognition without AI: finds lines that end in a price
 * ("Pizza Margherita ...... 8,50 €"), a name followed by a price on the next line,
 * descriptions below a dish, and weekday headings ("Montag", "Dienstag:") of weekly
 * lunch menus. Works for PDFs with a text layer and for web pages; the result is
 * always reviewed by the user before it is saved.
 */
@Component
public class MenuTextParser {

    // 8,50 · 8.50 € · € 8,50 · EUR 12 · 9,- · 12 € — not dates (01.12.2026), times or sizes (0,33 l)
    private static final Pattern PRICE = Pattern.compile(
            "(?<![\\d.,:/])(?:(?:€|EUR|Euro)\\s*)?"
                    + "(\\d{1,3}(?:[.,]\\d{2}|,[-–])|\\d{1,3}(?=\\s*(?:€|EUR|Euro)))"
                    + "(?:\\s*(?:€|EUR|Euro))?"
                    + "(?![\\d.,]?\\d)(?!\\s*(?:l|ltr|liter|cl|ml|kg|g|cm|stk|st)\\b)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Map<String, DayOfWeek> DAY_WORDS = new LinkedHashMap<>();

    static {
        String[][] words = {
                {"montag", "monday", "mo", "mon"},
                {"dienstag", "tuesday", "di", "tue", "tues"},
                {"mittwoch", "wednesday", "mi", "wed"},
                {"donnerstag", "thursday", "do", "thu", "thur", "thurs"},
                {"freitag", "friday", "fr", "fri"},
                {"samstag", "sonnabend", "saturday", "sa", "sat"},
                {"sonntag", "sunday", "so", "sun"},
        };
        for (int i = 0; i < 7; i++) {
            for (String word : words[i]) DAY_WORDS.put(word, DayOfWeek.of(i + 1));
        }
    }

    private static final String DAY_ALTERNATIVES = String.join("|", DAY_WORDS.keySet().stream()
            .sorted(Comparator.comparingInt(String::length).reversed()).toList());

    // "Montag", "Montag, 01.12.", "Mo.:", "Montag - Freitag", "Mo–Fr", "Montag bis Mittwoch"
    private static final Pattern DAY_HEADING = Pattern.compile(
            "^(" + DAY_ALTERNATIVES + ")\\b\\.?"
                    + "(?:\\s*(?:-|–|—|bis|to)\\s*(" + DAY_ALTERNATIVES + ")\\b\\.?)?"
                    + "(?:\\s*,?\\s*(?:den\\s+)?\\d{1,2}\\.\\s*\\d{1,2}\\.(?:\\s*\\d{2,4})?)?"
                    + "\\s*[:\\-–]?\\s*(.*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // Headings that mean "from here on, every day again"
    private static final Pattern EVERY_DAY_HEADING = Pattern.compile(
            "^(täglich|jeden tag|every ?day|daily|immer|getränke|drinks|beverages|dauerhaft|ständig)\\b.*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // Opening hours ("Montag - Freitag 11:00 - 22:00", "Sonntag Ruhetag") are no weekday headings
    private static final Pattern OPENING_HOURS = Pattern.compile(
            "(\\d{1,2}[:.]\\d{2}\\s*(-|–|bis|to)|\\b(uhr|geschlossen|ruhetag|geöffnet|closed|open|"
                    + "öffnungszeiten|opening)\\b)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final int MAX_NAME_LENGTH = 120;

    public ScannedMenu parse(String text) {
        ScannedMenu menu = new ScannedMenu();
        if (text == null) return menu;

        List<String> lines = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            String line = clean(raw);
            if (!line.isEmpty()) lines.add(line);
        }

        List<DayOfWeek> currentDays = new ArrayList<>();
        Set<DayOfWeek> headingDays = EnumSet.noneOf(DayOfWeek.class);
        String pendingName = null;
        String pendingDescription = null;
        ScannedItem lastItem = null;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.length() > 250) {
                pendingName = null;
                lastItem = null;
                continue;
            }

            // Weekday heading, possibly with a dish on the same line ("Montag: Schnitzel 8,90")
            Matcher day = DAY_HEADING.matcher(line);
            if (day.matches() && isDayHeading(day) && !OPENING_HOURS.matcher(line).find()) {
                currentDays = daysOf(day.group(1), day.group(2));
                headingDays.addAll(currentDays);
                pendingName = null;
                pendingDescription = null;
                lastItem = null;
                String rest = day.group(3).trim();
                if (rest.isEmpty()) continue;
                line = rest;
            } else if (EVERY_DAY_HEADING.matcher(line).matches() && prices(line).isEmpty()) {
                currentDays = new ArrayList<>();
            }

            List<MatchResult> prices = prices(line);
            if (!prices.isEmpty()) {
                String name = nameWithout(line, prices);
                if (name.isEmpty() || !hasLetters(name)) {
                    // Only a price: it belongs to the name on the line before
                    if (pendingName != null) {
                        lastItem = addItems(menu, pendingName, prices, currentDays);
                        if (pendingDescription != null) lastItem.description = pendingDescription;
                        pendingName = null;
                        pendingDescription = null;
                    }
                    continue;
                }
                if (pendingName != null && looksLikeDescription(name)) {
                    // "Pizza Margherita" / "Tomaten, Mozzarella 8,50"
                    lastItem = addItems(menu, pendingName, prices, currentDays);
                    lastItem.description = name;
                    pendingName = null;
                    continue;
                }
                lastItem = addItems(menu, name, prices, currentDays);
                pendingName = null;
                pendingDescription = null;
                continue;
            }

            // A line without a price
            if (pendingName != null && pendingDescription == null && looksLikeDescription(line)
                    && nextHasPrice(lines, i)) {
                // "Pizza Margherita" / "Tomaten, Mozzarella" / "8,50"
                pendingDescription = line;
                continue;
            }
            if (lastItem != null && looksLikeDescription(line)) {
                lastItem.description = lastItem.description.isEmpty() ? line
                        : truncate(lastItem.description + " " + line, 300);
                continue;
            }
            if (hasLetters(line) && line.length() <= MAX_NAME_LENGTH && nextHasPrice(lines, i)) {
                pendingName = line;
                pendingDescription = null;
                lastItem = null;
                continue;
            }
            // A heading or something else: not a dish
            pendingName = null;
            pendingDescription = null;
            lastItem = null;
        }

        // A weekly menu has headings for at least two days; a single one is more
        // likely something else ("Sonntag: Brunch-Buffet" in a regular menu)
        if (headingDays.size() < 2) menu.items.forEach(item -> item.days = new ArrayList<>());
        return menu;
    }

    private static String clean(String raw) {
        return raw.replace('\u00a0', ' ')
                .replaceAll("[.·…_]{3,}", " ")      // dot leaders "Pizza ...... 8,50"
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** Short abbreviations ("Mo", "Do", "So") only count with a dot, colon, date or range after them. */
    private static boolean isDayHeading(Matcher m) {
        String first = m.group(1);
        String rest = m.group(3);
        if (first.length() > 3 || m.group(2) != null) return true;
        String after = m.group(0).substring(first.length());
        return after.isEmpty() || after.startsWith(".") || after.startsWith(":") || after.matches("^\\s*,?\\s*\\d.*")
                || rest.isEmpty();
    }

    private static List<DayOfWeek> daysOf(String from, String to) {
        DayOfWeek start = DAY_WORDS.get(from.toLowerCase(Locale.ROOT));
        if (to == null) return new ArrayList<>(List.of(start));
        DayOfWeek end = DAY_WORDS.get(to.toLowerCase(Locale.ROOT));
        List<DayOfWeek> days = new ArrayList<>();
        DayOfWeek d = start;
        for (int i = 0; i < 7; i++) {
            days.add(d);
            if (d == end) break;
            d = d.plus(1);
        }
        return days.size() == 7 ? new ArrayList<>() : days;
    }

    private static List<MatchResult> prices(String line) {
        List<MatchResult> result = new ArrayList<>();
        Matcher m = PRICE.matcher(line);
        while (m.find()) result.add(m.toMatchResult());
        // A number in the middle of a name ("Menü 2 mit ...") is no price: only trailing prices count
        List<MatchResult> trailing = new ArrayList<>();
        int end = line.length();
        for (int i = result.size() - 1; i >= 0; i--) {
            MatchResult r = result.get(i);
            String between = line.substring(r.end(), end);
            if (!between.matches("[\\s/|€*+]*")) break;
            trailing.add(0, r);
            end = r.start();
        }
        return trailing;
    }

    private static String nameWithout(String line, List<MatchResult> prices) {
        String name = line.substring(0, prices.get(0).start());
        return name.replaceAll("[\\s:\\-–—|/€*]+$", "").replaceAll("(?i)\\s*(ab|nur|je|only)$", "").trim();
    }

    private static boolean hasLetters(String s) {
        return s.chars().filter(Character::isLetter).count() >= 2;
    }

    private static boolean looksLikeDescription(String line) {
        if (line.length() > 200) return false;
        char first = line.charAt(0);
        return Character.isLowerCase(first)
                || line.matches("(?i)^(mit|with|dazu|served|serviert|aus|in|auf|an|und|and)\\b.*")
                || (line.contains(",") && line.length() > 15);
    }

    private boolean nextHasPrice(List<String> lines, int i) {
        if (i + 1 >= lines.size()) return false;
        String next = lines.get(i + 1);
        List<MatchResult> prices = prices(next);
        if (prices.isEmpty()) {
            // Name / description / price on three lines
            return i + 2 < lines.size() && looksLikeDescription(next) && !prices(lines.get(i + 2)).isEmpty()
                    && !hasLetters(nameWithout(lines.get(i + 2), prices(lines.get(i + 2))));
        }
        String rest = nameWithout(next, prices);
        return rest.isEmpty() || !hasLetters(rest) || looksLikeDescription(rest);
    }

    /** One item per price; several prices on a line are sizes or variants. */
    private static ScannedItem addItems(ScannedMenu menu, String name, List<MatchResult> prices,
                                        List<DayOfWeek> days) {
        String base = truncate(name, MAX_NAME_LENGTH);
        ScannedItem first = null;
        for (int i = 0; i < prices.size(); i++) {
            BigDecimal price = MenuPrices.parse(prices.get(i).group(1));
            String itemName = prices.size() > 1 ? base + " (size " + (i + 1) + ")" : base;
            ScannedItem item = new ScannedItem(itemName, "", price != null ? price.toPlainString() : "",
                    new ArrayList<>(days));
            menu.items.add(item);
            if (first == null) first = item;
        }
        return first;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).trim();
    }
}
