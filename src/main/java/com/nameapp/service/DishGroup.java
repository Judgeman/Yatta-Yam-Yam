package com.nameapp.service;

import com.nameapp.model.ItemOption;
import com.nameapp.model.SelectionItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Dishes that count together whatever the restaurant or list calls them: every broiler
 * (a half or whole grilled chicken) and every portion of fries. Wrapped's hall of fame
 * counts them, and the hidden leaderboard (/leaderboard) offers them as dish filters.
 *
 * Recognised by name, ignoring case, umlauts (Hähnchen = Haehnchen) and "½" (= 1/2), in
 * the dish's name and in the options picked for it, so "Currywurst" with the choice
 * "mit Pommes" counts as fries, and "Halbes Hähnchen mit Pommes" as both. Words after
 * "ohne", "statt", "no", "without" or "instead of" don't count ("Reis statt Pommes").
 * A dish is counted with its quantity, a whole chicken as one broiler like a half one.
 */
public enum DishGroup {

    /**
     * "Broiler", "Hendl", "Grillhähnchen", "Brathähnchen", "Grillhuhn"; and Hähnchen,
     * Huhn or chicken with "1/2", "halb…", "ganz…", "half" or "whole" in the name or one
     * of its options ("1/2 Hähnchen", "Hähnchen" with the choice "halb", "Half chicken").
     * A dish called just "Hähnchen" counts too. Not: "Hähnchenschnitzel", "Döner mit
     * Hähnchen", "Chicken Wings".
     */
    BROILER("broiler", "Broilers", "broiler", "broilers", "🍗") {
        @Override
        boolean matchesText(String name, List<String> options) {
            if (hasBroilerWord(name) || options.stream().anyMatch(DishGroup::hasBroilerWord)) return true;
            if (CHICKEN_ALONE.matcher(name).matches()) return true;
            if (CHICKEN.matcher(name).find()) {
                return HALF_OR_WHOLE.matcher(name).find()
                        || options.stream().anyMatch(o -> HALF_OR_WHOLE.matcher(o).find());
            }
            // An extra such as "+ 1/2 Hähnchen" on another dish
            return options.stream().anyMatch(o -> CHICKEN.matcher(o).find() && HALF_OR_WHOLE.matcher(o).find());
        }
    },

    /** "Pommes" (also in "Süßkartoffelpommes", "Currywurst mit Pommes"), "Fritten", "Frites", "fries". */
    FRIES("fries", "Fries", "portion of fries", "portions of fries", "🍟") {
        @Override
        boolean matchesText(String name, List<String> options) {
            return FRIES_WORDS.matcher(name).find() || options.stream().anyMatch(o -> FRIES_WORDS.matcher(o).find());
        }
    };

    private static final Pattern BROILER_WORDS =
            Pattern.compile("broiler|hendl|grillhaehnchen|brathaehnchen|grillhuhn|brathuhn|grillhendl");
    private static final Pattern CHICKEN = Pattern.compile("haehnchen|huhn|huehnchen|chicken");
    private static final Pattern CHICKEN_ALONE = Pattern.compile("\\s*(haehnchen|huhn|huehnchen)\\s*");
    private static final Pattern HALF_OR_WHOLE =
            Pattern.compile("(?<![a-z0-9])(1/2|halb[a-z]*|ganz[a-z]*|half|whole)(?![a-z])");
    private static final Pattern FRIES_WORDS = Pattern.compile("pommes|fritten|frites|(?<![a-z])fries(?![a-z])");
    // "ohne Pommes", "statt Pommes", "no fries", "instead of fries": the word after it doesn't count
    private static final Pattern WITHOUT =
            Pattern.compile("(?<![a-z])(ohne|statt|anstatt|anstelle von|no|without|instead of)\\s+[^\\s,;+()]+");

    private final String key;
    private final String label;
    private final String unit;
    private final String units;
    private final String emoji;

    DishGroup(String key, String label, String unit, String units, String emoji) {
        this.key = key;
        this.label = label;
        this.unit = unit;
        this.units = units;
        this.emoji = emoji;
    }

    abstract boolean matchesText(String name, List<String> options);

    /** Whether the dish, with the options picked for it, belongs to this group. */
    public boolean matches(SelectionItem si) {
        if (si == null || si.getItem() == null) return false;
        List<String> options = new ArrayList<>();
        for (ItemOption option : si.getOptions()) {
            if (option.getName() != null && !option.getName().isBlank()) options.add(option.getName());
        }
        return matches(si.getItem().getName(), options);
    }

    /** Whether a dish of this name, with these options picked, belongs to this group. */
    public boolean matches(String name, List<String> options) {
        List<String> normalized = new ArrayList<>();
        for (String option : options) normalized.add(normalize(option));
        return matchesText(normalize(name), normalized);
    }

    private static boolean hasBroilerWord(String text) {
        return BROILER_WORDS.matcher(text).find();
    }

    /** Lower case, umlauts spelled out, "½" as "1/2", single spaces, negated words removed. */
    static String normalize(String text) {
        if (text == null) return "";
        String s = text.toLowerCase(Locale.ROOT)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
                .replace("½", " 1/2 ")
                .replaceAll("\\s+", " ")
                .trim();
        return WITHOUT.matcher(s).replaceAll(" ").trim();
    }

    /** As used in links: "broiler", "fries". */
    public String getKey() { return key; }
    /** "Broilers", "Fries" */
    public String getLabel() { return label; }
    /** "broiler" / "portion of fries", for "12 broilers" */
    public String getUnit() { return unit; }
    public String getUnits() { return units; }
    public String getEmoji() { return emoji; }

    public static Optional<DishGroup> fromKey(String key) {
        if (key == null) return Optional.empty();
        String k = key.trim().toLowerCase(Locale.ROOT);
        for (DishGroup group : values()) {
            if (group.key.equals(k)) return Optional.of(group);
        }
        return Optional.empty();
    }
}
