package com.nameapp.controller;

import com.nameapp.config.WrappedPreview;
import com.nameapp.model.AppUser;
import com.nameapp.service.AppUserService;
import com.nameapp.service.WrappedService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Year-end review. /wrapped lists all years with a review and orders; /wrapped?year=2025
 * plays that year's story. Completed years are offered, the running one from the week
 * before Christmas on (Wrapped 2026 from 18 December 2026, with the orders so far; see
 * WrappedService.isAvailable). The running year before 18 December, a future or an
 * invalid year leads back to the list. /wrapped?preview=on|off switches the test
 * preview for this session (WrappedPreview).
 */
@Controller
public class WrappedController {

    private static final int FIRST_YEAR = 2000;

    private final WrappedService wrappedService;
    private final AppUserService userService;

    public WrappedController(WrappedService wrappedService, AppUserService userService) {
        this.wrappedService = wrappedService;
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

        LocalDate today = WrappedPreview.today(request);
        boolean preview = WrappedPreview.isOn(request);
        model.addAttribute("user", user.get());
        // Preview: the running year is shown as if it were already 18 December
        model.addAttribute("preview", preview);
        // Years from this one on are still running: marked "so far" (see WrappedService.isRunning)
        model.addAttribute("realYear", LocalDate.now().getYear());
        // No hint on the Wrapped pages themselves (see fragments/theme.html)
        model.addAttribute("hideWrappedHint", true);

        if (yearParam == null || yearParam.isBlank()) {
            model.addAttribute("summaries", wrappedService.getYearSummaries(user.get(), today));
            // Shown while there is no year with orders yet: the next year to open, and when
            int nextYear = WrappedService.defaultYear(today) + 1;
            model.addAttribute("nextYear", nextYear);
            model.addAttribute("nextSeasonStart", WrappedService.seasonStart(nextYear));
            model.addAttribute("en", Locale.ENGLISH);
            return "wrapped-years";
        }
        int year;
        try {
            year = Integer.parseInt(yearParam.trim());
        } catch (NumberFormatException e) {
            return "redirect:/wrapped";
        }
        if (year < FIRST_YEAR || !WrappedService.isAvailable(year, today)) {
            return "redirect:/wrapped";
        }

        model.addAttribute("wrapped", wrappedService.build(year, user.get()));
        // The UI is English: weekday and month names in dates, too
        model.addAttribute("en", Locale.ENGLISH);
        return "wrapped";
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
