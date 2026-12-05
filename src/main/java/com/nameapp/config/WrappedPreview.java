package com.nameapp.config;

import com.nameapp.service.WrappedService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.time.LocalDate;

/**
 * Preview of the year-end review for testing before it opens: /wrapped?preview=on
 * makes the Wrapped rules act, for this browser session only, as if it were already
 * 18 December of the running year (WrappedService.seasonStart). The running year then
 * shows up on /wrapped (with the orders so far) and the hint appears on every page.
 * /wrapped?preview=off (or the end of the session) switches it off. Nobody else is
 * affected.
 */
public final class WrappedPreview {

    private static final String SESSION_ATTRIBUTE = "wrappedPreview";

    private WrappedPreview() {
    }

    public static boolean isOn(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && Boolean.TRUE.equals(session.getAttribute(SESSION_ATTRIBUTE));
    }

    public static void set(HttpServletRequest request, boolean on) {
        if (on) {
            request.getSession().setAttribute(SESSION_ATTRIBUTE, Boolean.TRUE);
        } else {
            HttpSession session = request.getSession(false);
            if (session != null) session.removeAttribute(SESSION_ATTRIBUTE);
        }
    }

    /** The date the Wrapped rules go by: today, in preview at least 18 December of the running year. */
    public static LocalDate today(HttpServletRequest request) {
        LocalDate today = LocalDate.now();
        if (!isOn(request)) return today;
        LocalDate seasonStart = WrappedService.seasonStart(today.getYear());
        return today.isBefore(seasonStart) ? seasonStart : today;
    }
}
