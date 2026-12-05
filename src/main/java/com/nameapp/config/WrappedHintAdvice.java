package com.nameapp.config;

import com.nameapp.service.WrappedService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.LocalDate;

/**
 * From 15 December to 31 January every page gets "wrappedYear", provided that year
 * has orders: in December the running year (orders so far), in January the past one
 * (final figures). fragments/theme.html then adds a small hint at the bottom right of
 * every page with a logged-in user, linking to that year's review. Otherwise the
 * attribute is null and there is no hint; /wrapped itself stays reachable for past
 * years. "wrappedSoFar" tells the hint whether the year is still running, so that a
 * hint shrunk in December shows again in January. In preview mode (see
 * WrappedPreview) it acts as if it were already 15 December.
 */
@ControllerAdvice
public class WrappedHintAdvice {

    private final WrappedService wrappedService;

    public WrappedHintAdvice(WrappedService wrappedService) {
        this.wrappedService = wrappedService;
    }

    @ModelAttribute("wrappedYear")
    public Integer wrappedYear(HttpServletRequest request) {
        LocalDate today = WrappedPreview.today(request);
        if (!WrappedService.isSeason(today)) return null;
        int year = WrappedService.defaultYear(today);
        return wrappedService.hasOrders(year) ? year : null;
    }

    @ModelAttribute("wrappedSoFar")
    public boolean wrappedSoFar(HttpServletRequest request) {
        LocalDate today = WrappedPreview.today(request);
        return WrappedService.isSeason(today)
                && WrappedService.isRunning(WrappedService.defaultYear(today), LocalDate.now());
    }
}
