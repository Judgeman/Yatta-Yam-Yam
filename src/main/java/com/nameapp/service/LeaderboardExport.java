package com.nameapp.service;

import com.nameapp.service.LeaderboardService.Entry;
import com.nameapp.service.LeaderboardService.Filter;
import com.nameapp.service.LeaderboardService.Leaderboard;
import com.nameapp.service.LeaderboardService.Line;
import com.nameapp.service.LeaderboardService.Participation;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Downloads of the hidden leaderboard, with exactly what the page shows (same filters,
 * same order): as CSV, JSON or an Excel workbook (.xlsx).
 *
 * - CSV and JSON hold one table: the leaderboard, the orders behind it (one row per
 *   person and order) or every dish line. JSON adds the filters and the period the data
 *   really covers; CSV is plain RFC 4180 (comma, UTF-8 with BOM, amounts with a decimal
 *   point), its file name names the period and filters.
 * - The workbook has all three tables on their own sheets plus a sheet "Filters".
 *
 * Text that a spreadsheet would read as a formula (=, +, -, @ at the start) gets a
 * leading apostrophe in CSV; the workbook stores text as text anyway.
 */
public final class LeaderboardExport {

    /** What a CSV or JSON file holds. */
    public enum Data {
        LEADERBOARD("leaderboard", "Leaderboard"),
        ORDERS("orders", "Orders"),
        DISHES("dishes", "Dishes");

        private final String key;
        private final String label;

        Data(String key, String label) {
            this.key = key;
            this.label = label;
        }

        public String getKey() { return key; }
        public String getLabel() { return label; }

        public static Data fromKey(String key) {
            if (key != null) {
                for (Data d : values()) {
                    if (d.key.equalsIgnoreCase(key.trim())) return d;
                }
            }
            return LEADERBOARD;
        }
    }

    enum Kind { TEXT, INT, MONEY, DATE, BOOL }

    record Column(String header, String jsonKey, Kind kind, int width) {}

    /** One table of the export: columns and rows of values (String, Number, LocalDate, Boolean or null). */
    record Table(String name, List<Column> columns, List<Object[]> rows) {}

    private LeaderboardExport() {}

    // ── Tables ────────────────────────────────────────────────────────────────

    static Table table(Leaderboard board, Data data) {
        switch (data) {
            case ORDERS: return ordersTable(board);
            case DISHES: return dishesTable(board);
            default: return leaderboardTable(board);
        }
    }

    private static Table leaderboardTable(Leaderboard board) {
        boolean tip = LeaderboardService.Metric.TIP.isAvailable(board.getFilter());
        List<Column> columns = new ArrayList<>(List.of(
                new Column("Rank", "rank", Kind.INT, 7),
                new Column("Name", "name", Kind.TEXT, 22),
                new Column("Money spent (EUR)", "spent", Kind.MONEY, 18),
                new Column("Dishes", "dishes", Kind.INT, 9),
                new Column("Orders joined", "orders", Kind.INT, 14),
                new Column("Average per order (EUR)", "averagePerOrder", Kind.MONEY, 22)));
        if (tip) columns.add(new Column("Tip (EUR)", "tip", Kind.MONEY, 11));
        columns.addAll(List.of(
                new Column("Favourite dish", "favouriteDish", Kind.TEXT, 28),
                new Column("Favourite dish count", "favouriteDishCount", Kind.INT, 20),
                new Column("First order", "firstOrder", Kind.DATE, 12),
                new Column("Last order", "lastOrder", Kind.DATE, 12)));
        List<Object[]> rows = new ArrayList<>();
        for (Entry e : board.getEntries()) {
            List<Object> row = new ArrayList<>(List.of(e.getRank(), e.getName(), e.getSpent(), e.getDishes(),
                    e.getOrders(), e.getAverage()));
            if (tip) row.add(e.getTip());
            row.add(e.getFavouriteDish());
            row.add(e.getFavouriteDish() != null ? e.getFavouriteDishCount() : null);
            row.add(e.getFirstOrder());
            row.add(e.getLastOrder());
            rows.add(row.toArray());
        }
        return new Table("Leaderboard", columns, rows);
    }

