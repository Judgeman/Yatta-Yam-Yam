package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.OrderNote;
import com.nameapp.repository.OrderNoteRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Notes on orders: each user can keep one note per order, either just for
 * themselves (private) or for everyone who opens the order (public).
 */
@Service
@Transactional
public class OrderNoteService {

    private final OrderNoteRepository noteRepo;

    public OrderNoteService(OrderNoteRepository noteRepo) {
        this.noteRepo = noteRepo;
    }

    @Transactional(readOnly = true)
    public Optional<OrderNote> findNote(FoodOrder order, AppUser user) {
        return noteRepo.findByOrderAndUser(order, user);
    }

    /** Notes the viewer may see: their own first, then the public notes of the others */
    @Transactional(readOnly = true)
    public List<OrderNote> getVisibleNotes(FoodOrder order, AppUser viewer) {
        List<OrderNote> notes = noteRepo.findByOrderOrderByIdAsc(order).stream()
                .filter(note -> note.isVisibleTo(viewer))
                .collect(Collectors.toCollection(ArrayList::new));
        notes.sort(Comparator.comparing(note -> !note.isWrittenBy(viewer)));
        return notes;
    }

    /** Number of notes the viewer may see, per order id (orders without any are left out) */
    @Transactional(readOnly = true)
    public Map<Long, Long> countVisibleNotes(Collection<FoodOrder> orders, AppUser viewer) {
        if (orders.isEmpty()) return Map.of();
        return noteRepo.findByOrderIn(orders).stream()
                .filter(note -> note.isVisibleTo(viewer))
                .collect(Collectors.groupingBy(note -> note.getOrder().getId(), Collectors.counting()));
    }

    /** Saves the user's note on the order; an empty text deletes it */
    public void saveNote(FoodOrder order, AppUser user, String text, boolean publicNote) {
        String clean = normalize(text);
        Optional<OrderNote> existing = noteRepo.findByOrderAndUser(order, user);
        if (clean.isEmpty()) {
            existing.ifPresent(noteRepo::delete);
            return;
        }
        OrderNote note = existing.orElseGet(() -> new OrderNote(order, user));
        note.setText(clean);
        note.setPublicNote(publicNote);
        noteRepo.save(note);
    }

    public void deleteNote(FoodOrder order, AppUser user) {
        noteRepo.findByOrderAndUser(order, user).ifPresent(noteRepo::delete);
    }

    // Browsers send line breaks as CRLF, so a text at the textarea's maxlength
    // can arrive longer than that; count them as one character like the browser.
    private static String normalize(String text) {
        if (text == null) return "";
        String clean = text.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (clean.length() > OrderNote.MAX_LENGTH) {
            int end = OrderNote.MAX_LENGTH;
            if (Character.isHighSurrogate(clean.charAt(end - 1))) end--;
            clean = clean.substring(0, end).strip();
        }
        return clean;
    }
}
