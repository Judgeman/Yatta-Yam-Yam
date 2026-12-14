package com.nameapp.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Which dishes count as broilers and fries in Wrapped's hall of fame and on the leaderboard. */
class DishGroupTest {

    private static boolean broiler(String name, String... options) {
        return DishGroup.BROILER.matches(name, List.of(options));
    }

    private static boolean fries(String name, String... options) {
        return DishGroup.FRIES.matches(name, List.of(options));
    }

    @Test
    void halfAndWholeChickensAreBroilers() {
        assertTrue(broiler("Broiler"));
        assertTrue(broiler("Halber Broiler"));
        assertTrue(broiler("1/2 Hähnchen"));
        assertTrue(broiler("½ Hähnchen"));
        assertTrue(broiler("Hähnchen ½"));
        assertTrue(broiler("Halbes Hähnchen"));
        assertTrue(broiler("halbe Haehnchen"));
        assertTrue(broiler("Ganzes Hähnchen"));
        assertTrue(broiler("Hähnchen ganz"));
        assertTrue(broiler("Grillhähnchen"));
        assertTrue(broiler("Brathähnchen mit Pommes"));
        assertTrue(broiler("Hendl"));
        assertTrue(broiler("Half chicken"));
        assertTrue(broiler("Hähnchen"));
    }

    @Test
    void theHalfOrWholeCanBeAnOption() {
        assertTrue(broiler("Hähnchen vom Grill", "halb"));
        assertTrue(broiler("Chicken", "Whole"));
        // An extra on another dish
        assertTrue(broiler("Pommes", "1/2 Hähnchen"));
    }

    @Test
    void otherChickenDishesAreNoBroilers() {
        assertFalse(broiler("Hähnchenschnitzel"));
        assertFalse(broiler("Döner mit Hähnchen"));
        assertFalse(broiler("Chicken Wings"));
        assertFalse(broiler("Salat", "Hähnchen"));
        assertFalse(broiler("Hähnchen-Curry"));
        assertFalse(broiler("Pizza Margherita"));
        assertFalse(broiler(null));
    }

    @Test
    void friesByEveryName() {
        assertTrue(fries("Pommes"));
        assertTrue(fries("Pommes frites"));
        assertTrue(fries("Süßkartoffelpommes"));
        assertTrue(fries("Currywurst mit Pommes"));
        assertTrue(fries("Fritten"));
        assertTrue(fries("Belgian Frites"));
        assertTrue(fries("Curly Fries"));
        assertTrue(fries("Currywurst", "mit Pommes"));
        assertTrue(fries("Pommes statt Reis"));
    }

    @Test
    void withoutFriesIsNoFries() {
        assertFalse(fries("Schnitzel", "Reis statt Pommes"));
        assertFalse(fries("Burger ohne Pommes"));
        assertFalse(fries("Burger", "no fries"));
        assertFalse(fries("Bratkartoffeln"));
        assertFalse(fries("Friesentorte"));
    }

    @Test
    void halfChickenWithFriesIsBoth() {
        assertTrue(broiler("1/2 Hähnchen mit Pommes"));
        assertTrue(fries("1/2 Hähnchen mit Pommes"));
    }

    @Test
    void keysAsInLinks() {
        assertEquals(DishGroup.BROILER, DishGroup.fromKey("broiler").orElseThrow());
        assertEquals(DishGroup.FRIES, DishGroup.fromKey(" FRIES ").orElseThrow());
        assertTrue(DishGroup.fromKey("pizza").isEmpty());
        assertTrue(DishGroup.fromKey(null).isEmpty());
    }
}