    private static Table ordersTable(Leaderboard board) {
        List<Column> columns = List.of(
                new Column("Date", "date", Kind.DATE, 12),
                new Column("Order ID", "orderId", Kind.INT, 9),
                new Column("Restaurant", "restaurant", Kind.TEXT, 24),
                new Column("Order name", "orderName", Kind.TEXT, 18),
                new Column("Location", "location", Kind.TEXT, 11),
                new Column("Type", "type", Kind.TEXT, 11),
                new Column("Person", "person", Kind.TEXT, 18),
                new Column("Dishes", "dishes", Kind.INT, 8),
                new Column("Dishes (EUR)", "food", Kind.MONEY, 13),
                new Column("Tip share (EUR)", "tipShare", Kind.MONEY, 15),
                new Column("Cost share (EUR)", "costShare", Kind.MONEY, 16),
                new Column("Spent (EUR)", "spent", Kind.MONEY, 12));
        List<Object[]> rows = new ArrayList<>();
        for (Participation p : board.getParticipations()) {
            rows.add(new Object[]{p.getDate(), p.getOrderId(), p.getRestaurant(), p.getOrderName(), p.getLocation(),
                    p.isCostSplit() ? "Cost split" : "Items", p.getPerson(), p.getDishes(), p.getFood(), p.getTip(),
                    p.getCostShare(), p.getSpent()});
        }
        return new Table("Orders", columns, rows);
    }

    private static Table dishesTable(Leaderboard board) {
        List<Column> columns = List.of(
                new Column("Date", "date", Kind.DATE, 12),
                new Column("Order ID", "orderId", Kind.INT, 9),
                new Column("Restaurant", "restaurant", Kind.TEXT, 24),
                new Column("Location", "location", Kind.TEXT, 11),
                new Column("Person", "person", Kind.TEXT, 18),
                new Column("Dish", "dish", Kind.TEXT, 28),
                new Column("Options", "options", Kind.TEXT, 22),
                new Column("Quantity", "quantity", Kind.INT, 9),
                new Column("Unit price (EUR)", "unitPrice", Kind.MONEY, 16),
                new Column("Total (EUR)", "total", Kind.MONEY, 12),
                new Column("Broiler", "broiler", Kind.BOOL, 9),
                new Column("Fries", "fries", Kind.BOOL, 8));
        List<Object[]> rows = new ArrayList<>();
        for (Line l : board.getLines()) {
            rows.add(new Object[]{l.getDate(), l.getOrderId(), l.getRestaurant(), l.getLocation(), l.getPerson(),
                    l.getDish(), l.getOptions().isEmpty() ? null : l.getOptions(), l.getQuantity(), l.getUnitPrice(),
                    l.getTotal(), l.isBroiler(), l.isFries()});
        }
        return new Table("Dishes", columns, rows);
    }

    /** The filters and what the data covers, as label → value (sheet "Filters", JSON "filters"). */
    static Map<String, String> about(Leaderboard board, String link, LocalDateTime generatedAt) {
        Map<String, String> about = new LinkedHashMap<>(board.getFilter().describe());
        about.put("First order counted", board.getFirstOrderDate() != null ? board.getFirstOrderDate().toString() : "none");
        about.put("Last order counted", board.getLastOrderDate() != null ? board.getLastOrderDate().toString() : "none");
        if (board.isStartsLater()) {
            about.put("Note", "With these filters the data only starts on " + board.getFirstOrderDate()
                    + ", after the start of the period (" + board.getFilter().getFrom() + ").");
        }
        about.put("Orders", String.valueOf(board.getOrderCount()));
        about.put("People", String.valueOf(board.getPeopleCount()));
        about.put("Counted", "Closed and archived orders only. Without a dish filter: own dishes plus tip share"
                + " or cost share. With a dish filter: only those dishes, without tip.");
        about.put("Generated", generatedAt.truncatedTo(ChronoUnit.SECONDS).toString());
        about.put("Link", link);
        return about;
    }

    // ── File names ────────────────────────────────────────────────────────────

