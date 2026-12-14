package com.nameapp.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * Competition ranking ("1224"): equal values share a place, and the next place skips as
 * many as shared the one before (two people on 1, then 3). Used by the hidden
 * leaderboard and by Wrapped's hall of fame.
 */
final class Ranking {

    private Ranking() {}

    /** One ranked item: its place (from 1) and the value it was ranked by. */
    static final class Placed<T> {
        private final int rank;
        private final T item;
        private final BigDecimal value;

        Placed(int rank, T item, BigDecimal value) {
            this.rank = rank;
            this.item = item;
            this.value = value;
        }

        int rank() { return rank; }
        T item() { return item; }
        BigDecimal value() { return value; }
    }

    /**
     * Ranks the items by value, highest first (or lowest first with ascending). Items
     * with the same value share a place and are listed in tieOrder.
     */
    static <T> List<Placed<T>> rank(Collection<T> items, Function<T, BigDecimal> value,
                                   Comparator<T> tieOrder, boolean ascending) {
        Comparator<BigDecimal> byValue = ascending ? Comparator.naturalOrder() : Comparator.reverseOrder();
        List<T> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparing((T t) -> valueOf(value, t), byValue).thenComparing(tieOrder));

        List<Placed<T>> placed = new ArrayList<>();
        BigDecimal previous = null;
        int rank = 0;
        for (int i = 0; i < sorted.size(); i++) {
            T item = sorted.get(i);
            BigDecimal v = valueOf(value, item);
            if (previous == null || v.compareTo(previous) != 0) rank = i + 1;
            placed.add(new Placed<>(rank, item, v));
            previous = v;
        }
        return placed;
    }

    private static <T> BigDecimal valueOf(Function<T, BigDecimal> value, T item) {
        BigDecimal v = value.apply(item);
        return v != null ? v : BigDecimal.ZERO;
    }
}
