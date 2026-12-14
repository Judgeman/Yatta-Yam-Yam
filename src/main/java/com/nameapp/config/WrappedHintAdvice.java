package com.nameapp.config;

import com.nameapp.service.WrappedSeasonService;
import com.nameapp.service.WrappedSeasons;
import com.nameapp.service.WrappedService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.LocalDate;

/**
 * During a Wrapped season (by default 15 December to 31 January, adjustable per year on
 * /wrapped/setup, see WrappedSeasons) every page gets "wrappedYear", provided that year
 * has orders: in December the running year (orders so far), in January the past one
 * (final figures). fragments/theme.html then adds a small hint at the bottom right of
 * every page with a logged-in user, linking to that year's review. Otherwise the
 * attribute is null and there is no hint; /wrapped itself stays reachable for past
 * years. "wrappedSoFar" tells the hint whether the year is still running, so that a
 * hint shrunk in December shows again in January. In preview mode (see
 * WrappedPreview) it acts as if the next review had already opened.
 */
@ControllerAdvice
public class WrappedHintAdvice {

    /** The year of the hint for this request, worked out once (an Integer[1], so that "none" is kept too). */
    private static final String HINT_YEAR = WrappedHintAdvice.class.getName() + ".hintYear";

    private final WrappedService wrappedService;
    private final WrappedSeasonService seasonService;

    public WrappedHintAdvice(WrappedService wrappedService, WrappedSeasonService seasonService) {
        this.wrappedService = wrappedService;
        this.seasonService = seasonService;
    }

    @ModelAttribute("wrappedYear")
    public Integer wrappedYear(HttpServletRequest request) {
        Integer year = hintYear(request);
        return year != null && wrappedService.hasOrders(year) ? year : null;
    }

    @ModelAttribute("wrappedSoFar")
    public boolean wrappedSoFar(HttpServletRequest request) {
        Integer year = hintYear(request);
        return year != null && WrappedSeasons.isRunning(year, seasonService.today());
    }

    private Integer hintYear(HttpServletRequest request) {
        if (request.getAttribute(HINT_YEAR) instanceof Integer[] cached) return cached[0];
        WrappedSeasons seasons = seasonService.seasons();
        LocalDate today = WrappedPreview.today(request, seasons, seasonService.today());
        Integer year = seasons.hintYear(today);
        request.setAttribute(HINT_YEAR, new Integer[]{year});
        return year;
    }
}