    /**
     * "yatta-yam-yam-leaderboard_2026-01-01_2026-12-31_kassel_broilers_by-dishes.csv":
     * what it is, the period, the location, one restaurant or dish by name (more as a
     * number) and the ranking if it isn't the default.
     */
    public static String fileName(Filter filter, Data data, String extension) {
        StringBuilder name = new StringBuilder("yatta-yam-yam-")
                .append(data == null ? "leaderboard-all" : data.getKey())
                .append('_').append(filter.getFrom()).append('_').append(filter.getTo());
        if (filter.getLocation() != null) name.append('_').append(slug(filter.getLocationName()));
        List<String> restaurants = filter.getRestaurants();
        if (restaurants.size() == 1) name.append('_').append(slug(restaurants.get(0)));
        else if (restaurants.size() > 1) name.append('_').append(restaurants.size()).append("-restaurants");
        List<String> dishes = new ArrayList<>();
        for (DishGroup g : filter.getGroups()) dishes.add(g.getLabel());
        dishes.addAll(filter.getDishes());
        if (dishes.size() == 1) name.append('_').append(slug(dishes.get(0)));
        else if (dishes.size() > 1) name.append('_').append(dishes.size()).append("-dishes");
        if (!filter.isSortedByDefault()) {
            name.append("_by-").append(filter.getSort().getKey());
            if (filter.isAscending()) name.append("-asc");
        }
        return name.append('.').append(extension).toString();
    }

    /** "Rosmarin Grill" → "rosmarin-grill", "Hähnchen ½" → "haehnchen-1-2"; at most 30 characters. */
    static String slug(String text) {
        String s = text.toLowerCase(Locale.ROOT)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replace("½", "1-2")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (s.length() > 30) s = s.substring(0, 30).replaceAll("-+$", "");
        return s.isEmpty() ? "x" : s;
    }

    // ── CSV ───────────────────────────────────────────────────────────────────

