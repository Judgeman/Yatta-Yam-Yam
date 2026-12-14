package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.service.AppUserService;
import com.nameapp.service.LeaderboardExport;
import com.nameapp.service.LeaderboardService;
import com.nameapp.service.LeaderboardService.Filter;
import com.nameapp.service.LeaderboardService.Leaderboard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * The hidden leaderboard (not linked anywhere, listed on /links): who spent the most,
 * ate the most broilers, joined the most orders … in a period, by location,
 * restaurants and dishes. Everything it shows is in the link, so a view can be shared
 * as it is. /leaderboard/export downloads the same view as CSV, JSON or Excel.
 *
 * Parameters (all optional): from, to (yyyy-MM-dd or d.M.yyyy, both days included;
 * default the running year), location (kassel, frankfurt), restaurant and dish
 * (repeatable, by name), group (broiler, fries; repeatable), sort (spent, dishes,
 * orders, average, tip), dir (asc). Figures: LeaderboardService.
 */
@Controller
public class LeaderboardController {

    private final LeaderboardService leaderboardService;
    private final AppUserService userService;

    public LeaderboardController(LeaderboardService leaderboardService, AppUserService userService) {
        this.leaderboardService = leaderboardService;
        this.userService = userService;
    }

    @GetMapping("/leaderboard")
    public String leaderboard(@RequestParam(required = false) String from,
                              @RequestParam(required = false) String to,
                              @RequestParam(required = false) String location,
                              @RequestParam(name = "restaurant", required = false) List<String> restaurants,
                              @RequestParam(name = "dish", required = false) List<String> dishes,
                              @RequestParam(name = "group", required = false) List<String> groups,
                              @RequestParam(required = false) String sort,
                              @RequestParam(required = false) String dir,
                              HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        LocalDate today = leaderboardService.today();
        Filter filter = Filter.parse(from, to, location, restaurants, dishes, groups, sort, dir, today);
        Leaderboard board = leaderboardService.build(filter, user.get().getId());

        model.addAttribute("user", user.get());
        model.addAttribute("board", board);
        model.addAttribute("filter", filter);
        model.addAttribute("metrics", LeaderboardService.Metric.values());
        model.addAttribute("locations", FoodOrder.Location.values());
        model.addAttribute("presets", presets(filter, today, leaderboardService.firstOrderEver()));
        model.addAttribute("exportData", LeaderboardExport.Data.values());
        // The link to exactly this view, also put in the address bar by the page
        model.addAttribute("shareUrl", baseUrl() + "/leaderboard?" + filter.getQuery());
        // The UI is English: month names in dates, too
        model.addAttribute("en", Locale.ENGLISH);
        return "leaderboard";
    }

    /** The same view as a file: format csv, json or xlsx; data leaderboard, orders or dishes (csv, json). */
    @GetMapping("/leaderboard/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String format,
                                         @RequestParam(required = false) String data,
                                         @RequestParam(required = false) String from,
                                         @RequestParam(required = false) String to,
                                         @RequestParam(required = false) String location,
                                         @RequestParam(name = "restaurant", required = false) List<String> restaurants,
                                         @RequestParam(name = "dish", required = false) List<String> dishes,
                                         @RequestParam(name = "group", required = false) List<String> groups,
                                         @RequestParam(required = false) String sort,
                                         @RequestParam(required = false) String dir,
                                         HttpServletRequest request) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();

        LocalDate today = leaderboardService.today();
        Filter filter = Filter.parse(from, to, location, restaurants, dishes, groups, sort, dir, today);
        Leaderboard board = leaderboardService.build(filter, user.get().getId());
        String link = baseUrl() + "/leaderboard?" + filter.getQuery();
        LocalDateTime now = leaderboardService.now();
        LeaderboardExport.Data what = LeaderboardExport.Data.fromKey(data);

        byte[] body;
        MediaType type;
        String fileName;
        String f = format == null ? "csv" : format.trim().toLowerCase(Locale.ROOT);
        switch (f) {
            case "xlsx":
                body = LeaderboardExport.xlsx(board, link, now);
                type = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                fileName = LeaderboardExport.fileName(filter, null, "xlsx");
                break;
            case "json":
                body = LeaderboardExport.json(board, what, link, now);
                type = new MediaType("application", "json", StandardCharsets.UTF_8);
                fileName = LeaderboardExport.fileName(filter, what, "json");
                break;
            default:
                body = LeaderboardExport.csv(board, what);
                type = new MediaType("text", "csv", StandardCharsets.UTF_8);
                fileName = LeaderboardExport.fileName(filter, what, "csv");
        }
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .body(body);
    }

    /** Quick periods above the date fields: this year, last year, the last 30 days, all time. */
    private static List<Preset> presets(Filter filter, LocalDate today, LocalDate firstEver) {
        List<Preset> presets = new ArrayList<>();
        int year = today.getYear();
        presets.add(new Preset("This year", LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), filter));
        presets.add(new Preset("Last year", LocalDate.of(year - 1, 1, 1), LocalDate.of(year - 1, 12, 31), filter));
        presets.add(new Preset("Last 30 days", today.minusDays(29), today, filter));
        if (firstEver != null && firstEver.isBefore(LocalDate.of(year - 1, 1, 1))) {
            presets.add(new Preset("All time", firstEver, LocalDate.of(year, 12, 31), filter));
        } else if (firstEver != null) {
            presets.add(new Preset("All time", LocalDate.of(firstEver.getYear(), 1, 1), LocalDate.of(year, 12, 31), filter));
        }
        return presets;
    }

    /** A quick period: its name, its link (the other filters kept) and whether it is the one shown. */
    public static class Preset {
        private final String label;
        private final String query;
        private final boolean active;

        Preset(String label, LocalDate from, LocalDate to, Filter filter) {
            this.label = label;
            this.query = filter.withPeriod(from, to).getQuery();
            this.active = filter.getFrom().equals(from) && filter.getTo().equals(to);
        }

        public String getLabel() { return label; }
        public String getQuery() { return query; }
        public boolean isActive() { return active; }
    }

    /** "https://host:port" (with the context path) of this request, for links in shares and files. */
    private static String baseUrl() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
    }

    // ── Helpers (same as in the other controllers) ────────────────────────────

    private String redirectToHome(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String query = request.getQueryString();
        request.getSession().setAttribute("redirectAfterLogin",
                query != null ? uri + "?" + query : uri);
        return "redirect:/";
    }

    private Optional<AppUser> currentUser(HttpServletRequest request) {
        if (request.getCookies() == null) return Optional.empty();
        return Arrays.stream(request.getCookies())
                .filter(c -> "nameapp_user".equals(c.getName()))
                .map(c -> {
                    try {
                        String name = URLDecoder.decode(c.getValue(), StandardCharsets.UTF_8);
                        return userService.findByName(name).orElse(null);
                    } catch (Exception e) { return null; }
                })
                .filter(Objects::nonNull)
                .findFirst();
    }
}
