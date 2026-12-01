package com.nameapp.service.menuimport;

import com.nameapp.service.menuimport.ScannedMenu.ScannedItem;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.List;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

class MenuTextParserTest {

    private final MenuTextParser parser = new MenuTextParser();

    private static ScannedItem find(ScannedMenu menu, String name) {
        return menu.items.stream().filter(i -> i.name.equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name + " not found in " + names(menu)));
    }

    private static List<String> names(ScannedMenu menu) {
        return menu.items.stream().map(i -> i.name + " = " + i.price + " " + i.days).toList();
    }

    @Test
    void readsLinesWithTrailingPrices() {
        ScannedMenu menu = parser.parse("""
                Pizzeria Da Mario
                Öffnungszeiten: Montag - Freitag 11:00 - 22:00 Uhr
                Pizza
                1. Pizza Margherita ........ 7,50 €
                Tomatensauce, Mozzarella, Basilikum
                2. Pizza Salami 8,50
                Getränke
                Cola 0,33 l 2,50
                Wasser 0,5 l € 2,00
                Tel. 0561 123456
                """);
        assertEquals(4, menu.items.size(), names(menu).toString());
        ScannedItem margherita = find(menu, "1. Pizza Margherita");
        assertEquals("7.50", margherita.price);
        assertEquals("Tomatensauce, Mozzarella, Basilikum", margherita.description);
        assertEquals("8.50", find(menu, "2. Pizza Salami").price);
        assertEquals("2.50", find(menu, "Cola 0,33 l").price);
        assertEquals("2.00", find(menu, "Wasser 0,5 l").price);
        menu.items.forEach(i -> assertTrue(i.days.isEmpty(), i.name));
    }

    @Test
    void readsNameAndPriceOnSeparateLines() {
        ScannedMenu menu = parser.parse("""
                Spaghetti Bolognese
                9,90 €
                Lasagne
                mit Hackfleisch und Béchamel
                10,50
                """);
        assertEquals(2, menu.items.size(), names(menu).toString());
        assertEquals("9.90", find(menu, "Spaghetti Bolognese").price);
        ScannedItem lasagne = find(menu, "Lasagne");
        assertEquals("10.50", lasagne.price);
        assertEquals("mit Hackfleisch und Béchamel", lasagne.description);
    }

    @Test
    void readsWeeklyLunchMenuWithDays() {
        ScannedMenu menu = parser.parse("""
                Mittagstisch KW 49
                Montag, 30.11.
                Schnitzel mit Pommes 8,90
                Burger Classic 9,50
                Dienstag:
                Pizza Margherita 7,50
                Pizza Tonno 8,50
                Mo - Fr: Tagessuppe 4,50
                Getränke
                Cola 2,50
                """);
        assertEquals(List.of(MONDAY), find(menu, "Schnitzel mit Pommes").days);
        assertEquals(List.of(MONDAY), find(menu, "Burger Classic").days);
        assertEquals(List.of(TUESDAY), find(menu, "Pizza Margherita").days);
        assertEquals(List.of(TUESDAY), find(menu, "Pizza Tonno").days);
        assertEquals(List.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY), find(menu, "Tagessuppe").days);
        assertTrue(find(menu, "Cola").days.isEmpty());
    }

    @Test
    void singleDayHeadingIsNoWeeklyMenu() {
        ScannedMenu menu = parser.parse("""
                Sonntag:
                Brunch Buffet 19,90
                Pizza Margherita 7,50
                """);
        menu.items.forEach(i -> assertTrue(i.days.isEmpty(), i.name));
    }

    @Test
    void severalPricesAreSizes() {
        ScannedMenu menu = parser.parse("Pizza Salami 7,50 9,50 12,00");
        assertEquals(3, menu.items.size(), names(menu).toString());
        assertEquals("Pizza Salami (size 1)", menu.items.get(0).name);
        assertEquals("12.00", menu.items.get(2).price);
    }

    @Test
    void ignoresDatesTimesAndHeadings() {
        ScannedMenu menu = parser.parse("""
                Speisekarte gültig ab 01.12.2026
                Mittagstisch 11.30 - 14.00 Uhr
                Vorspeisen
                """);
        assertTrue(menu.items.isEmpty(), names(menu).toString());
    }

    @Test
    void dayAbbreviationsNeedPunctuation() {
        ScannedMenu menu = parser.parse("""
                So lecker wie bei Mama 8,00
                Do.
                Fischteller 12,50
                Fr.
                Currywurst 6,50
                """);
        assertTrue(find(menu, "So lecker wie bei Mama").days.isEmpty());
        assertEquals(List.of(DayOfWeek.THURSDAY), find(menu, "Fischteller").days);
        assertEquals(List.of(DayOfWeek.FRIDAY), find(menu, "Currywurst").days);
    }
}
