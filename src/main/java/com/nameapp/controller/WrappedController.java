package com.nameapp.controller;

import com.nameapp.config.WrappedPreview;
import com.nameapp.model.AppUser;
import com.nameapp.service.AppUserService;
import com.nameapp.service.WrappedSeasonService;
import com.nameapp.service.WrappedSeasons;
import com.nameapp.service.WrappedSeasons.Season;
import com.nameapp.service.WrappedService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Year-end review. /wrapped lists all years with a review and orders; /wrapped?year=2025
 * plays that year's story. Completed years are offered, the running one from mid-December
 * on (Wrapped 2026 by default from 15 December 2026, with the orders so far; see
 * WrappedSeasons). A year whose review hasn't opened yet, a future or an invalid year
 * leads back to the list. /wrapped?preview=on|off switches the test preview for this
 * session (WrappedPreview).
 *
 * The hidden page /wrapped/setup sets per year when its review opens and until when
 * the hint shows on every page (instead of 15 December to 31 January).
 */
@Controller
public class WrappedController {

    private static final int FIRST_YEAR = 2000;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);

    private final WrappedService wrappedService;
    private final WrappedSeasonService seasonService;
    private final AppUserService userService;

    public WrappedController(WrappedService wrappedService, WrappedSeasonService seasonService,
                             AppUserService userService) {
        this.wrappedService = wrappedService;
        this.seasonService = seasonService;
        this.userService = userService;
    }

    @GetMapping("/wrapped")
    public String wrapped(@RequestParam(name = "year", required = false) String yearParam,
                          @RequestParam(name = "preview", required = false) String previewParam,
                          HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        if (previewParam != null) {
            WrappedPreview.set(request, "on".equalsIgnoreCase(previewParam.trim()));
            return "redirect:/wrapped";
        }

        WrappedSeasons seasons = seasonService.seasons();
        LocalDate realToday = seasonService.today();
        LocalDate today = WrappedPreview.today(request, seasons, realToday);
        boolean preview = WrappedPreview.isOn(request);
        model.addAttribute("user", user.get());
        // Preview: as if the next review had already opened (WrappedSeasons.previewDate)
        model.addAttribute("preview", preview);
        // The day the preview acts as if it were; null once the real day is the same
        model.addAttribute("previewDate", preview && !today.equals(realToday) ? today : null);
        // Years from this one on are still running: marked "so far" (see WrappedSeasons.isRunning)
        model.addAttribute("realYear", realToday.getYear());
        // No hint on the Wrapped pages themselves (see fragments/theme.html)
        model.addAttribute("hideWrappedHint", true);

        if (yearParam == null || yearParam.isBlank()) {
            model.addAttribute("summaries", wrappedService.getYearSummaries(user.get(), seasons, today));
            // Shown while there is no year with orders yet: the next year to open, and when
            Season next = seasons.next(today);
            model.addAttribute("nextYear", next.year());
            model.addAttribute("nextSeasonStart", next.start());
            model.addAttribute("en", Locale.ENGLISH);
            return "wrapped-years";
        }
        int year;
        try {
            year = Integer.parseInt(yearParam.trim());
        } catch (NumberFormatException e) {
            return "redirect:/wrapped";
        }
        if (year < FIRST_YEAR || !seasons.isAvailable(year, today)) {
            return "redirect:/wrapped";
        }

        model.addAttribute("wrapped", wrappedService.build(year, user.get()));
        // The UI is English: weekday and month names in dates, too
        model.addAttribute("en", Locale.ENGLISH);
        return "wrapped";
    }

    // ── Setup: when each year's review opens (hidden page, listed on /links) ──

    /** One year on the setup page, with a sentence on where it stands today. */
    public record SetupYear(Season season, String status, boolean open, boolean hintShowing,
                            LocalDate earliestStart, LocalDate latestStart, LocalDate latestEnd) {
    }

    @GetMapping("/wrapped/setup")
    public String setup(HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return redirectToHome(request);

        WrappedSeasons seasons = seasonService.seasons();
        LocalDate today = seasonService.today();
        // Last year's while its season lasts, this year's and next year's
        List<SetupYear> years = new ArrayList<>();
        for (int year = today.getYear() - 1; year <= today.getYear() + 1; year++) {
            Season season = seasons.season(year);
            if (season.isOver(today) && year < today.getYear()) continue;
            years.add(new SetupYear(season, status(season, today), season.hasOpened(today), season.contains(today),
                    WrappedSeasons.earliestStart(year), WrappedSeasons.latestStart(year),
                    WrappedSeasons.latestEnd(year)));
        }
        model.addAttribute("user", user.get());
        model.addAttribute("years", years);
        model.addAttribute("today", today);
        model.addAttribute("en", Locale.ENGLISH);
        return "wrapped-setup";
    }

    @PostMapping("/wrapped/setup")
    public String saveSetup(@RequestParam int year,
                            @RequestParam(required = false) String start,
                            @RequestParam(required = false) String end,
                            HttpServletRequest request, RedirectAttributes redirect) {
        if (currentUser(request).isEmpty()) return "redirect:/";
        try {
            seasonService.save(year, parseDay(start), parseDay(end));
            Season season = seasonService.seasons().season(year);
            redirect.addFlashAttribute("message", "Saved. " + status(season, seasonService.today()));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/wrapped/setup";
    }

    @PostMapping("/wrapped/setup/reset")
    public String resetSetup(@RequestParam int year, HttpServletRequest request, RedirectAttributes redirect) {
        if (currentUser(request).isEmpty()) return "redirect:/";
        seasonService.reset(year);
        Season season = seasonService.seasons().season(year);
        redirect.addFlashAttribute("message", "Back to the usual dates. " + status(season, seasonService.today()));
        return "redirect:/wrapped/setup";
    }

    /** E.g. "Wrapped 2026 opens in 7 days, on Monday, 21 December 2026. …" */
    static String status(Season season, LocalDate today) {
        String name = "Wrapped " + season.year();
        String start = DAY.format(season.start());
        String end = DAY.format(season.end());
        if (!season.hasOpened(today)) {
            long days = ChronoUnit.DAYS.between(today, season.start());
            String when = days == 1 ? "tomorrow" : "in " + days + " days";
            return name + " opens " + when + ", on " + start + ". The hint shows until " + end + ".";
        }
        if (!season.isOver(today)) {
            return name + " has been open since " + start + ". The hint shows until " + end + ".";
        }
        return name + " has been open since " + start + ". The hint showed until " + end + ".";
    }

    /** A day from a date field (yyyy-MM-dd), null if empty. */
    private static LocalDate parseDay(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("\"" + value.trim() + "\" is not a day.");
        }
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
