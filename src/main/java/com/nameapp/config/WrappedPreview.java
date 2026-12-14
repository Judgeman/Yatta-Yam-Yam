package com.nameapp.config;

import com.nameapp.service.WrappedSeasons;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.time.LocalDate;

/**
 * Preview of the year-end review for testing before it opens: /wrapped?preview=on
 * makes the Wrapped rules act, for this browser session only, as if it were already
 * the day the next review opens (WrappedSeasons.previewDate: by default 15 December
 * of the running year, or the day set on /wrapped/setup). That year then shows up on
 * /wrapped and the hint appears on every page. /wrapped?preview=off (or the end of
 * the session) switches it off. Nobody else is affected.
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

    /** The date the Wrapped rules go by: today, in preview the day the next review opens. */
    public static LocalDate today(HttpServletRequest request, WrappedSeasons seasons, LocalDate today) {
        return isOn(request) ? seasons.previewDate(today) : today;
    }
}
