package com.nameapp.service;

import com.jayway.jsonpath.JsonPath;
import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.Restaurant;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.*;
import com.nameapp.service.LeaderboardExport.Data;
import com.nameapp.service.LeaderboardService.Filter;
import com.nameapp.service.LeaderboardService.Leaderboard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Downloads of the leaderboard: CSV, JSON and the Excel workbook. */
class LeaderboardExportTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 19, 30, 5);
    private static final String LINK = "http://localhost:38443/leaderboard?from=2026-01-01&to=2026-12-31";

    private final List<FoodOrder> orders = new ArrayList<>();
    private LeaderboardService service;
    private long nextId = 1;

    @BeforeEach
    void setUp() {
        FoodOrderRepository orderRepo = mock(FoodOrderRepository.class);
        when(orderRepo.findByOrderDateBetweenAndStatusInOrderByOrderDateAscIdAsc(any(), any(), any())).thenReturn(orders);
        UserOrderSelectionRepository selectionRepo = mock(UserOrderSelectionRepository.class);
        when(selectionRepo.findByOrder(any())).thenAnswer(inv -> ((FoodOrder) inv.getArgument(0)).getSelections());
        OrderService orderService = new OrderService(orderRepo, mock(ItemListRepository.class),
                mock(ItemRepository.class), selectionRepo,
                mock(SelectionItemRepository.class), mock(PaymentEventRepository.class));
        service = new LeaderboardService(orderRepo, orderService, Clock.systemUTC());

        AppUser paula = user(1L, "Paula");
        AppUser sneaky = user(2L, "=HYPERLINK(\"x\")");
        FoodOrder grill = new FoodOrder();
        grill.setId(nextId++);
        grill.setOrderDate(LocalDate.of(2026, 3, 6));
        grill.setRestaurant(new Restaurant("Rosmarin Grill, Kassel", FoodOrder.Location.KASSEL));
        grill.setLocation(FoodOrder.Location.KASSEL);
        grill.setCreator(paula);
        grill.setStatus(FoodOrder.OrderStatus.CLOSED);
        grill.setTipAmount(new BigDecimal("1.00"));
        eats(grill, paula, "1/2 Hähnchen", "6.50", 2);
        eats(grill, sneaky, "Pommes \"groß\"", "3.20", 1);
        orders.add(grill);
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser(name);
        user.setId(id);
        return user;
    }

    private static void eats(FoodOrder order, AppUser user, String dish, String price, int quantity) {
        UserOrderSelection sel = new UserOrderSelection();
        sel.setOrder(order);
        sel.setUser(user);
        Item item = new Item();
        item.setName(dish);
        item.setPrice(new BigDecimal(price));
        SelectionItem si = new SelectionItem();
        si.setItem(item);
        si.setQuantity(quantity);
        si.setSelection(sel);
        sel.getItems().add(si);
        order.getSelections().add(sel);
    }

    private Leaderboard board() {
        return service.build(Filter.defaults(TODAY), 1L);
    }

    @Test
    void csvIsPlainRfc4180WithFormulasDefused() {
        String csv = new String(LeaderboardExport.csv(board(), Data.LEADERBOARD), StandardCharsets.UTF_8);

        assertTrue(csv.startsWith("﻿Rank,Name,Money spent (EUR),Dishes,Orders joined,Average per order (EUR),Tip (EUR),"));
        String[] lines = csv.split("\r\n");
        assertEquals(3, lines.length);
        assertEquals("1,Paula,13.50,2,1,13.50,0.50,1/2 Hähnchen,2,2026-03-06,2026-03-06", lines[1]);
        // A name that looks like a formula stays text; quotes are doubled
        assertTrue(lines[2].startsWith("2,\"'=HYPERLINK(\"\"x\"\")\",3.70,1,1,3.70,0.50,\"Pommes \"\"groß\"\"\",1,"),
                lines[2]);
    }

    @Test
    void csvOfTheOrdersAndDishesBehindIt() {
        String orders = new String(LeaderboardExport.csv(board(), Data.ORDERS), StandardCharsets.UTF_8);
        assertTrue(orders.contains("2026-03-06,1,\"Rosmarin Grill, Kassel\",,Kassel,Items,Paula,2,13.00,0.50,0.00,13.50"),
                orders);

        String dishes = new String(LeaderboardExport.csv(board(), Data.DISHES), StandardCharsets.UTF_8);
        assertTrue(dishes.contains("2026-03-06,1,\"Rosmarin Grill, Kassel\",Kassel,Paula,1/2 Hähnchen,,2,6.50,13.00,yes,no"),
                dishes);
    }

    @Test
    void jsonHasTheFiltersTheDataAndTheRows() {
        String json = new String(LeaderboardExport.json(board(), Data.LEADERBOARD, LINK, NOW), StandardCharsets.UTF_8);

        assertEquals("leaderboard", JsonPath.read(json, "$.export"));
        assertEquals("2026-12-14T19:30:05", JsonPath.read(json, "$.generatedAt"));
        assertEquals(LINK, JsonPath.read(json, "$.link"));
        assertEquals("2026-01-01", JsonPath.read(json, "$.filters.from"));
        assertEquals("2026-12-31", JsonPath.read(json, "$.filters.to"));
        assertEquals(Boolean.TRUE, JsonPath.read(json, "$.filters.endDateIncluded"));
        assertEquals("2026-03-06", JsonPath.read(json, "$.data.firstOrder"));
        assertEquals(Boolean.TRUE, JsonPath.read(json, "$.data.startsAfterPeriodStart"));
        assertEquals("Paula", JsonPath.read(json, "$.leaderboard[0].name"));
        assertEquals(13.5, ((Number) JsonPath.read(json, "$.leaderboard[0].spent")).doubleValue());
        assertEquals("=HYPERLINK(\"x\")", JsonPath.read(json, "$.leaderboard[1].name"));
        assertEquals("Pommes \"groß\"", JsonPath.read(json, "$.leaderboard[1].favouriteDish"));

        String dishes = new String(LeaderboardExport.json(board(), Data.DISHES, LINK, NOW), StandardCharsets.UTF_8);
        assertEquals(Boolean.TRUE, JsonPath.read(dishes, "$.dishes[0].broiler"));
        assertEquals(Boolean.TRUE, JsonPath.read(dishes, "$.dishes[1].fries"));
    }

    @Test
    void theWorkbookHasFourWellFormedSheets() throws Exception {
        byte[] xlsx = LeaderboardExport.xlsx(board(), LINK, NOW);

        Map<String, String> parts = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                parts.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertTrue(parts.keySet().containsAll(List.of("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels", "xl/styles.xml", "xl/worksheets/sheet1.xml",
                "xl/worksheets/sheet4.xml")));
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        for (Map.Entry<String, String> part : parts.entrySet()) {
            Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(part.getValue().getBytes(StandardCharsets.UTF_8)));
            assertNotNull(doc.getDocumentElement(), part.getKey());
        }
        String workbook = parts.get("xl/workbook.xml");
        for (String sheet : List.of("Leaderboard", "Orders", "Dishes", "Filters")) {
            assertTrue(workbook.contains("name=\"" + sheet + "\""), sheet);
        }
        String leaderboard = parts.get("xl/worksheets/sheet1.xml");
        assertTrue(leaderboard.contains("<t xml:space=\"preserve\">Paula</t>"));
        assertTrue(leaderboard.contains("<v>13.50</v>"));
        // 6 March 2026 as an Excel date
        assertTrue(leaderboard.contains("<v>46087</v>"));
        assertTrue(leaderboard.contains("=HYPERLINK(&quot;x&quot;)"));
        String filters = parts.get("xl/worksheets/sheet4.xml");
        assertTrue(filters.contains("2026-01-01 to 2026-12-31 (both days included)"));
        assertTrue(filters.contains("With these filters the data only starts on 2026-03-06"));
    }

    @Test
    void fileNamesSayWhatIsInThem() {
        Filter plain = Filter.defaults(TODAY);
        assertEquals("yatta-yam-yam-leaderboard_2026-01-01_2026-12-31.csv",
                LeaderboardExport.fileName(plain, Data.LEADERBOARD, "csv"));
        assertEquals("yatta-yam-yam-leaderboard-all_2026-01-01_2026-12-31.xlsx",
                LeaderboardExport.fileName(plain, null, "xlsx"));

        Filter filtered = Filter.parse("2026-03-01", "2026-03-31", "kassel", List.of("Rosmarin Grill"),
                List.of("Pommes"), List.of("broiler"), "spent", "asc", TODAY);
        assertEquals("yatta-yam-yam-dishes_2026-03-01_2026-03-31_kassel_rosmarin-grill_2-dishes_by-spent-asc.json",
                LeaderboardExport.fileName(filtered, Data.DISHES, "json"));

        Filter oneDish = Filter.parse(null, null, null, null, List.of("Hähnchen ½"), null, null, null, TODAY);
        assertEquals("yatta-yam-yam-orders_2026-01-01_2026-12-31_haehnchen-1-2.csv",
                LeaderboardExport.fileName(oneDish, Data.ORDERS, "csv"));
    }

    @Test
    void cellReferences() {
        assertEquals("A1", LeaderboardExport.ref(0, 1));
        assertEquals("Z9", LeaderboardExport.ref(25, 9));
        assertEquals("AA2", LeaderboardExport.ref(26, 2));
        assertEquals("AB12", LeaderboardExport.ref(27, 12));
    }
}