    public static byte[] csv(Leaderboard board, Data data) {
        Table table = table(board, data);
        StringBuilder out = new StringBuilder("﻿");
        List<String> header = new ArrayList<>();
        for (Column c : table.columns()) header.add(csvField(c.header()));
        out.append(String.join(",", header)).append("\r\n");
        for (Object[] row : table.rows()) {
            List<String> fields = new ArrayList<>();
            for (int i = 0; i < row.length; i++) fields.add(csvValue(row[i], table.columns().get(i).kind()));
            out.append(String.join(",", fields)).append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String csvValue(Object value, Kind kind) {
        if (value == null) return "";
        switch (kind) {
            case MONEY: return money((BigDecimal) value).toPlainString();
            case BOOL: return Boolean.TRUE.equals(value) ? "yes" : "no";
            case TEXT: return csvField(guardFormula(value.toString()));
            default: return csvField(value.toString());
        }
    }

    private static String csvField(String s) {
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }

    /** "=SUM(…)" → "'=SUM(…)": a spreadsheet opening the CSV shows it instead of running it. */
    static String guardFormula(String s) {
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) return "'" + s;
        return s;
    }

    // ── JSON ──────────────────────────────────────────────────────────────────

    public static byte[] json(Leaderboard board, Data data, String link, LocalDateTime generatedAt) {
        Filter f = board.getFilter();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("from", f.getFrom().toString());
        filters.put("to", f.getTo().toString());
        filters.put("endDateIncluded", true);
        filters.put("location", f.getLocationName());
        filters.put("restaurants", f.getRestaurants());
        List<String> groups = new ArrayList<>();
        for (DishGroup g : f.getGroups()) groups.add(g.getKey());
        filters.put("dishGroups", groups);
        filters.put("dishes", f.getDishes());
        filters.put("rankedBy", f.getSort().getKey());
        filters.put("order", f.isAscending() ? "fewest first" : "most first");

        Map<String, Object> covered = new LinkedHashMap<>();
        covered.put("firstOrder", board.getFirstOrderDate() != null ? board.getFirstOrderDate().toString() : null);
        covered.put("lastOrder", board.getLastOrderDate() != null ? board.getLastOrderDate().toString() : null);
        covered.put("startsAfterPeriodStart", board.isStartsLater());
        covered.put("orders", board.getOrderCount());
        covered.put("people", board.getPeopleCount());
        covered.put("dishes", board.getDishCount());
        covered.put("totalSpent", money(board.getTotalSpent()));

        Table table = table(board, data);
        List<Object> rows = new ArrayList<>();
        for (Object[] row : table.rows()) {
            Map<String, Object> item = new LinkedHashMap<>();
            for (int i = 0; i < row.length; i++) {
                Column c = table.columns().get(i);
                Object v = row[i];
                if (v instanceof LocalDate) v = v.toString();
                else if (v instanceof BigDecimal) v = money((BigDecimal) v);
                item.put(c.jsonKey(), v);
            }
            rows.add(item);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("export", data.getKey());
        root.put("generatedAt", generatedAt.truncatedTo(ChronoUnit.SECONDS).toString());
        root.put("link", link);
        root.put("filters", filters);
        root.put("data", covered);
        root.put("counted", "Closed and archived orders only. Without a dish filter: own dishes plus tip share"
                + " or cost share. With a dish filter: only those dishes, without tip.");
        root.put(data.getKey(), rows);
        StringBuilder out = new StringBuilder();
        writeJson(out, root, 0);
        return out.append('\n').toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void writeJson(StringBuilder out, Object value, int indent) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) { out.append("{}"); return; }
            out.append("{\n");
            Iterator<? extends Map.Entry<?, ?>> it = map.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<?, ?> e = it.next();
                pad(out, indent + 1);
                jsonString(out, String.valueOf(e.getKey()));
                out.append(": ");
                writeJson(out, e.getValue(), indent + 1);
                if (it.hasNext()) out.append(',');
                out.append('\n');
            }
            pad(out, indent);
            out.append('}');
        } else if (value instanceof Collection<?> list) {
            if (list.isEmpty()) { out.append("[]"); return; }
            out.append("[\n");
            Iterator<?> it = list.iterator();
            while (it.hasNext()) {
                pad(out, indent + 1);
                writeJson(out, it.next(), indent + 1);
                if (it.hasNext()) out.append(',');
                out.append('\n');
            }
            pad(out, indent);
            out.append(']');
        } else if (value instanceof BigDecimal d) {
            out.append(d.toPlainString());
        } else if (value instanceof Number || value instanceof Boolean) {
            out.append(value);
        } else {
            jsonString(out, value.toString());
        }
    }

    private static void pad(StringBuilder out, int indent) {
        out.append("  ".repeat(indent));
    }

    private static void jsonString(StringBuilder out, String s) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        out.append('"');
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    // ── Excel (.xlsx) ─────────────────────────────────────────────────────────
    // A minimal SpreadsheetML package written by hand: workbook, styles and one
    // worksheet per table with inline strings, a bold frozen header row, amounts with
    // two decimals and dates as dates.

    private static final int STYLE_HEADER = 1;
    private static final int STYLE_MONEY = 2;
    private static final int STYLE_DATE = 3;
    private static final int STYLE_WRAP = 4;
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);

    public static byte[] xlsx(Leaderboard board, String link, LocalDateTime generatedAt) {
        List<Table> tables = new ArrayList<>();
        tables.add(leaderboardTable(board));
        tables.add(ordersTable(board));
        tables.add(dishesTable(board));
        List<Object[]> aboutRows = new ArrayList<>();
        about(board, link, generatedAt).forEach((k, v) -> aboutRows.add(new Object[]{k, v}));
        tables.add(new Table("Filters", List.of(new Column("Setting", "setting", Kind.TEXT, 22),
                new Column("Value", "value", Kind.TEXT, 90)), aboutRows));

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            put(zip, "[Content_Types].xml", contentTypes(tables.size()));
            put(zip, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                    + "</Relationships>");
            put(zip, "xl/workbook.xml", workbook(tables));
            put(zip, "xl/_rels/workbook.xml.rels", workbookRels(tables.size()));
            put(zip, "xl/styles.xml", STYLES);
            for (int i = 0; i < tables.size(); i++) {
                put(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", sheet(tables.get(i), i == tables.size() - 1));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String contentTypes(int sheets) {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
        for (int i = 1; i <= sheets; i++) {
            s.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        return s.append("</Types>").toString();
    }

    private static String workbook(List<Table> tables) {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
                + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
        for (int i = 0; i < tables.size(); i++) {
            s.append("<sheet name=\"").append(xml(tables.get(i).name())).append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        }
        return s.append("</sheets></workbook>").toString();
    }

    private static String workbookRels(int sheets) {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 1; i <= sheets; i++) {
            s.append("<Relationship Id=\"rId").append(i)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i).append(".xml\"/>");
        }
        s.append("<Relationship Id=\"rId").append(sheets + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        return s.append("</Relationships>").toString();
    }

    // Styles: 0 normal, 1 bold header, 2 amount "#,##0.00", 3 date "yyyy-mm-dd", 4 wrapped text
    private static final String STYLES = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
            + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
            + "<numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"yyyy-mm-dd\"/></numFmts>"
            + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
            + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
            + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>"
            + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE8EAFC\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>"
            + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"5\">"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/>"
            + "<xf numFmtId=\"4\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
            + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"top\"/></xf>"
            + "</cellXfs>"
            + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
            + "</styleSheet>";

    private static String sheet(Table table, boolean wrapText) {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<sheetViews><sheetView workbookViewId=\"0\">"
                + "<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>"
                + "</sheetView></sheetViews><cols>");
        for (int i = 0; i < table.columns().size(); i++) {
            s.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1).append("\" width=\"")
                    .append(table.columns().get(i).width()).append("\" customWidth=\"1\"/>");
        }
        s.append("</cols><sheetData>");
        s.append("<row r=\"1\">");
        for (int i = 0; i < table.columns().size(); i++) {
            textCell(s, ref(i, 1), table.columns().get(i).header(), STYLE_HEADER);
        }
        s.append("</row>");
        int r = 2;
        for (Object[] row : table.rows()) {
            s.append("<row r=\"").append(r).append("\">");
            for (int i = 0; i < row.length; i++) {
                Object v = row[i];
                if (v == null) continue;
                String ref = ref(i, r);
                switch (table.columns().get(i).kind()) {
                    case MONEY:
                        s.append("<c r=\"").append(ref).append("\" s=\"").append(STYLE_MONEY).append("\"><v>")
                                .append(money((BigDecimal) v).toPlainString()).append("</v></c>");
                        break;
                    case INT:
                        s.append("<c r=\"").append(ref).append("\"><v>").append(v).append("</v></c>");
                        break;
                    case DATE:
                        s.append("<c r=\"").append(ref).append("\" s=\"").append(STYLE_DATE).append("\"><v>")
                                .append(ChronoUnit.DAYS.between(EXCEL_EPOCH, (LocalDate) v)).append("</v></c>");
                        break;
                    case BOOL:
                        textCell(s, ref, Boolean.TRUE.equals(v) ? "yes" : "no", 0);
                        break;
                    default:
                        textCell(s, ref, v.toString(), wrapText ? STYLE_WRAP : 0);
                }
            }
            s.append("</row>");
            r++;
        }
        return s.append("</sheetData></worksheet>").toString();
    }

    private static void textCell(StringBuilder s, String ref, String text, int style) {
        s.append("<c r=\"").append(ref).append('"');
        if (style != 0) s.append(" s=\"").append(style).append('"');
        s.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(xml(text)).append("</t></is></c>");
    }

    /** Column index (from 0) and row (from 1) → "A1", "AB12". */
    static String ref(int column, int row) {
        StringBuilder letters = new StringBuilder();
        int c = column + 1;
        while (c > 0) {
            int rem = (c - 1) % 26;
            letters.insert(0, (char) ('A' + rem));
            c = (c - 1) / 26;
        }
        return letters.toString() + row;
    }

    /** Escaped for XML; characters XML 1.0 can't hold are dropped. */
    private static String xml(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': out.append("&amp;"); break;
                case '<': out.append("&lt;"); break;
                case '>': out.append("&gt;"); break;
                case '"': out.append("&quot;"); break;
                default:
                    if (c >= 0x20 || c == '\t' || c == '\n' || c == '\r') out.append(c);
            }
        }
        return out.toString();
    }
}
