# Yatta-Yam-Yam – Technische Dokumentation

**Version:** 1.17.0  
**Stand:** Dezember 2026

---

## Inhaltsverzeichnis

1. [Projektübersicht](#1-projektübersicht)
2. [Tech-Stack](#2-tech-stack)
3. [Architektur](#3-architektur)
4. [Datenmodell](#4-datenmodell)
5. [Authentifizierung & Session](#5-authentifizierung--session)
6. [Routen-Referenz](#6-routen-referenz)
7. [Bestellablauf](#7-bestellablauf)
8. [Zahlungsabwicklung](#8-zahlungsabwicklung)
9. [Konfiguration](#9-konfiguration)
10. [Lokales Setup](#10-lokales-setup)
11. [Projektstruktur](#11-projektstruktur)
12. [Farbschema (Dark Mode)](#12-farbschema-dark-mode)
13. [Jukebox](#13-jukebox)
14. [Kleine Momente](#14-kleine-momente)

---

## 1. Projektübersicht

Yatta-Yam-Yam ist eine interne Web-App zur kollektiven Essensbestellung. Nutzer wählen Speisen aus vordefinierten Menülisten aus, der Ersteller der Bestellung telefoniert die Sammelliste durch und verwaltet anschließend die Zahlungseingänge.

**Kernfunktionen:**
- Gemeinsames Zugangspasswort für die App, danach namensbasierte Anmeldung ohne persönliches Passwort (Cookie)
- Verwaltung von Bestellungen mit Statuslebenszyklus
- Wiederverwendbare Menülisten mit Sichtbarkeitsschalter (ausgeblendete Listen erscheinen nicht bei neuen Bestellungen) und einer versteckten Seite, auf der sich jede Liste ohne Bestellung bearbeiten lässt
- Tagesabhängige Menüs: Artikel können auf Wochentage beschränkt werden (Montag Schnitzel und Burger, Dienstag Pizza …); eine Bestellung zeigt nur das Angebot ihres Wochentags
- Menü-Import: Speisekarte aus PDF, Foto oder Webseite einlesen, Ergebnis prüfen und in die Menüliste übernehmen (mit Claude, ohne API-Key einfache Texterkennung)
- Original-Speisekarte zur Menüliste hinterlegen (PDFs, Fotos, Links); alle öffnen sie über das Buch-Symbol der Bestellung und können Artikel und Preise gegenprüfen
- Artikelbilder in der Bestellung per Klick groß ansehen (Modal mit Name und Preis, Blättern per Pfeil, Pfeiltaste oder Wischen)
- Standortfilter (Kassel / Frankfurt)
- Trinkgeldverteilung pro Kopf
- Bestellart „Cost split": eine Person kauft alles ein, der Gesamtbetrag wird gleichmäßig auf alle Angemeldeten verteilt
- Erfassung, wer das Geld ausgelegt hat (mit Schnellauswahl per Knopf)
- Zahlungsverfolgung (Bar, PayPal, Wero)
- Restaurants zur Auswahl statt eines eingetippten Orts, direkt im Bestellformular anlegbar, optional mit Adresse und Telefonnummern aus dem Kontaktbuch; eine Bestellung kann zusätzlich einen Namen bekommen („Weihnachtsbestellung“)
- Menülisten gehören zu einem Restaurant: Das Bestellformular bietet nur die Listen des gewählten Restaurants an; eine neue Liste kann als Kopie einer alten beginnen, z. B. für neue Preise, während die alten Bestellungen ihre behalten
- Kontaktbuch (Name, Standort, Adresse, Telefonnummern, Bild) mit Schnellnachschlagen im Telefonbestell-Dialog
- Benutzerstatistiken (Gesamtausgaben, offene Beträge)
- Rotes Badge mit dem offenen Betrag neben dem eigenen Namen in der Menüleiste
- Dark Mode, der der Einstellung des Betriebssystems folgt
- Saisonale Looks mit gelegentlichen Besuchern: Pizza (6.–12. Februar), Ostern (zwei Wochen vor Ostern bis Ostermontag), Knoblauch (19. April und 6. Oktober), Halloween (18.–31. Oktober), Día de los Muertos (1.–7. November), Weihnachten (Montag nach Totensonntag bis 26. Dezember)
- Jahresrückblick „Wrapped“ mit Statistik pro Standort und pro Person und einer Ruhmeshalle (wer am meisten ausgab, die meisten Broiler, die meisten Pommes; insgesamt, in Kassel und in Frankfurt) (`/wrapped`)
- Bestenliste auf einer versteckten Seite (`/leaderboard`): filtern nach Zeitraum, Standort, Restaurants und Gerichten, sortieren nach Ausgaben, Gerichten, Bestellungen, Ø pro Bestellung oder Trinkgeld; Siegertreppchen für die Top 3, Balkendiagramm und Tabelle; teilbar als Link, Export als Excel, CSV und JSON
- Jukebox: Songs, die auf einer versteckten Seite hochgeladen werden, laufen in einem kleinen Player unten rechts, den ein Link (`?music=1,2,3`) auf jeder Seite öffnet; zählt, wie oft jeder Song lief. Die Songs sind in Alben gruppiert, die von Hand angelegt werden; Songs ohne Album stehen unter „Unsorted“ (unsortiert)
- Kleine Momente: „Say thanks“ an Ersteller, wer telefoniert und wer das Geld ausgelegt hat, „The usual?“ (das übliche Gericht mit einem Klick), Meilensteine (1., 10., 25., 50. … Bestellung), ein Jahrestag auf dem Dashboard und eine kleine Feier, wenn alle zurückgezahlt haben; in Wrapped der Mittagspartner und ein Dankeschön an alle, die das Geld ausgelegt haben

---

## 2. Tech-Stack

| Schicht        | Technologie                          |
|----------------|--------------------------------------|
| Backend        | Spring Boot 4.2.0, Spring MVC        |
| Security       | Spring Security 7                    |
| ORM            | Hibernate / Spring Data JPA          |
| Datenbank      | H2 (dateibasiert, persistiert)       |
| Templates      | Thymeleaf 3                          |
| Frontend       | Bootstrap 5.3                        |
| Menü-Import    | Anthropic Java SDK (Claude), Apache PDFBox 3, jsoup |
| Build          | Maven 3 / Java 17                    |

---

## 3. Architektur

Die Anwendung folgt dem klassischen MVC-Muster mit einem einzelnen Deployment-Artefakt (Fat JAR).

```
Browser
  │
  ▼
Spring MVC Controller
  │         │
  │         ▼
  │     Thymeleaf-Template → HTML-Response
  │
  ▼
Service-Layer (Business-Logik)
  │
  ▼
Spring Data JPA Repository
  │
  ▼
H2-Datenbank (Datei: ./data/yatta_yam_yam_db)
```

**Zwei Anmeldestufen, nacheinander:**

| Stufe | Mechanismus | Zweck |
|-------|-------------|-------|
| 1. Zugangspasswort (`/login`) | Spring Security Form-Login mit Remember-Me | Schaltet die App frei – ein gemeinsames Konto `yatta` für alle Nutzer |
| 2. Name (`nameapp_user`) | Eigene Implementierung via `LoginController` | Legt fest, wer man in der App ist (kein persönliches Passwort) |

---

## 4. Datenmodell

### Entitäten und Beziehungen

```
AppUser ─────────────────────────────────────────────────────┐
  │                                                           │
  │ 1:n (creator)          1:n (user)                        │
  ▼                        ▼                                  │
FoodOrder ──── 1:n ──► UserOrderSelection ──── 1:n ──► SelectionItem
  │                                                       │
  │ n:1                                               n:1 │
  ▼                                                       ▼
ItemList ──── 1:n ──────────────────────────────────► Item ──── 1:n ──► ItemOption
  │                                                   │
  ├─── 1:n ──► ItemCategory ◄─────────────────────────┘   (Kategorie, optional: „Mittagsmenü“, „Pizza“)
  └─── 1:n ──► MenuAttachment  (Speisekarte: PDF, Bild oder Link)

SelectionItem ──── n:m ──► ItemOption   (gewählte Option bzw. Extras)

Item ──── n:1 ──► AppUser   (suggestedBy: wer das Gericht beim Bestellen vorgeschlagen hat; null = vom Ersteller der Liste)

FoodOrder ──── 1:n ──► OrderNote ◄── n:1 ──── AppUser   (höchstens eine Notiz pro Nutzer und Bestellung)

FoodOrder ──── 1:n ──► OrderThanks ◄── n:1 ──── AppUser   („Say thanks“: höchstens ein Danke pro Nutzer und Bestellung)

FoodOrder ──── n:1 ──► Restaurant ──── n:1 ──► Contact   (beides optional: ältere Bestellungen haben keins; Adresse und Telefonnummern stehen im Kontakt)

ItemList ──── n:1 ──► Restaurant   (ein Restaurant kann mehrere Listen haben, z. B. eine neue nach einer Preisänderung; Listen von vorher haben keins, bis es zugeordnet wird)

Song ──── n:1 ──► AppUser   (addedBy: wer ihn hochgeladen hat; Songs für die Jukebox)

Song ──── n:1 ──► SongAlbum ──── n:1 ──► AppUser   (Album optional: ohne steht der Song unter „Unsorted“; createdBy: wer das Album angelegt hat)

WrappedSeason   (für sich: wann Wrapped eines Jahres öffnet und bis wann der Hinweis erscheint)
```

### AppUser

| Feld           | Typ        | Beschreibung                          |
|----------------|------------|---------------------------------------|
| `id`           | Long (PK)  | Auto-generierter Primärschlüssel      |
| `name`         | String     | Einzigartiger Benutzername (case-insensitive) |
| `registeredAt` | LocalDate  | Automatisch gesetzt via `@PrePersist`; Start für den [Jahrestag](#jahrestag) |
| `thanksSeenAt` | LocalDateTime | Wann der Nutzer die Danke-Karte auf dem Dashboard zuletzt geschlossen hat; `null` = nie |
| `milestoneCelebrated` | Integer | Höchster schon gefeierter [Meilenstein](#meilensteine) (Anzahl Teilnahmen); `null` = noch keiner |

### FoodOrder

| Feld               | Typ              | Beschreibung                                         |
|--------------------|------------------|------------------------------------------------------|
| `id`               | Long (PK)        |                                                      |
| `restaurant`       | Restaurant (FK)  | Wo bestellt wird. Pflicht für neue Bestellungen; `null` bei Bestellungen aus der Zeit vor den Restaurants |
| `placeName`        | String           | Mit Restaurant: optionaler Name der Bestellung („Weihnachtsbestellung“), angezeigt neben dem Restaurant. Ohne: der damals eingetippte Ort, bleibt erhalten, bis die Bestellung ihr Restaurant bekommt |
| `orderDate`        | LocalDate        |                                                      |
| `creator`          | AppUser (FK)     | Ersteller / Verantwortlicher                         |
| `itemList`         | ItemList (FK)    | Verknüpfte Menüliste (optional)                      |
| `status`           | OrderStatus      | OPEN, ORDERED, CLOSED, ARCHIVED                      |
| `location`         | Location         | KASSEL oder FRANKFURT (optional)                     |
| `tipAmount`        | BigDecimal       | Gesamttrinkgeld (wird gleichmäßig aufgeteilt)        |
| `paypalLink`       | String           | PayPal.me-Link des Erstellers                        |
| `weroLink`         | String           | Wero-Link des Erstellers                             |
| `orderedByContact` | String           | Kontaktname, den der Anrufer beim „Mark as Ordered“ angibt; steht im Hinweis „Order already placed!“, solange die Bestellung ORDERED ist. Reopen leert ihn |
| `caller`           | AppUser (FK)     | Wer telefonisch bestellt hat: der Nutzer, der „Mark as Ordered“ bestätigt hat (Spalte `caller_id`). Steht ab dem Bestellen im Kopf der Bestellseite („Called in by …“) und wird mitbedankt (siehe [Danke sagen](#danke-sagen)). Reopen behält ihn, erneutes „Mark as Ordered“ ersetzt ihn. Bestellungen von davor bekommen ihn einmalig aus `orderedByContact` (siehe *Als bestellt markieren*). `null` bei Kostenaufteilungen und wo der Kontaktname keinem Nutzer gehört |
| `paidByName`       | String           | Name der Person, die das Geld ausgelegt hat (beim Anlegen, Schließen und Bearbeiten angebbar, per Knopf "I'm paying" mit dem eigenen Namen vorbelegbar) |
| `orderType`        | OrderType        | ITEMS (Artikelauswahl aus Menüliste) oder SPLIT (Kostenaufteilung); `null` bei Altbestand = ITEMS |
| `splitTotal`       | BigDecimal       | Nur SPLIT: Gesamtbetrag, der auf alle Teilnehmer aufgeteilt wird. Beim Anlegen optional, zum Schließen Pflicht |

**OrderStatus-Lebenszyklus:**

```
OPEN ──► ORDERED ──► CLOSED ──► ARCHIVED
  ▲           │
  └───────────┘  (Reopen möglich aus ORDERED oder CLOSED)
```

### ItemList

| Feld      | Typ       | Beschreibung                   |
|-----------|-----------|--------------------------------|
| `id`      | Long (PK) |                                |
| `name`    | String    | Bezeichnung der Menüliste      |
| `creator` | AppUser   | Ersteller der Liste            |
| `restaurant` | Restaurant (FK) | Das Restaurant, dessen Speisekarte die Liste ist. Pflicht für neue Listen; `null` bei Listen aus der Zeit, bevor Listen ein Restaurant hatten, bis es jemand auf `/orders/itemlists` zuordnet. Ein Restaurant kann mehrere Listen haben |
| `visible` | boolean   | Ob die Liste beim Anlegen einer neuen Bestellung angeboten wird (Standard `true`); versehentlich erstellte Listen können über die versteckte Menülisten-Seite ausgeblendet werden |
| `items`   | List<Item>| Enthaltene Speisepositionen    |
| `categories` | List<ItemCategory> | Kategorien der Liste (z. B. „Mittagsmenü“, „Pizza“), sortiert nach `position` |
| `attachments` | List<MenuAttachment> | Hinterlegte Original-Speisekarte (Dateien und Links), sortiert nach Reihenfolge des Hinzufügens |

### ItemCategory

Eine Kategorie (Abschnitt) einer Menüliste (Tabelle `item_category`), z. B. „Mittagsmenü“ oder „Pizza“. Die Bestellseite gruppiert die Artikel danach.

| Feld       | Typ       | Beschreibung                               |
|------------|-----------|--------------------------------------------|
| `id`       | Long (PK) |                                            |
| `itemList` | ItemList  | Zugehörige Menüliste                       |
| `name`     | String    | Name, eindeutig innerhalb der Liste (ohne Groß-/Kleinschreibung), max. 100 Zeichen |
| `note`     | String    | Optionaler Hinweis unter der Überschrift, z. B. „Mon–Fri 11:30–14:30 only“ (max. 200 Zeichen) |
| `position` | int       | Reihenfolge auf der Bestellseite (kleinste zuerst) |

### MenuAttachment

Die Original-Speisekarte des Restaurants zu einer Menüliste (Tabelle `menu_attachment`), zu sehen hinter dem Buch-Symbol der Bestellung.

| Feld          | Typ           | Beschreibung                                    |
|---------------|---------------|-------------------------------------------------|
| `id`          | Long (PK)     |                                                 |
| `itemList`    | ItemList      | Zugehörige Menüliste                            |
| `kind`        | Enum          | `FILE` (PDF oder Bild) oder `LINK` (Webseite)   |
| `title`       | String        | Dateiname beim Hochladen bzw. Titel des Links   |
| `url`         | String        | Dateien: `/uploads/menus/<uuid>.<ext>`; Links: die Webadresse (nur http/https) |
| `contentType` | String        | Nur Dateien: `application/pdf`, `image/jpeg`, `image/png`, `image/gif` oder `image/webp` |
| `fileSize`    | long          | Nur Dateien: Größe in Bytes                     |
| `sha256`      | String        | Nur Dateien: Prüfsumme, damit dieselbe Datei nur einmal hinterlegt wird |
| `addedAt`     | LocalDateTime | Zeitpunkt des Hinzufügens                       |
| `addedBy`     | AppUser       | Wer sie hinzugefügt hat                         |

### Item

| Feld       | Typ       | Beschreibung                               |
|------------|-----------|--------------------------------------------|
| `id`       | Long (PK) |                                            |
| `name`     | String    | Bezeichnung des Gerichts                   |
| `price`    | BigDecimal| Grundpreis in Euro; `null` bei Artikeln, bei denen eine Option gewählt werden muss (der Preis kommt dann von der Option) |
| `description` | String | Optionale Beschreibung, z. B. Zutaten (max. 500 Zeichen) |
| `imageUrl` | String    | Bild-URL oder Pfad zu hochgeladenem Bild   |
| `availableDays` | String | Wochentage, an denen der Artikel angeboten wird, z. B. `MONDAY,TUESDAY`; `null` = jeden Tag (auch für alle Artikel von vor 1.14.0). Lesen/Schreiben über `getAvailableDaySet()` / `setAvailableDaySet()`, Hilfsklasse `Weekdays` |
| `itemList` | ItemList  | Zugehörige Menüliste                       |
| `options`  | List<ItemOption> | Extras oder Auswahlmöglichkeiten, sortiert nach `position` |
| `category` | ItemCategory | Kategorie der Liste, unter der der Artikel steht; `null` = keine (auch für alle Artikel von vor der Einführung) |
| `suggestedBy` | AppUser | Wer das Gericht mit „Suggest a dish“ auf die Liste gesetzt hat (siehe *Vorgeschlagene Gerichte*); `null` = eigener Artikel des Listen-Erstellers oder ein von ihm übernommener Vorschlag |

Hilfsmethoden: `isChoiceRequired()` (kein Grundpreis, aber Optionen), `isWithExtras()` (Grundpreis und Optionen), `getBasePrice()` (Grundpreis oder 0), `getStartingPrice()` (Grundpreis bzw. günstigste Option, angezeigt als „from €…“, wenn die Optionen unterschiedlich kosten: `isStartingPriceOnly()`), `isSuggested()` / `isSuggestedBy(user)` (vorgeschlagenes Gericht, von diesem Nutzer vorgeschlagen).

### ItemOption

Etwas, das zu einem Artikel gewählt wird. Was der Preis bedeutet, hängt vom Artikel ab (siehe *Extras und Auswahl* in Abschnitt 7):

| Feld       | Typ        | Beschreibung                                         |
|------------|------------|------------------------------------------------------|
| `id`       | Long (PK)  |                                                      |
| `name`     | String     | Bezeichnung, z. B. „Hähnchen“ (max. 100 Zeichen)     |
| `price`    | BigDecimal | Artikel mit Grundpreis: Aufpreis; ohne Grundpreis: voller Preis |
| `position` | int        | Reihenfolge der Anzeige                              |
| `item`     | Item       | Zugehöriger Artikel                                  |

### UserOrderSelection

Verknüpft einen Nutzer mit einer Bestellung und enthält seine Artikelauswahl sowie den Zahlungsstatus.

| Feld                | Typ            | Beschreibung                                       |
|---------------------|----------------|----------------------------------------------------|
| `id`                | Long (PK)      |                                                    |
| `order`             | FoodOrder      | Zugehörige Bestellung                              |
| `user`              | AppUser        | Teilnehmender Nutzer                               |
| `items`             | List<SelectionItem> | Ausgewählte Artikel                           |
| `paid`              | boolean        | Nutzer hat selbst als bezahlt markiert             |
| `markedPaidByOwner` | boolean        | Ersteller hat Zahlung bestätigt                    |
| `paymentMethod`     | PaymentMethod  | CASH, PAYPAL oder WERO                             |

`getSubtotal()` berechnet die Summe aller Zeilensummen (`SelectionItem.getLineTotal()`).

### Contact

Eintrag im Kontaktbuch (z. B. Restaurant oder Lieferdienst). Ein `Restaurant` kann auf ihn verweisen; Adresse und Telefonnummern des Restaurants sind dann die dieses Eintrags. Wird der Eintrag gelöscht, verliert das Restaurant nur die Verknüpfung.

| Feld           | Typ           | Beschreibung                                        |
|----------------|---------------|-----------------------------------------------------|
| `id`           | Long (PK)     |                                                     |
| `name`         | String        | Name des Kontakts (Pflicht)                         |
| `location`     | Location      | KASSEL oder FRANKFURT (Pflicht, gleiches Enum wie bei `FoodOrder`) |
| `address`      | String        | Adresse (optional)                                  |
| `phoneNumbers` | List<String>  | Beliebig viele Telefonnummern, Reihenfolge bleibt erhalten (Tabelle `contact_phone_number`) |
| `imageUrl`     | String        | Bild-URL oder Pfad zu hochgeladenem Bild (optional) |

### Restaurant

Ein Ort, bei dem bestellt wird (Tabelle `restaurant`). Wird im Bestellformular ausgewählt statt eingetippt, damit dasselbe Restaurant immer denselben Namen hat (z. B. für „Wrapped“).

| Feld       | Typ           | Beschreibung                                        |
|------------|---------------|-----------------------------------------------------|
| `id`       | Long (PK)     |                                                     |
| `name`     | String        | Name (Pflicht, höchstens 100 Zeichen); je Standort eindeutig, ohne Beachtung von Groß-/Kleinschreibung und überzähligen Leerzeichen |
| `location` | Location      | KASSEL oder FRANKFURT (Pflicht bei neuen). Eine Bestellung kann nur ein Restaurant ihres Standorts haben (`isAt`); eins ohne Standort passt überall |
| `contact`  | Contact (FK)  | Kontaktbuch-Eintrag mit Adresse und Telefonnummern (optional) |
| `openingHoursText` | String | Öffnungszeiten als Text (Spalte `opening_hours`, optional), z. B. `TUESDAY=11:30-14:30,17:30-22:00;SATURDAY=12:00-22:00`; siehe *Öffnungszeiten* |
| `openingHoursNote` | String | Was die Zeiten nicht sagen, z. B. „Closed on public holidays“ (optional, höchstens 255 Zeichen) |

`getAddress()` kommt aus dem Kontakt. `getOpeningHours()` liest die Zeiten als `OpeningHours` (`OpeningHours.NONE`, wenn niemand welche eingetragen hat), `isClosedOn(day)` sagt, ob sie diesen Wochentag auslassen. Namen werden über `Restaurant.normalize` verglichen (getrimmt, einfache Leerzeichen, klein geschrieben).

Ein Restaurant hat seine Menülisten (`ItemList.restaurant`), meist eine, nach einer Preisänderung mehr (siehe *Liste kopieren*). Ein Restaurant mit Bestellungen oder Listen lässt sich nicht löschen. `ItemList.fits(restaurant)`: Die Liste gehört dem Restaurant oder hat noch keins; `ItemList.isOf(restaurant)`: Sie gehört ihm. `FoodOrder.isListOfOtherRestaurant()`: Die Bestellung wurde zu einem anderen Restaurant verschoben und ihre Liste ist geblieben (siehe *Bestellungen und ihre Listen verschieben*).

### SelectionItem

| Feld        | Typ                  | Beschreibung              |
|-------------|----------------------|---------------------------|
| `id`        | Long (PK)            |                           |
| `selection` | UserOrderSelection   | Zugehörige Auswahl        |
| `item`      | Item                 | Ausgewähltes Gericht      |
| `quantity`  | int                  | Bestellte Menge           |
| `options`   | Set<ItemOption>      | Gewählte Option bzw. Extras (Tabelle `selection_item_option`); leer bei Artikeln ohne Optionen |
| `comment`   | String (max. 200)    | Wunsch zu diesem Gericht, z. B. „ohne Zwiebeln“; `null` = keiner |

Eine Zeile steht für eine Sorte Gericht: Zwei Currys mit Hähnchen sind eine Zeile mit Menge 2, ein Curry mit Hähnchen und eins mit Tofu zwei Zeilen, ebenso ein Döner ohne Zwiebeln und einer ohne Kommentar. `normalizeComment()` fasst Leerraum zusammen, kürzt auf 200 Zeichen und macht aus Leerem `null`. `getUnitPrice()` = Grundpreis (oder 0) + Preise der gewählten Optionen, `getLineTotal()` = Stückpreis × Menge, `getDisplayName()` = Name wie am Telefon: „Rot-Curry (Hähnchen)“ bzw. „Gemischter Salat + Hähnchen + Lachs“.

### OrderNote

Notiz eines Nutzers zu einer Bestellung, unabhängig davon, ob er teilnimmt. Pro Nutzer und Bestellung gibt es höchstens eine Notiz (Unique-Constraint auf `order_id` + `user_id`, Tabelle `order_note`).

| Feld         | Typ           | Beschreibung                                                     |
|--------------|---------------|------------------------------------------------------------------|
| `id`         | Long (PK)     |                                                                  |
| `order`      | FoodOrder     | Zugehörige Bestellung                                            |
| `user`       | AppUser       | Verfasser                                                        |
| `text`       | String        | Freitext mit Zeilenumbrüchen, höchstens 1000 Zeichen (`OrderNote.MAX_LENGTH`) |
| `publicNote` | boolean       | `true`: alle sehen die Notiz; `false` (Standard): nur der Verfasser |
| `updatedAt`  | LocalDateTime | Automatisch gesetzt via `@PrePersist` / `@PreUpdate`             |

### ChatMessage

Nachricht im Chat `#lunch` der Symbolics-Kommandozeile (siehe [Easter Egg: Symbolics-Modus](#easter-egg-symbolics-modus)). Unabhängig von den übrigen Entitäten; Nachrichten, die älter als 30 Tage sind, löscht `ChatService` beim nächsten Schreiben.

| Feld        | Typ           | Beschreibung                                                  |
|-------------|---------------|---------------------------------------------------------------|
| `id`        | Long (PK)     | Aufsteigend, der Browser fragt „alles nach `id` X“ ab          |
| `author`    | String        | Name des Nutzers beim Schreiben (ein späteres Umbenennen ändert ihn nicht) |
| `text`      | String        | Eine Zeile, höchstens 500 Zeichen, ohne Steuerzeichen          |
| `createdAt` | LocalDateTime | Automatisch gesetzt via `@PrePersist`                          |

### PaymentEvent

Eine Änderung des Zahlungsstatus einer Teilnahme, für die versteckte Seite [Letzte Transaktionen](#letzte-transaktionen-versteckte-seite). `OrderService` schreibt sie bei jeder Bezahlt-Markierung und jeder Rücknahme (`/pay`, `/unpay`, `/owner-paid`, `/owner-unpaid`); ein erneuter Klick, der nichts ändert, wird nicht gespeichert. Namen und Betrag werden so gespeichert, wie sie in dem Moment waren.

| Feld          | Typ            | Beschreibung                                                    |
|---------------|----------------|-----------------------------------------------------------------|
| `id`          | Long (PK)      |                                                                 |
| `createdAt`   | LocalDateTime  | Automatisch gesetzt via `@PrePersist`                           |
| `order`       | FoodOrder (FK) | Zugehörige Bestellung                                           |
| `selectionId` | Long           | ID der `UserOrderSelection`, bewusst ohne Fremdschlüssel: eine Auswahl kann später gelöscht werden (alle Artikel entfernt, Cost split verlassen) |
| `participant` | String         | Wessen Anteil                                                   |
| `markedBy`    | String         | Wer geklickt hat: der Teilnehmer selbst oder der Ersteller      |
| `payee`       | String         | Empfänger des Geldes (`OrderService.getPayee`)                  |
| `amount`      | BigDecimal     | Eigene Artikel + Trinkgeld- bzw. Kostenanteil in diesem Moment  |
| `method`      | PaymentMethod  | Zahlungsart; bei einer Rücknahme die zurückgenommene            |
| `action`      | Action         | `PAID` (selbst markiert), `PAID_BY_OWNER` (vom Ersteller markiert), `UNDONE` (selbst zurückgenommen), `UNDONE_BY_OWNER` (vom Ersteller zurückgenommen) |

### OrderThanks

Ein Danke für eine Bestellung (Tabelle `order_thanks`, eindeutig pro `order_id` und `user_id`), siehe [Danke sagen](#danke-sagen). Wem es gilt, wird nicht gespeichert, sondern aus der Bestellung abgeleitet (`ThanksService.recipientsOf`: der Ersteller, der Anrufer `FoodOrder.caller` und der Empfänger nach `OrderService.getPayee`, jeder nur einmal). Ändert sich „Paid by“ oder ruft jemand anderes an, gilt es also den neuen.

| Feld        | Typ            | Beschreibung                          |
|-------------|----------------|---------------------------------------|
| `id`        | Long (PK)      |                                       |
| `order`     | FoodOrder (FK) | Die Bestellung                        |
| `user`      | AppUser (FK)   | Wer Danke gesagt hat                  |
| `createdAt` | LocalDateTime  | Automatisch gesetzt via `@PrePersist` |

### Song

Ein Song für die [Jukebox](#13-jukebox) (Tabelle `song`), hochgeladen auf der versteckten Seite `/music`.

| Feld           | Typ           | Beschreibung                                                     |
|----------------|---------------|------------------------------------------------------------------|
| `id`           | Long (PK)     | Zugleich die Nummer des Songs in Jukebox-Links (`?music=3,7,12`)  |
| `title`        | String        | Angezeigt in der Liste und in der Jukebox (höchstens 200 Zeichen); anfangs der Dateiname ohne Endung, `_` als Leerzeichen |
| `songDate`     | LocalDate     | Das Datum des Songs (entstanden, veröffentlicht, …); beim Hochladen wählbar, Standard der Tag des Uploads, änderbar |
| `fileName`     | String        | `<uuid>.<ext>` unter `music/`; die Endung passt zum erkannten Inhalt |
| `contentType`  | String        | `audio/mpeg`, `audio/mp4`, `audio/aac`, `audio/ogg`, `audio/wav`, `audio/flac` oder `audio/webm` |
| `fileSize`     | long          | Größe in Bytes                                                   |
| `sha256`       | String        | Prüfsumme, damit dieselbe Datei nur einmal gespeichert wird; zugleich das ETag der Datei |
| `playCount`    | int           | Wie oft der Song in der Jukebox lief (siehe [Wiedergaben zählen](#wiedergaben-zählen)) |
| `lastPlayedAt` | LocalDateTime | Wann zuletzt eine Wiedergabe gezählt wurde                       |
| `addedAt`      | LocalDateTime | Zeitpunkt des Uploads                                            |
| `addedBy`      | AppUser       | Wer ihn hochgeladen hat; nur diese Person darf ihn bearbeiten oder löschen |
| `album`        | SongAlbum     | Das Album, in das er einsortiert ist (Spalte `album_id`); `null` = „Unsorted“, wie alle Songs aus der Zeit vor den Alben. Darf jeder ändern |

### SongAlbum

Ein Album auf der versteckten Seite `/music` (Tabelle `song_album`), von Hand angelegt. Es gruppiert nur: Wird es gelöscht, bleiben seine Songs erhalten und stehen wieder unter „Unsorted“.

| Feld        | Typ           | Beschreibung                                                         |
|-------------|---------------|----------------------------------------------------------------------|
| `id`        | Long (PK)     | Auch im Anker seines Abschnitts (`/music#album-3`)                    |
| `name`      | String        | Höchstens 100 Zeichen, eindeutig (Groß-/Kleinschreibung und Leerzeichen egal); „Unsorted“ ist für die Songs ohne Album vergeben |
| `createdAt` | LocalDateTime | Wann es angelegt wurde                                               |
| `createdBy` | AppUser       | Wer es angelegt hat; nur diese Person darf es umbenennen oder löschen |

### WrappedSeason

Wann der Jahresrückblick eines Jahres abweichend vom Üblichen (15. Dezember bis 31. Januar) angeboten wird (Tabelle `wrapped_season`, eine Zeile pro Jahr), gesetzt auf der versteckten Seite `/wrapped/setup`, siehe [Zeitraum pro Jahr](#jahresrückblick-wrapped). Jahre ohne Zeile folgen dem Standard.

| Feld         | Typ          | Beschreibung                                                             |
|--------------|--------------|--------------------------------------------------------------------------|
| `reviewYear` | Integer (PK) | Das Jahr des Rückblicks (Spalte `review_year`; `year` ist in H2 ein Schlüsselwort) |
| `startDate`  | LocalDate    | Ab diesem Tag gibt es den Rückblick des Jahres (zwischen 1. November des Jahres und 31. März des Folgejahres) |
| `endDate`    | LocalDate    | Bis einschließlich diesem Tag zeigt jede Seite den Hinweis (ab `startDate`, spätestens 31. Dezember des Folgejahres) |

---

## 5. Authentifizierung & Session

Der Zugriff läuft in zwei Stufen: Zuerst schaltet ein gemeinsames Zugangspasswort die App frei (Spring Security), danach gibt sich jeder Nutzer über seinen Namen zu erkennen (eigener Cookie). Das Passwort schützt die App nach außen; der Name legt nur fest, wer man in der App ist, und ist durch kein persönliches Passwort geschützt.

### Stufe 1: Zugangspasswort (Spring Security)

Spring Security schützt alle Routen. Öffentlich zugänglich (ohne Passwort) sind nur:
- `/css/**`, `/js/**`, `/images/**`, `/uploads/**`
- `/version`
- `/error` (Fehlerseite, siehe unten)

Jeder andere Aufruf – auch die Namenseingabe auf `/` – leitet nicht angemeldete Besucher auf `/login` um. Dort gibt man das gemeinsame Zugangspasswort ein; der Benutzername `yatta` steckt als verstecktes Feld im Formular. Das Konto wird in `application.properties` konfiguriert:
```
spring.security.user.name=yatta
spring.security.user.password=${YATTA_YAM_YAM_PASSWORD}
```

Nach erfolgreicher Eingabe leitet Spring Security auf die ursprünglich aufgerufene URL weiter, sonst auf `/`. Gemerkt werden dafür nur Seitenaufrufe: GET-Anfragen, deren `Accept`-Header `text/html` enthält (ein reines `*/*` zählt nicht), und keine XHR-Anfragen (`SecurityConfig.pageVisitRequestCache()`). Vorher zählte jede GET-Anfrage, sodass eine Anfrage, die der Browser im Hintergrund stellt (`/apple-touch-icon.png`, `/robots.txt`, Chromes `/.well-known/appspecific/com.chrome.devtools.json`, eine fehlende Datei unter `/css/**`), die eigentlich gewünschte Seite überschrieb und der Login auf einer 404-Seite endete.

**Fehlerseite:** `templates/error.html` ersetzt die „Whitelabel Error Page“ von Spring Boot. `BasicErrorController` rendert sie mit `status`, `error`, `path` und `timestamp`; je nach Status zeigt sie einen passenden Text (404, 401/403, sonstige 4xx, 5xx), einen Knopf zum Dashboard, „Try again“ bei Serverfehlern und „Back“, wenn die vorige Seite eine eigene war. `/error` ist öffentlich, damit ein Fehler vor der Passworteingabe nicht selbst als Ziel nach dem Login gemerkt wird.

Remember-Me ist immer aktiv (verstecktes Feld `remember-me=true`) und hat eine Token-Gültigkeit von einem Jahr. Pro Browser muss das Passwort also nur einmal im Jahr eingegeben werden. Die Oberfläche hat keinen Logout-Button; „Switch Account" löscht nur den Namens-Cookie aus Stufe 2, nicht die Passwort-Anmeldung.

Der Remember-Me-Cookie ist mit Benutzername, Ablaufzeit, gespeichertem Passwort und dem Schlüssel aus `YATTA_YAM_YAM_REMEMBER_ME_KEY` (`yatta.remember-me.key`) signiert. Er übersteht daher Neustarts, solange Passwort und Schlüssel gleich bleiben; ein neues Passwort oder ein neuer Schlüssel beendet jede Remember-Me-Anmeldung, und alle müssen das Passwort einmal eingeben. Dafür legt `SecurityConfig.userDetailsService()` das Konto aus `spring.security.user.*` selbst an und speichert das Passwort als `{noop}passwort`. Vorher übernahm das der Benutzerspeicher von Spring Boot, und weil der auch Passwörter ändern kann, ersetzte Spring Security das Passwort beim ersten Login nach jedem Start durch einen bcrypt-Hash mit zufälligem Salt. Die Cookies waren mit diesem Hash signiert, also waren nach jedem Neustart alle ungültig, und alle mussten sich neu anmelden (im Log: `Invalid remember-me cookie: Cookie contained signature '…' but expected '…'`). Ein Passwort, das seine Kodierung schon nennt (z. B. `{bcrypt}$2a$10$…`), wird wie bei Spring Boot unverändert übernommen.

Der Schlüssel sollte ein zufälliges Geheimnis sein, z. B. aus `openssl rand -base64 32`. Ohne die Variable (oder mit leerem Wert) nimmt `SecurityConfig` einen eingebauten Schlüssel und warnt beim Start im Log. Dieser Schlüssel steht im öffentlichen Repository; mit ihm könnte jemand mit einem gestohlenen Cookie das gemeinsame Passwort offline erraten, indem er Passwörter gegen die Signatur ausprobiert. Wird die Variable zum ersten Mal gesetzt, endet ebenfalls jede Remember-Me-Anmeldung einmal.

Der CSRF-Schutz ist für `POST /login` abgeschaltet (`csrf.ignoringRequestMatchers("/login")`). Das CSRF-Token liegt in der serverseitigen Session; war diese beim Absenden abgelaufen (Timeout, Neustart, wiederhergestellter Tab), wurde der Login stillschweigend abgelehnt und der Nutzer landete erneut auf `/login`. Da es nur ein gemeinsames Konto gibt, bringt Login-CSRF einem Angreifer nichts. Alle übrigen Formulare bleiben CSRF-geschützt.

### Stufe 2: Namens-Login (Cookie)

Nach dem Passwort identifiziert sich jeder Nutzer über seinen Namen. Die Identität wird in einem HttpOnly-Cookie `nameapp_user` gespeichert, der den URL-encodierten Nutzernamen enthält. Die Controller lesen diesen Cookie selbst; fehlt er oder ist der Name unbekannt, leiten sie auf `/` zur Namenseingabe um.

**Ablauf:**
1. `GET /` — Existiert ein Cookie mit bekanntem Namen → direkt eingeloggt
2. `POST /check-name` — Name in DB vorhanden → Bestätigungsseite; neu → Account anlegen
3. `POST /confirm-login` / `POST /confirm-new-login` — Cookie setzen, Weiterleitung

Der Cookie hat eine Ablaufzeit von `Integer.MAX_VALUE` Sekunden (~68 Jahre), ist `HttpOnly` und gilt für den Pfad `/`.

**Redirect-Preservation:** Ruft jemand ohne Namens-Cookie eine Bestell- oder Kontaktseite auf (`/orders/**`, `/contacts/**`), den Jahresrückblick (`/wrapped`) oder die Musikseite (`/music`), wird die URL in der Session unter `redirectAfterLogin` gespeichert und nach der Namenseingabe wiederhergestellt. Zusammen mit der Weiterleitung aus Stufe 1 landet ein geteilter Link so nach Passwort und Namenseingabe auf der richtigen Seite.

---

## 6. Routen-Referenz

### Login-Flow (`LoginController`)

| Methode | Pfad               | Beschreibung                                      |
|---------|--------------------|---------------------------------------------------|
| GET     | `/`                | Home: Auto-Login per Cookie oder Namenseingabe    |
| POST    | `/check-name`      | Name prüfen: bekannt → Bestätigung, neu → Account |
| POST    | `/confirm-login`   | Bestehenden Nutzer einloggen, Cookie setzen        |
| POST    | `/not-me`          | Zurück zur Namenseingabe                           |
| POST    | `/confirm-new-login` | Neuen Nutzer einloggen, Cookie setzen            |
| POST    | `/switch-account`  | Cookie löschen, zurück zu `/`                     |
| GET     | `/login`           | Zugangspasswort eingeben (Spring Security)         |
| POST    | `/rename`          | Nutzernamen ändern, Cookie aktualisieren           |
| GET     | `/version`         | Versionsseite (öffentlich)                         |
| GET     | `/users`           | Nutzerstatistiken (nur für eingeloggte Nutzer)     |
| GET     | `/themes`          | Alle Looks mit Vorschau-Links (versteckte Seite, nirgends verlinkt; nur für eingeloggte Nutzer) |
| GET     | `/links`           | Übersicht aller versteckten Seiten, Links mit Parametern und geheimen Eingaben (versteckte Seite, nirgends verlinkt; nur für eingeloggte Nutzer) |

Wer eine neue versteckte Seite oder Funktion einbaut, trägt sie auch in `links.html` ein, damit die Übersicht `/links` vollständig bleibt.

### Jahresrückblick (`WrappedController`)

| Methode | Pfad               | Beschreibung                                      |
|---------|--------------------|---------------------------------------------------|
| GET     | `/wrapped`         | Übersicht aller Jahre mit Rückblick und Bestellungen |
| GET     | `/wrapped?year=2025` | Story „Wrapped“ dieses Jahres                    |
| GET     | `/wrapped/setup`   | Versteckte Seite: wann Wrapped pro Jahr öffnet und bis wann der Hinweis erscheint |
| POST    | `/wrapped/setup`   | Beginn (`start`) und Ende des Hinweises (`end`) für ein Jahr (`year`) speichern |
| POST    | `/wrapped/setup/reset` | Ein Jahr (`year`) zurück auf 15. Dezember bis 31. Januar           |

### Bestenliste (`LeaderboardController`)

Versteckte Seite, nirgends verlinkt (steht in `links.html`); nur für eingeloggte Nutzer.

| Methode | Pfad                    | Beschreibung                                      |
|---------|-------------------------|---------------------------------------------------|
| GET     | `/leaderboard`          | Bestenliste. Parameter: `from`, `to` (ISO oder `1.3.2026`), `location` (`kassel`/`frankfurt`), `restaurant` (mehrfach), `group` (`broiler`/`fries`, mehrfach), `dish` (mehrfach), `sort` (`spent`, `dishes`, `orders`, `average`, `tip`), `dir=asc`. Ohne Parameter: aktuelles Jahr, keine Filter |
| GET     | `/leaderboard/export`   | Download der aktuellen Ansicht: dieselben Parameter plus `format` (`xlsx`, `csv`, `json`) und `data` (`leaderboard`, `orders`, `dishes`; bei `xlsx` stehen alle drei und die Filter in einer Datei). Ohne Login 401 |

### Bestellungen (`OrderController`, Präfix `/orders`)

| Methode | Pfad                                        | Beschreibung                              |
|---------|---------------------------------------------|-------------------------------------------|
| GET     | `/orders/dashboard`                         | Dashboard mit offenen Bestellungen        |
| GET     | `/orders/archive`                           | Archiv abgeschlossener Bestellungen       |
| GET     | `/orders/payment-calculator/data`           | JSON für den Zahlungsrechner: alle Zahlungen + eigene offene Beträge |
| GET     | `/orders/create`                            | Formular: Neue Bestellung                 |
| POST    | `/orders/create`                            | Bestellung anlegen                        |
| GET     | `/orders/{id}`                              | Bestelldetail anzeigen                    |
| GET     | `/orders/{id}/edit`                         | Formular: Bestellung bearbeiten (Ersteller) |
| POST    | `/orders/{id}/edit`                         | Bestellung aktualisieren                  |
| GET     | `/orders/{id}/close`                        | Formular: Bestellung schließen            |
| POST    | `/orders/{id}/close`                        | Bestellung schließen (Status → CLOSED); `tipAmount` oder `totalAmount` |
| POST    | `/orders/{id}/archive`                      | Bestellung archivieren (Status → ARCHIVED)|
| POST    | `/orders/{id}/reopen`                       | Bestellung wiedereröffnen (Status → OPEN) |
| POST    | `/orders/{id}/mark-ordered`                 | Als telefonisch bestellt markieren (Status → ORDERED) |
| POST    | `/orders/{id}/select`                       | Artikelauswahl des Nutzers speichern      |
| POST    | `/orders/{id}/suggest`                      | Gericht vorschlagen (nur Status OPEN, siehe *Vorgeschlagene Gerichte*): `suggestName`, `suggestPrice`, optional `suggestDescription`, `suggestCategoryId`; `suggestAddToOrder` legt eins in die eigene Bestellung; mit `carrySelection` werden zuerst die Felder des Auswahlformulars (`qty_…`, `opt_…`, `comment_…`) gespeichert |
| POST    | `/orders/{id}/suggestions/{itemId}/delete`  | Vorgeschlagenes Gericht wieder von der Liste nehmen (Ersteller der Bestellung oder wer es vorgeschlagen hat); die eigene Auswahl davon in dieser Bestellung fliegt mit raus, hat es jemand anderes gewählt, bleibt es |
| POST    | `/orders/{id}/join`                         | Cost split: teilnehmen (nur Status OPEN)  |
| POST    | `/orders/{id}/leave`                        | Cost split: wieder abmelden (nur Status OPEN) |
| POST    | `/orders/{id}/note`                         | Eigene Notiz speichern (`text`, Checkbox `publicNote`); leerer Text löscht sie |
| POST    | `/orders/{id}/note/delete`                  | Eigene Notiz löschen                      |
| POST    | `/orders/{id}/thanks`                       | Danke sagen (siehe *Danke sagen*); zurück zur Bestellung (`#my-summary`) mit `thanksSent` |
| POST    | `/orders/thanks/seen`                       | Danke-Karte auf dem Dashboard schließen (`AppUser.thanksSeenAt` = jetzt) |

Zum Ausprobieren der [kleinen Momente](#14-kleine-momente): `GET /orders/dashboard?moment=anniversary` zeigt die Jahrestag-Karte, `GET /orders/{id}?moment=milestone` die Meilenstein-Feier und `GET /orders/{id}?moment=paid-back` „Alle haben zurückgezahlt“, jeweils sofort und nur für den, der den Link öffnet.

Anlegen und Bearbeiten nehmen das Restaurant als `restaurantId` (ID eines Restaurants oder `new` zusammen mit `newRestaurantName`: ein vorhandenes Restaurant mit diesem Namen am Standort der Bestellung wird wiederverwendet, sonst angelegt) und den optionalen `orderName`. Ein Name, der dem Restaurantnamen gleicht, wird nicht gespeichert. Ohne Restaurant kommt das Formular mit `restaurantError` zurück. Beim Bearbeiten einer Bestellung aus der Zeit vor den Restaurants schlägt das Formular ein passendes Restaurant vor oder füllt „New restaurant…“ mit dem alten Ort.

Die Liste (`itemListId`) muss zum Restaurant passen (`ItemList.fits`), sonst kommt das Formular mit `restaurantError` zurück (das Formular bietet nur passende an, das fängt also nur veraltete oder manipulierte Formulare ab). Eine neue Liste (`itemListId=0` mit `newListName`) gehört dem Restaurant. Mit `copyFromListId` beginnt sie als Kopie dieser Liste, die ebenfalls zum Restaurant passen muss (ein leerer Name übernimmt den der alten Liste); `hideCopiedList=true` nimmt die alte Liste aus dem Formular. Beim Bearbeiten nimmt eine Bestellung, die zu einem anderen Restaurant wechselt, ihre Liste mit, wenn keine Bestellungen anderer Restaurants sie nutzen; sonst bleibt die Liste, und die Bestellseite sagt das (`listNotice`, `listWarning`; siehe *Bestellungen und ihre Listen verschieben*).

### Artikel & Menülisten

Listen werden an zwei Stellen bearbeitet (`ItemListAccess`): auf der Bestellseite (die Formulare schicken `orderId` mit) nur vom Ersteller der Liste, auf der versteckten Seite `/orders/itemlists/{listId}` (ohne `orderId`) von allen. Das gilt für alle Aktionen dieses und der drei folgenden Abschnitte; der Artikel muss außerdem zur Liste in der URL gehören. Zurück geht es zur Bestellung bzw. ohne `orderId` zur Seite der Liste (`ItemListAccess.back`). Wer die Liste nicht angelegt hat, kann auf der Bestellseite außerdem ein Gericht vorschlagen (siehe *Vorgeschlagene Gerichte* und die Routen unter *Bestellungen*).

| Methode | Pfad                                                    | Beschreibung                        |
|---------|---------------------------------------------------------|-------------------------------------|
| GET     | `/orders/itemlists`                                     | Alle Menülisten nach Restaurant mit Nutzung, Link zum Bearbeiten, Sichtbarkeit umschalten; Listen ohne Restaurant zuerst, mit Formular zum Zuordnen (versteckte Seite, nicht im Menü; nur „All Item Lists“ auf der Seite einer Liste führt hierher; `ItemListController`) |
| GET     | `/orders/itemlists/{listId}`                            | Eine Menüliste bearbeiten: Name, Restaurant, Sichtbarkeit, Kopieren, Artikel, Kategorien, Speisekarte, Bestellungen mit der Liste (nicht im Menü, aber von `/restaurants` aus verlinkt; alle dürfen jede Liste bearbeiten) |
| POST    | `/orders/itemlists/{listId}/visibility`                 | Menüliste ein-/ausblenden (`detail=true`: zurück zur Seite der Liste statt zur Übersicht) |
| POST    | `/orders/itemlists/{listId}/restaurant`                 | Der Liste ein Restaurant geben (`restaurantId`; `detail=true`: zurück zur Seite der Liste). Ihre Bestellungen bleiben, wo sie sind |
| POST    | `/orders/itemlists/{listId}/copy`                       | Liste kopieren (`name`, leer = derselbe Name; `hideSource=true` blendet die alte aus) und die Kopie öffnen (siehe *Liste kopieren*) |
| POST    | `/orders/itemlist/{listId}/items/add`                   | Artikel hinzufügen (`name`, `price` (leer = Preis kommt von der Option), optional `description`, `days` = Wochentage, `categoryId`, Bild, Optionen als parallele Listen `optionId`/`optionName`/`optionPrice`) |
| GET     | `/orders/itemlist/{listId}/items/{itemId}/edit`         | Artikel bearbeiten (Formular)       |
| POST    | `/orders/itemlist/{listId}/items/{itemId}/edit`         | Artikel aktualisieren (Felder wie beim Hinzufügen; `optionId` der bestehenden Optionen) |
| POST    | `/orders/itemlist/{listId}/items/{itemId}/delete`       | Artikel löschen (nur wenn unbestellt; sonst Fehler auf der Bestellseite bzw. als `itemError` auf der Seite der Liste) |
| POST    | `/orders/itemlist/{listId}/items/{itemId}/accept`       | Vorgeschlagenes Gericht übernehmen: wird ein eigener Artikel der Liste (`suggestedBy` → `null`) |
| POST    | `/orders/itemlist/{listId}/rename`                      | Menüliste umbenennen                |

### Kategorien (`ItemCategoryController`)

Nach jeder Aktion öffnet die Bestellseite bzw. die Seite der Liste das Kategorien-Panel wieder (Flash-Attribut `openCategories`, Sprung zu `#categories`); Fehler wie ein doppelter Name kommen als `categoryError`.

| Methode | Pfad                                                       | Beschreibung                        |
|---------|------------------------------------------------------------|-------------------------------------|
| POST    | `/orders/itemlist/{listId}/categories/add`                 | Kategorie am Ende anlegen (`name`, optional `note`; `orderId`) |
| POST    | `/orders/itemlist/{listId}/categories/{categoryId}/edit`   | Umbenennen, Hinweis ändern (`name`, `note`) |
| POST    | `/orders/itemlist/{listId}/categories/{categoryId}/move`   | Eine Stelle nach oben/unten (`direction=up|down`) |
| POST    | `/orders/itemlist/{listId}/categories/{categoryId}/delete` | Kategorie löschen; ihre Artikel bleiben, ohne Kategorie |
| POST    | `/orders/itemlist/{listId}/categories/assign`              | Viele Artikel auf einmal einsortieren (`cat_{itemId}` = Kategorie-ID oder leer) |

### Menü-Import (`MenuImportController`)

| Methode | Pfad                                         | Beschreibung                        |
|---------|----------------------------------------------|-------------------------------------|
| GET     | `/orders/itemlist/{listId}/import`           | Import-Seite: PDF/Foto hochladen oder Webadresse eingeben (`orderId` für den Rückweg) |
| POST    | `/orders/itemlist/{listId}/import/scan`      | Speisekarte lesen (`file` oder `url`) und Ergebnis zur Prüfung anzeigen – speichert noch nichts |
| POST    | `/orders/itemlist/{listId}/import/save`      | Angehakte Zeilen (`rows[i].include/name/price/description/days/category`) als Artikel anlegen, fehlende Kategorien mit Hinweis aus `sections[i].name/note` anlegen, zurück zur Bestellung bzw. zur Seite der Liste |

`/import/scan` nimmt außerdem `keep=true` an („Datei bzw. Adresse auch als Speisekarte behalten“, standardmäßig angehakt): Die Datei oder der Link wird dann vor dem Lesen als `MenuAttachment` hinterlegt, also auch dann, wenn die Erkennung scheitert (z. B. ein Foto ohne API-Key).

### Speisekarte hinterlegen (`MenuAttachmentController`)

Ansehen dürfen alle; nach jeder Aktion öffnet die Bestellseite den Speisekarten-Dialog wieder (Flash-Attribut `openMenuModal`), die Seite der Liste springt zu `#menu`.

| Methode | Pfad                                                  | Beschreibung                        |
|---------|-------------------------------------------------------|-------------------------------------|
| POST    | `/orders/itemlist/{listId}/menu/files`                | PDFs/Bilder hochladen (`files`, mehrere möglich; `orderId`) |
| POST    | `/orders/itemlist/{listId}/menu/link`                 | Link hinzufügen (`url`, optional `title`; `orderId`) |
| POST    | `/orders/itemlist/{listId}/menu/{attachmentId}/delete`| Eintrag entfernen (Datei wird mit gelöscht) |

### Zahlungsstatus

| Methode | Pfad                                      | Beschreibung                                  |
|---------|-------------------------------------------|-----------------------------------------------|
| POST    | `/orders/selection/{selId}/pay`           | Nutzer markiert sich selbst als bezahlt       |
| POST    | `/orders/selection/{selId}/unpay`         | Nutzer nimmt eigene Bezahlt-Markierung zurück |
| POST    | `/orders/selection/{selId}/owner-paid`    | Ersteller bestätigt Zahlung eines Nutzers     |
| POST    | `/orders/selection/{selId}/owner-unpaid`  | Ersteller widerruft Zahlungsbestätigung       |
| GET     | `/orders/last-transactions`               | Letzte Transaktionen: wer wann was als bezahlt markiert oder zurückgenommen hat (versteckte Seite, nirgends verlinkt); optional `?days=7\|30\|90\|365\|0`, `payee=<Name>`, `method=CASH\|PAYPAL\|WERO` |

Jede der vier POST-Aktionen speichert ein `PaymentEvent`, wenn sich der Status dadurch ändert.

### Restaurants (`RestaurantController`, Präfix `/restaurants`)

| Methode | Pfad                        | Beschreibung                                            |
|---------|-----------------------------|---------------------------------------------------------|
| GET     | `/restaurants`              | Liste mit Anzahl Bestellungen, Menülisten (verlinkt auf ihre Seiten unter `/orders/itemlists/{listId}`), Adresse und Telefonnummern, Öffnungszeiten, optional gefiltert (`?location=KASSEL`) |
| GET     | `/restaurants/new`          | Formular: Neues Restaurant (`returnTo`, optional `location`) |
| POST    | `/restaurants/new`          | Restaurant anlegen                                      |
| GET     | `/restaurants/{id}/edit`    | Formular: Restaurant bearbeiten                         |
| POST    | `/restaurants/{id}/edit`    | Restaurant aktualisieren                                |
| POST    | `/restaurants/{id}/delete`  | Restaurant löschen (nur ohne Bestellungen und Menülisten; der Kontakt bleibt) |
| GET     | `/restaurants/assign`       | Älteren Bestellungen ihr Restaurant geben (versteckte Seite, nirgends verlinkt; nur für eingeloggte Nutzer) |
| POST    | `/restaurants/assign`       | Die angehakten Bestellungen (`orderIds`) einem Restaurant zuordnen (`restaurantId` oder `new` mit `newRestaurantName` und `newRestaurantLocation`); `keepOldText` behält den alten Ort als Namen der Bestellung |

Die Liste ist über den Knopf „Restaurants“ im Dashboard erreichbar. Anlegen und Bearbeiten nehmen `name`, `location`, `contactChoice` (`new`, die ID eines Kontakts oder `none` zum Lösen), `detailsFor`, `address`, `phoneNumbers`, die Öffnungszeiten (`hoursDay`, `hoursOpens`, `hoursCloses`: je ein Wert pro Zeitspanne, in derselben Reihenfolge, z. B. `TUESDAY`, `11:30`, `14:30`) mit `hoursNote` sowie `returnTo`. Adresse und Telefonnummern werden im Kontakt gespeichert: im gewählten (sie ändern sich dort also mit) oder in einem neuen, der nur angelegt wird, wenn eine Adresse oder Nummer eingetragen ist. `detailsFor` nennt den Eintrag, dessen Angaben das Formular gezeigt hat, damit sie nie versehentlich in einen anderen geschrieben werden. Ein zweites Restaurant mit gleichem Namen am gleichen Standort wird abgelehnt.

**Versteckte Seite `/restaurants/assign`:** listet alle Bestellungen ohne Restaurant, gruppiert nach dem eingetippten Ort. Schreibweisen, die sich nur in Groß-/Kleinschreibung, Leerzeichen, Satzzeichen oder Umlauten unterscheiden („Döner Bude“, „Doener-Bude“), landen in einer Gruppe (`RestaurantService.groupKey`). Jede Gruppe schlägt ein passendes Restaurant vor, sonst „New restaurant…“ mit der häufigsten Schreibweise und dem häufigsten Standort. Alle Bestellungen einer Gruppe sind angehakt; einzelne lassen sich abwählen. Mit „Keep the old text as the order's name“ bleibt der eingetippte Ort als Name erhalten, außer er gleicht dem Restaurantnamen. Darunter listet „By restaurant“ die Bestellungen jedes Restaurants, um falsch zugeordnete umzuhängen; Restaurants ohne Bestellungen lassen sich dort löschen. Verschobene Bestellungen nehmen ihre Liste mit, wenn keine Bestellungen anderer Restaurants sie mehr nutzen; die Meldung nennt diese Listen.

### Kontakte (`ContactController`, Präfix `/contacts`)

| Methode | Pfad                     | Beschreibung                                               |
|---------|--------------------------|------------------------------------------------------------|
| GET     | `/contacts`              | Kontaktliste, optional gefiltert (`?location=KASSEL`)      |
| GET     | `/contacts/new`          | Formular: Neuer Kontakt                                    |
| POST    | `/contacts/new`          | Kontakt anlegen                                            |
| GET     | `/contacts/{id}/edit`    | Formular: Kontakt bearbeiten                               |
| POST    | `/contacts/{id}/edit`    | Kontakt aktualisieren                                      |
| POST    | `/contacts/{id}/delete`  | Kontakt löschen                                            |

Das Kontaktbuch ist über den Knopf „Contacts“ im Dashboard erreichbar. Im Telefonbestell-Dialog der Bestelldetailseite öffnet das Kontaktbuch-Symbol ein reines Nachschlage-Pop-up (ohne Bearbeiten) mit allen Kontakten und ihren Nummern; der Kontakt des Restaurants der Bestellung steht ganz oben, danach Kontakte am Standort der Bestellung. Hat das Restaurant einen Kontakt, zeigt der Dialog dessen Nummern (als `tel:`-Links) und Adresse auch direkt an. Die Liste markiert Kontakte, die Restaurants nutzen, mit einem Badge; das Bearbeitungsformular nennt diese Restaurants, und Löschen eines solchen Kontakts löst nur die Verknüpfung.

### Chat (`ChatController`, Präfix `/chat`)

| Methode | Pfad             | Beschreibung                                                                 |
|---------|------------------|------------------------------------------------------------------------------|
| GET     | `/chat/messages` | JSON `{ me, messages, online }`: die letzten 50 Nachrichten oder mit `?after=<id>` bis zu 100 neuere; `online` = wer in den letzten 90 s abgefragt hat (mit Sekunden seit der letzten eigenen Nachricht). Zählt selbst als „online“. |
| POST    | `/chat/messages` | JSON `{ text }` → die gespeicherte Nachricht. Braucht das CSRF-Token im Header (das Theme-Fragment legt es als `<meta name="yy-csrf">` in jede Seite). Mehr als 5 Nachrichten in 5 Sekunden: 429 mit `retryAfter` (ms). |

Beide nur mit Namens-Cookie (sonst 401). Wer gerade „online“ ist, hält `ChatService` im Speicher (nach einem Neustart leer).

### Jukebox (`MusicController`, Präfix `/music`)

Alles nur mit Namens-Cookie: Die Seite schickt Besucher ohne ihn zur Namenseingabe und danach zurück, die übrigen Routen antworten mit 401. Siehe [Jukebox](#13-jukebox).

| Methode | Pfad                         | Beschreibung                                                     |
|---------|------------------------------|------------------------------------------------------------------|
| GET     | `/music`                     | Versteckte Seite (nirgends verlinkt): Songs hochladen, abspielen, herunterladen und bearbeiten, Jukebox-Links bauen |
| GET     | `/music?album=3`             | Dieselbe Seite, im Upload-Formular ist Album 3 gewählt („Upload here“ ohne JavaScript) |
| POST    | `/music/upload`              | Songs hochladen (`files`, mehrere auf einmal; `songDate` = `yyyy-MM-dd` für alle, Standard heute; `albumId` = das Album für alle, leer = „Unsorted“) |
| POST    | `/music/{id}/edit`           | Titel und Datum ändern (`title`, `songDate`); nur wer ihn hochgeladen hat |
| POST    | `/music/{id}/delete`         | Song samt Datei löschen; nur wer ihn hochgeladen hat             |
| POST    | `/music/{id}/move`           | Song in ein Album verschieben (`albumId`) oder zurück nach „Unsorted“ (`albumId` leer); jeder |
| POST    | `/music/move`                | Mehrere Songs auf einmal verschieben (`ids=3,7,12`, die angekreuzten; `albumId` wie oben); jeder |
| POST    | `/music/albums`              | Album anlegen (`name`); jeder                                    |
| POST    | `/music/albums/{id}/rename`  | Album umbenennen (`name`); nur wer es angelegt hat               |
| POST    | `/music/albums/{id}/delete`  | Album löschen; seine Songs kommen zurück nach „Unsorted“. Nur wer es angelegt hat |
| GET     | `/music/{id}/audio`          | Die Song-Datei zum Abspielen; Range-Requests (Spulen) werden mit 206 beantwortet |
| GET     | `/music/{id}/download`       | Die Song-Datei als Download, benannt nach dem Titel              |
| GET     | `/music/playlist?ids=3,7,12` | JSON für die Jukebox: `[{ id, title, date, url }]` in der Reihenfolge des Links; unbekannte Nummern fallen weg |
| GET     | `/music/pick?have=3,1`       | Das Easter Egg „jukebox“: JSON eines Songs – ohne `have` der erste, sonst ein zufälliger, der nicht in `have` ist; 204, wenn keiner mehr übrig ist |
| POST    | `/music/{id}/played`         | Zählt eine Wiedergabe (aus der Jukebox, nach 30 s Zuhören). Braucht das CSRF-Token im Header; 204, oder 404 bei einem unbekannten Song |

---

## 7. Bestellablauf

### Statusübergänge

```
OPEN
  │  Wer telefoniert, klickt „Als bestellt markieren"
  ▼
ORDERED  ←──── (Reopen setzt Status zurück auf OPEN)
  │  Ersteller klickt „Bestellung schließen"
  ▼
CLOSED
  │  Ersteller klickt „Archivieren"
  ▼
ARCHIVED
```

### Detaillierter Ablauf

1. **Bestellung erstellen** — Ersteller wählt Standort, Restaurant, Datum und Menüliste.
   - Das Restaurant wird aus einer Liste gewählt, die nur die Restaurants des gewählten Standorts enthält (und solche ohne Standort). Solange kein Standort gewählt ist, stehen alle da, nach Standort gruppiert; wer dann ein Restaurant wählt, bekommt dessen Standort eingetragen. Wechselt der Standort, bleibt das Restaurant nur, wenn es dorthin passt, sonst heißt es wieder „Choose a restaurant…“ (`js/restaurant-select.js`, auch im Bearbeiten-Formular). „New restaurant…“ legt eins mit dem eingetippten Namen am Standort an; gibt es den Namen dort schon, bietet ein Hinweis an, stattdessen das vorhandene zu wählen. Ein Restaurant eines anderen Standorts weist der Server zurück („Burger Barn is in Frankfurt. …“).
   - Unter dem Restaurant stehen seine Öffnungszeiten am Wochentag des gewählten Datums, oder dass es dann geschlossen hat (siehe *Öffnungszeiten*).
   - Im Bearbeiten-Formular bleibt das bisherige Restaurant der Bestellung wählbar, solange ihr Standort bleibt, auch wenn es an einem anderen Standort liegt (ältere Bestellungen). Der Server prüft den Standort dort nur, wenn sich Restaurant oder Standort ändern, und schickt sonst mit der Meldung zurück ins Formular.
   - Optional bekommt die Bestellung einen Namen („Weihnachtsbestellung“), der auf der Kachel neben dem Restaurant steht.
   - Optional können bereits hier „Paid By" sowie PayPal- und Wero-Link angegeben werden, falls schon bekannt.
   - PayPal- und Wero-Link sind mit den Links aus der letzten Bestellung des Erstellers vorbelegt und können angepasst oder geleert werden.
   - Zur Auswahl werden nur **sichtbare** Menülisten angeboten, und nur die des gewählten Restaurants (dazu Listen, denen noch niemand ein Restaurant gegeben hat, markiert mit „no restaurant yet“). Das Skript in `order-create.html` filtert sie, sobald sich das Restaurant ändert: Hat das Restaurant genau eine Liste, ist sie vorausgewählt; hat es keine, wird eine neue Liste angelegt. Diese Vorauswahl trifft das Skript bei jedem Wechsel des Restaurants neu; eine von Hand gewählte Liste bleibt gewählt, solange sie angezeigt wird. Solange kein Restaurant gewählt ist, bittet ein Hinweis darum.
   - Beim direkten Anlegen einer neuen Liste gehört sie dem Restaurant, und eine Checkbox „Diese Artikelliste nächstes Mal verwenden" (vorausgewählt, aber abwählbar) steuert, ob die Liste für zukünftige Bestellungen sichtbar bleibt.
   - „Start with“ macht die neue Liste zur Kopie einer Liste des Restaurants, auch einer ausgeblendeten (siehe *Liste kopieren*). „Don't offer "…" for new orders any more“ (angehakt) blendet die alte Liste aus. Ein leerer Name übernimmt den der alten Liste.
   - Mit „Fill it from a menu right away" geht es nach dem Anlegen direkt zum Menü-Import für die neue Liste.
   - Bei Listen mit tagesabhängigen Artikeln zeigt ein Badge, wie viele Artikel es am gewählten Datum gibt („4 on Monday“).
2. **Teilnehmer wählen Speisen** — Jeder Nutzer wählt Menüpositionen mit Mengen aus, und zwar aus dem Angebot des Wochentags der Bestellung (siehe *Tagesabhängige Menüs*), bei Artikeln mit Optionen pro Gericht auch die Auswahl bzw. Extras (siehe *Extras und Auswahl*). Die Auswahl wird als `UserOrderSelection` mit `SelectionItem`-Einträgen gespeichert.
3. **Als bestellt markieren** (ORDERED) — Wer telefonisch bestellt hat, bestätigt im Telefon-Dialog „Mark as Ordered“ und gibt einen Kontaktnamen an (vorbelegt mit dem eigenen Namen). Der angemeldete Nutzer wird als Anrufer gespeichert (`FoodOrder.caller`): Ab dann steht im Kopf der Bestellseite „Called in by …“ (neben „Created by“ und „Paid by“), und er wird mitbedankt (siehe *Danke sagen*). Wird die Bestellung wiedereröffnet, bleibt der Anrufer gespeichert, wird aber erst wieder angezeigt, wenn sie erneut bestellt oder geschlossen ist; wer sie danach als bestellt markiert, wird der neue Anrufer. Bestellungen, die vor dieser Version bestellt wurden, bekommen den Anrufer beim ersten Start einmalig aus ihrem Kontaktnamen (`DatabaseMigration.backfillCallers`): wenn er der Name genau eines Nutzers ist (ohne Groß-/Kleinschreibung und Leerzeichen am Rand), der am Bestelltag schon registriert war. „Otto (Tel. 42)“ und Kostenaufteilungen bleiben ohne Anrufer. Die Migration läuft nur, solange noch keine Bestellung einen Anrufer hat, damit spätere Umbenennungen oder Registrierungen keine alten Bestellungen umhängen. Nutzer sehen eine Warnung, wenn sie danach noch ihre Auswahl ändern.
4. **Bestellung schließen** (CLOSED) — Ersteller gibt optional das Gesamttrinkgeld **oder** den insgesamt bezahlten Betrag ein (das jeweils andere Feld wird berechnet: Trinkgeld = Gesamtbetrag − Bestellsumme) und kann „Paid By" sowie PayPal- und Wero-Link ergänzen oder korrigieren. Das Trinkgeld wird gleichmäßig auf alle Teilnehmer mit mindestens einem Artikel aufgeteilt.
5. **Zahlungen verwalten** — Nutzer markieren sich selbst als bezahlt; Ersteller kann Zahlungen bestätigen oder widerrufen. In „All Participants“ fällt bei geschlossenen oder archivierten Bestellungen auf, wer noch zahlen muss: hellrote Zeile mit rotem Balken links, Betrag in Rot und rotes Badge „UNPAID“ (`.participant-unpaid` in `dashboard.css`). Zeilen ohne Artikel bei einer normalen Bestellung schulden nichts und behalten das graue Badge, ebenso alle Zeilen, solange die Bestellung noch offen oder bestellt ist.
6. **Archivieren** (ARCHIVED) — Bestellung verschwindet aus dem Dashboard und landet im Archiv.

### Trinkgeldberechnung

```java
tipPerPerson = tipAmount / anzahl_teilnehmer_mit_items
// Rundung: HALF_UP auf 2 Nachkommastellen

// Nur Gesamtbetrag angegeben (totalAmount, ohne tipAmount):
tipAmount = totalAmount - summe_aller_auswahlen   // nur wenn >= 0
```

### Bestellart „Cost split" (SPLIT)

Eine Person kauft alles ein; es gibt keine Menüliste und keine Artikel. Nutzer melden sich per „I'm in" an (eine `UserOrderSelection` ohne `SelectionItem`s) und können sich, solange die Bestellung OPEN ist, wieder abmelden. Jede angemeldete Person ist zahlungspflichtiger Teilnehmer.

- **Beim Anlegen** ist der Gesamtbetrag (`splitTotal`) optional. Trinkgeld, Menüliste, Telefonbestellung und der Status ORDERED entfallen.
- **Solange offen** sehen Teilnehmer nur die Teilnehmerzahl und melden sich an. Nur der Ersteller sieht Beträge: den Gesamtbetrag und den *aktuellen Höchstbetrag* pro Person (sinkt mit jeder weiteren Anmeldung; auch auf seiner Dashboard-Kachel), ohne Gesamtbetrag einen Rechner: Preis pro Person × Teilnehmer = Gesamtbetrag. Endbetrag und Bezahlmöglichkeiten erscheinen für alle erst nach dem Schließen.
- **Beim Schließen** gibt der Ersteller entweder den Gesamtbetrag (`splitTotal`) oder einen Preis pro Person (`splitPerPerson`) ein; das jeweils andere Feld wird berechnet. Kommt nur `splitPerPerson` an, setzt der Server `splitTotal = splitPerPerson × teilnehmer`. Ohne Betrag wird nicht geschlossen.

```java
splitShare = splitTotal / anzahl_teilnehmer
// Rundung: UP auf 2 Nachkommastellen, damit die auslegende Person keine Cents verliert
```

### Tagesabhängige Menüs

Eine Menüliste kann Artikel enthalten, die es nur an bestimmten Wochentagen gibt – etwa ein Mittagstisch mit Schnitzel und Burger am Montag und Pizza am Dienstag. Die Wochentage werden pro Artikel beim Hinzufügen, Bearbeiten oder Importieren über die Knöpfe Mo–So gewählt; ist keiner gewählt, gibt es den Artikel jeden Tag.

- Die Bestellseite zeigt nur Artikel, die am **Wochentag des Bestelldatums** angeboten werden (`OrderController.buildOrderDetailModel` → `menuItems`), mit einem Badge „Tuesday menu“ neben der Überschrift, sobald die Liste tagesabhängige Artikel hat.
- Wird das Datum geändert, wechselt das Angebot automatisch. Artikel, die der Nutzer schon gewählt hat, bleiben für ihn sichtbar, damit sie beim nächsten Speichern nicht unbemerkt verschwinden: ganz vorne, als Karte mit gelbem Rahmen, dem Hinweis „Not on Wednesday's menu“ und „Normally only offered on Tue“.
- Der Ersteller sieht darunter aufklappbar „Not on Tuesday“ mit den übrigen Artikeln der Liste zum Bearbeiten oder Löschen.
- Telefonbestellung, Summen und Zahlungen rechnen weiter mit allen gewählten Artikeln.
- **Auswahl vom Menü eines anderen Tages** (gewählt, bevor sich das Datum oder die Tage des Artikels geändert haben; `offDayItemIds`, `offDayPicks`, `offDayPickers` im Model):
  - Solange die Bestellung offen oder bestellt ist, steht über der Zusammenfassung ein gelbes Banner „Not on Wednesday's menu“ mit jeder betroffenen Auswahl (wer, wie viele, was, an welchen Tagen; die eigene zuerst). Der Ersteller bekommt den Hinweis, vor dem Anruf beim Restaurant nachzufragen.
  - Im Telefon-Bestell-Popup erscheint dasselbe Banner; die betroffenen Zeilen sind gelb hinterlegt, mit Tag-Badge und „Picked by …“. Das Datum zeigt dort den Wochentag.
  - In „My Summary“, „All Participants“ und „Your Order“ trägt jede solche Zeile ein gelbes Badge wie „Tue only“ (Fragment `fragments/weekdays :: offDayTag`, Darstellung `daysTag`).
  - **Schon beim Ändern des Datums** (`order-edit.html`, offene oder bestellte Bestellung) erscheint unter dem Datumsfeld eine Warnung „Not on Thursday's menu“ mit allen Auswahlen, die es am Wochentag des gewählten Datums nicht gibt. Sie aktualisiert sich bei jeder Datumsänderung im Browser (die Auswahlen mit Tagen kommen als `dayPicks` aus `OrderController.editForm`, die Tage stehen in `data-days`); passt alles, verschwindet sie. Gespeichert wird trotzdem, die Warnung blockiert nichts.

### Öffnungszeiten

Ein Restaurant kann Öffnungszeiten haben: pro Wochentag bis zu drei Zeitspannen (`OpeningHours.MAX_RANGES_PER_DAY`, z. B. Mittag und Abend) und eine Notiz für das, was sie nicht sagen („Closed on public holidays“). Feiertage und Betriebsferien sind nicht abgebildet; dafür ist die Notiz da.

- **Eintragen** im Restaurant-Formular (`restaurant-edit.html`, Skript `js/opening-hours.js`): „+ Time range“ fügt einem Tag eine Spanne hinzu, × entfernt sie, „Same as Tue“ übernimmt die Zeiten des Vortags, „Remove all“ leert die Woche. Eine Spanne mit nur einer Uhrzeit oder zweimal derselben lässt sich nicht abschicken: Der Browser sagt warum, und der Server lehnt sie ebenfalls ab (`OpeningHours.fromForm`, Meldung über `RestaurantService.openingHours`). Spannen, die sich überschneiden oder berühren, werden zu einer; Sekunden fallen weg.
- **Gespeichert** in der Spalte `restaurant.opening_hours` als Text, Montag zuerst: `TUESDAY=11:30-14:30,17:30-22:00;WEDNESDAY=…` (`OpeningHours.format` / `parse`). Sobald irgendein Tag Zeiten hat, gilt ein Tag ohne als geschlossen. Ohne Zeiten (null) ist nichts bekannt: kein Status, keine Warnungen. Eine Spanne, die zu oder vor ihrem Beginn endet, geht über Mitternacht (`18:00-02:00`, am nächsten Tag bis 02:00 offen); `18:00-00:00` endet um Mitternacht.
- **Restaurant-Seite:** „Open now · until 14:30“, „Closed now · opens at 17:30“ oder „Closed today · opens tomorrow at 11:30“ (`OpeningHours.statusAt`). Ein Klick klappt die Woche auf: aufeinanderfolgende Tage mit gleichen Zeiten teilen sich eine Zeile („Tue–Fri“, „Sat, Sun“; `getLines`), die Zeile von heute fett, darunter die Notiz.
- **Bestellformular** (Anlegen und Bearbeiten): unter der Restaurantauswahl seine Zeiten am Wochentag des gewählten Datums („Open on Tuesday 11:30–14:30, 17:30–22:00“) oder in Gelb „Pizza Palace is closed on Mondays.“ Der Hinweis folgt Restaurant und Datum, wenn sie sich ändern; jede Option trägt die Woche als `data-hours` (Montag zuerst, getrennt durch `|`, leer für einen geschlossenen Tag: `OpeningHours.getDayLabels`). Er blockiert nichts.
- **Bestellseite,** solange die Bestellung offen oder bestellt ist: die Zeiten des Bestelltags neben dem Datum. Hat das Restaurant an diesem Wochentag geschlossen (`Restaurant.isClosedOn`), warnt ein gelbes Banner „Pizza Palace is closed on Mondays.“: Der Ersteller soll beim Restaurant nachfragen oder Datum bzw. Restaurant ändern, alle anderen beim Ersteller nachfragen.
- **Telefon-Bestell-Popup:** neben Nummern und Adresse die Zeiten des Bestelltags oder „Closed on Mondays“; am Bestelltag selbst zusätzlich „Open now, until 14:30“ oder „Closed now, opens at 17:30“ (`now` im Model); darunter die Notiz.
- **Wie spät es ist,** sagt die Uhr der Restaurants, nicht die des Servers: Die `Clock`-Bean aus `config/TimeConfig` läuft in der Zeitzone `yatta.time-zone` (Umgebungsvariable `YATTA_TIME_ZONE`, Standard `Europe/Berlin`). Ein Server auf UTC läge sonst im Winter eine, im Sommer zwei Stunden daneben und um Mitternacht sogar beim falschen Tag. Die Uhr des Browsers wird nicht verwendet; die Bestellformulare brauchen nur den Wochentag des gewählten Datums.

### Kategorien

Eine Menüliste lässt sich in Kategorien gliedern, etwa „Mittagsmenü“ und „Menu“ oder „Pizza“, „Pasta“, „Getränke“. Jede Kategorie kann einen Hinweis haben, der auf der Bestellung direkt unter ihrer Überschrift steht – typischerweise, wann es sie gibt („Mon–Fri 11:30–14:30 only“). Der Hinweis ist reiner Text; das Bestelldatum oder die Uhrzeit werden nicht dagegen geprüft.

- **Bestellseite:** Hat die Liste Kategorien, stehen die Artikel des Tages darunter gruppiert (`MenuSection.group`): Überschrift mit Anzahl, Hinweis farbig hinterlegt, Kategorien in ihrer Reihenfolge, Artikel ohne Kategorie zuletzt unter „Other items“. Kategorien ohne Artikel an diesem Tag entfallen. Eigene Auswahlen vom Menü eines anderen Tages stehen ohne Überschrift vor der ersten Kategorie (`MenuSection.dayMenu`, Abschnitt mit `offDay`), ohne Kategorien wie bisher vorne im Raster. Ab drei Abschnitten mit Überschrift gibt es oben Sprunglinks. Ohne Kategorien sieht die Seite aus wie bisher.
- **Verwalten** (nur der Ersteller der Liste): Knopf „Categories“ im Kopf der Liste öffnet ein Panel zum Anlegen, Umbenennen, Hinweis ändern, Verschieben (↑/↓) und Löschen. Löschen entfernt nur die Kategorie; ihre Artikel bleiben in der Liste. „Sort the items into categories“ zeigt alle Artikel der Liste (auch die anderer Wochentage) mit je einer Auswahl, um viele auf einmal einzusortieren.
- **Artikel:** „Add Item“ und die Bearbeiten-Seite haben eine Auswahl „Category“, sobald die Liste Kategorien hat.
- **Telefonbestellung:** Die Zeilen stehen in Kategorie-Reihenfolge, unter dem Namen steht die Kategorie (z. B. „Mittagsmenü“), damit am Telefon klar ist, von welcher Karte ein Gericht ist.
- Kategorien gehören zur Liste: Wer die Liste eines anderen für seine Bestellung nutzt, sieht die Gruppierung, kann sie aber nicht ändern. Höchstens 50 Kategorien pro Liste.

### Vorgeschlagene Gerichte

Das Restaurant hat ein Gericht, das auf der Liste fehlt, und wer die Liste angelegt hat, ist gerade nicht da: Alle anderen, die mitbestellen, können es auf die Liste setzen, solange die Bestellung **offen** ist („Suggest a dish“ neben „Select Your Items“; der Ersteller der Liste nimmt stattdessen „Add Item“).

- **Dialog:** Name und Preis (beide Pflicht), optional eine Beschreibung und, wenn die Liste Kategorien hat, eine Kategorie. „Put one in my order“ (vorausgewählt) legt eins davon in die eigene Bestellung. Das Gericht kommt für diese und spätere Bestellungen auf die Liste, an allen Tagen und ohne Optionen; der Ersteller der Liste kann es im Artikelformular verfeinern.
- **Nichts geht verloren:** Nach dem Vorschlagen lädt die Seite neu. Deshalb schickt der Dialog mit, was gerade auf der Seite ausgewählt ist (`carrySelection` plus die Felder des Auswahlformulars), und `OrderController.suggestItem` speichert das zuerst. Fehlt einem Gericht noch die Auswahl, schickt der Dialog nichts ab und das Auswahlformular zeigt die fehlende Auswahl an.
- **Prüfungen** (`OrderService.suggestItem`): Name getrimmt und auf 100 Zeichen gekürzt, Preis zwischen 0 € und 9.999,99 € (`checkSuggestion`); ein Gericht mit gleichem Namen (Groß-/Kleinschreibung und Leerzeichen egal) auf dem Menü des Bestelltags wird abgelehnt (`findOnMenu`), eins, das nur an anderen Tagen angeboten wird, darf vorgeschlagen werden. Nicht bei Cost splits, Bestellungen ohne Liste und sobald die Bestellung bestellt, geschlossen oder archiviert ist. Bei Fehlern öffnet sich der Dialog wieder mit dem Eingegebenen.
- **Anzeige:** Die Karte trägt „Suggested by Anna“ (bzw. „Suggested by you“, `.item-suggested-badge`, gestrichelter Rahmen in der Akzentfarbe des Themes). In der Telefonbestellung steht unter der Zeile „Suggested by Anna, check the price“. Nach dem Vorschlagen springt die Seite zur neuen Karte (`#item-<id>`), die kurz aufleuchtet.
- **Wieder entfernen** (`OrderService.mayRemoveSuggestion`): der Ersteller der Bestellung und wer es vorgeschlagen hat, über den Mülleimer auf der Karte (`/orders/{id}/suggestions/{itemId}/delete`). Solange die Bestellung offen ist, fliegt die eigene Auswahl davon in dieser Bestellung mit raus (`removeSuggestion`), etwa nach einem Tippfehler; hat es jemand anderes gewählt, in dieser oder einer anderen Bestellung, oder ist die Bestellung damit schon aufgegeben, bleibt es. Der Ersteller der Liste löscht vorgeschlagene Gerichte wie jeden anderen Artikel.
- **Übernehmen:** Der Ersteller der Liste übernimmt einen Vorschlag mit dem ✓-Button auf der Karte (`acceptSuggestion`): Das Badge verschwindet, und auf der Bestellseite kann es danach nur noch er löschen. Die versteckte Listen-Seite zeigt das Badge und den ✓-Button ebenfalls; die Bearbeiten-Seite zeigt, wer einen Artikel vorgeschlagen hat.
- **Datenbank:** Hibernate legt die Spalte `item.suggested_by_id` an; bestehende Artikel bleiben `null`, also eigene Artikel des Listen-Erstellers.

### Extras und Auswahl

Ein Artikel kann Optionen haben (`ItemOption`, im Artikelformular unter „Options“ als Zeilen aus Name und Preis). Ob der Artikel einen Grundpreis hat, entscheidet, was sie bedeuten:

| Artikel | Optionen sind | Pro Gericht | Beispiel |
|---------|---------------|-------------|----------|
| **mit** Grundpreis | Extras, Preis = Aufpreis | beliebig viele (auch keins) | Gemischter Salat €7, + Hähnchen €3, + Lachs €5 |
| **ohne** Grundpreis | Auswahl, Preis = voller Preis | genau eine (Pflicht) | Rot-Curry mit Reis: Hähnchen €11.50, Rind €13.50, Tofu €10.00 |

- **Bestellseite:** Unter dem Artikel stehen die Optionen mit Preisen; Artikel mit Auswahl zeigen „from €…“ (günstigste Option). Sobald eine Menge gesetzt ist, erscheint pro Gericht eine Zeile mit Knöpfen (Auswahl: Radio, Extras: Checkboxen) und dem Knopf „Comment“ (siehe *Kommentare pro Gericht*); jede Zeile lässt sich mit × einzeln entfernen. Fehlt bei einem Gericht die Auswahl, blockiert der Browser das Speichern und markiert die Zeile rot.
- **Formularfelder:** `qty_<item>` = Anzahl Gerichte, `opt_<item>_<n>` = gewählte Option(en) für Gericht `n` (ab 0), `comment_<item>_<n>` = Kommentar zu Gericht `n`. Der Server (`OrderService.saveSelection` → `linesFor`) prüft, dass Artikel ohne Grundpreis pro Gericht genau eine eigene Option haben (sonst `InvalidSelectionException`, Hinweis auf der Seite, nichts gespeichert), ignoriert Optionen anderer Artikel und fasst gleiche Gerichte zu einer Zeile mit Menge zusammen. Was gewählt war, steht beim Neuladen als JSON in `data-initial` (Model `itemUnits`).
- **Telefonbestellung:** `OrderService.getOrderLines` zählt gleiche Gerichte über alle Teilnehmer zusammen („2× Rot-Curry mit Reis (Hähnchen)“), in der Reihenfolge der Kategorien (siehe oben); jede Variante steht in einer eigenen Zeile mit Kategorie und ggf. „Picked by …“.
- **Bearbeiten:** Ohne Preis und ohne Optionen lässt sich ein Artikel nicht speichern (`OrderService.checkItem`). Wurde der Artikel schon bestellt, kann er nicht mehr zwischen „mit Grundpreis“ und „ohne“ wechseln, weil sich sonst die Preise bestehender Bestellungen ändern würden (Feld gesperrt; der Server lehnt es mit `InvalidItemException` ab). Bestellte Optionen lassen sich umbenennen und neu bepreisen, aber nicht entfernen (Schloss statt ×). Wie beim Grundpreis gelten Preisänderungen auch für bestehende Bestellungen und müssen deshalb bestätigt werden (siehe *Neue Preise für bestellte Artikel*).
- **Datenbank:** Die Tabellen `item_option` und `selection_item_option` legt Hibernate an; `DatabaseMigration` erlaubt `NULL` in `item.price` (und in `food_order.place_name`, da Bestellungen mit Restaurant keinen Namen haben müssen).
- Der Menü-Import erkennt keine Optionen; sie werden nach dem Import im Artikelformular ergänzt.

### Kommentare pro Gericht

Jedes Gericht einer Auswahl kann einen eigenen Kommentar für die Küche haben (`SelectionItem.comment`), z. B. drei Döner mit Kalbfleisch: der erste „ohne Zwiebeln“, der zweite „ohne Tomaten“, der dritte ohne Anmerkung.

- **Bestellseite:** Sobald eine Menge gesetzt ist, steht jedes Gericht in einer eigenen Zeile, auch bei Artikeln ohne Optionen. „Comment“ blendet das Eingabefeld ein; ein leer gelassenes Feld verschwindet beim Verlassen wieder. Kommentare werden beim Neuladen wieder eingesetzt (`itemUnits`: pro Gericht `{"o": [Options-IDs], "c": "Kommentar"}`).
- **Speichern:** `OrderController.saveSelection` baut pro Artikel eine Liste von `OrderService.Dish` (Options-IDs + Kommentar). `linesFor` fasst Gerichte mit gleichen Optionen **und** gleichem Kommentar (nach `normalizeComment`) zu einer Zeile zusammen; drei verschiedene Wünsche ergeben drei Zeilen mit Menge 1.
- **Anzeige:** Der Kommentar steht mit Sprechblase unter dem Gericht in „Your Order“, „My Summary“ und „All Participants“. In der Telefonbestellung ist er hervorgehoben (`.phone-order-comment`: fett, Rahmen in der Akzentfarbe des Themes), damit er beim Anruf nicht untergeht; die Kategorie darüber ist bewusst blass (`.phone-order-category`). `getOrderLines` zählt dort gleiche Gerichte mit gleichem Kommentar über alle Teilnehmer zusammen; Gerichte ohne Kommentar stehen vor denen mit.
- **Abgrenzung:** Notizen (siehe *Notizen*) gelten für die ganze Bestellung, Kommentare für ein einzelnes Gericht.

### Neue Preise für bestellte Artikel

Ändert sich der Preis eines Artikels oder einer Option, die schon jemand bestellt hat, ändern sich auch die Summen bestehender Bestellungen, die Zahlungen und die Statistik. Deshalb muss so eine Änderung bestätigt werden:

1. **Erkennen:** Im Formular tragen Grundpreis und bestellte Optionen ihren alten Preis in `data-original`. Weicht beim Speichern ein Betrag (auf den Cent) davon ab, hält das Skript in `item-edit.html` das Absenden an.
2. **Mit Blut unterschreiben:** Ein Dialog listet die geänderten Preise (alt → neu) und sagt, wie viele Gerichte in wie vielen Bestellungen betroffen sind, davon wie viele schon abgeschlossen (`OrderService.getItemUsage` → `ItemUsage`). „🩸 Sign“ wird erst aktiv, wenn der eigene Name im Unterschriftsfeld steht (Groß-/Kleinschreibung egal).
3. **Wirklich sicher?** Ein zweiter Dialog fragt noch einmal nach. Erst „Yes, I know what I'm doing“ setzt das versteckte Feld `priceChangeConfirmed=true` und speichert. „Save with the old prices“ setzt die alten Preise wieder ein und speichert den Rest.
4. **Server:** `OrderService.updateItem` prüft mit `changesOrderedPrices` (Grundpreis oder Preis einer bestellten Option per `compareTo` geändert) und lehnt ohne Bestätigung mit `InvalidItemException` ab. Umbenennen, neue Optionen und Preise nie bestellter Optionen brauchen keine Unterschrift.

### Menü-Import

Über „Import Menu“ in der Bestellung (oder die Checkbox beim Anlegen einer neuen Liste) liest der Ersteller eine Speisekarte ein:

1. **Quelle wählen** — PDF oder Foto hochladen (auf dem Handy direkt mit der Kamera) oder eine Webadresse angeben. Webseiten lädt `WebPageFetcher` serverseitig; nur öffentliche http(s)-Adressen, auch nach Weiterleitungen (localhost, private und link-lokale Netze werden abgelehnt), höchstens 20 MB. Verweist die Adresse auf ein PDF oder Bild, wird dieses gelesen; PDF-Links auf der Seite werden zum direkten Einlesen angeboten.
2. **Erkennen** (`MenuImportService`):
   - **Mit API-Key (`ANTHROPIC_API_KEY`)** liest `ClaudeMenuReader` die Karte mit Claude (Standardmodell `claude-opus-5-5`, Effort `medium`): PDFs werden als Dokument geschickt (auch gescannte), Fotos verkleinert als JPEG, Webseiten als Text. Die Antwort ist per Structured Output an das Schema `ScannedMenu` gebunden (Name mit Menünummer, Beschreibung, Preis, Wochentage, Abschnitt der Karte als Kategorie; Größen als eigene Einträge). Abschnitte kommen mit kurzem Namen ohne Datum („Mittagskarte KW 49“ → „Mittagskarte“), damit die Karte der nächsten Woche in derselben Kategorie landet, und mit dem Hinweis, der auf der Karte steht („Mo–Fr 11:30–14:30“). Die Anfrage wird gestreamt, damit lange Karten nicht in ein Timeout laufen. Lehnt ein Sicherheitsfilter die Anfrage ab, wiederholt die API sie dank `fallbacks: "default"` (Beta `server-side-fallback-2026-07-01`) auf dem empfohlenen Ausweichmodell; abschaltbar mit `yatta.menu-import.fallbacks=false`.
   - **Ohne API-Key** (oder wenn Claude nicht erreichbar ist) arbeitet `MenuTextParser`: Zeilen mit Preis am Ende („Pizza ...... 8,50 €“), Name und Preis in getrennten Zeilen, Beschreibungszeilen und Wochentags-Überschriften („Montag, 30.11.“, „Mo - Fr:“). Öffnungszeiten zählen nicht als Überschrift, eine einzelne Tagesüberschrift gilt nicht als Wochenkarte. Gescannte PDFs und Fotos brauchen den API-Key. Kategorien erkennt nur Claude.
3. **Prüfen** — Alle Treffer erscheinen als editierbare Zeilen (Häkchen, Name, Preis, Beschreibung, Kategorie, Wochentage). Zeilen ohne Preis und Artikel, die schon in der Liste stehen, sind nicht angehakt; eigene Zeilen lassen sich ergänzen. Das Kategoriefeld schlägt die Kategorien der Liste und die erkannten Abschnitte vor; „Category for all ticked“ + „Set“ setzt eine Kategorie für alle angehakten Zeilen (leer = keine), z. B. „Mittagsmenü“ für die neue Wochenkarte. Erkannte Abschnitte stehen oben mit ihrem Hinweis, der sich dort noch ändern lässt.
4. **Übernehmen** — Nur angehakte Zeilen mit Name und gültigem Preis werden über `OrderService.addItems` angelegt; die Bestellung zeigt danach, wie viele Artikel hinzugekommen sind. Die Kategorie einer Zeile ist die gleichnamige der Liste (ohne Groß-/Kleinschreibung) oder wird mit dem Hinweis des Abschnitts neu angelegt (`ItemCategoryService.findOrCreate`); eine vorhandene Kategorie ohne Hinweis bekommt ihn, ein vorhandener Hinweis bleibt.

### Speisekarte (Buch-Symbol)

Zu jeder Menüliste lässt sich die Original-Speisekarte des Restaurants hinterlegen, damit alle nachschauen und gegenprüfen können, ob Artikel und Preise bei uns stimmen.

- **Buch-Symbol** in der Kopfzeile der Bestellung (neben „Order“) mit der Anzahl der Einträge. Es öffnet einen Dialog mit allen Dateien und Links: PDFs mit PDF-Symbol, Bilder mit Vorschaubild, Links mit Globus; ein Klick öffnet sie in einem neuen Tab.
- **Hinzufügen und Entfernen** nur durch den Ersteller der Liste (im selben Dialog): mehrere PDFs/Bilder auf einmal hochladen (max. 20 MB pro Datei, höchstens 30 Einträge pro Liste) oder einen Link mit optionalem Titel eintragen. Ohne Einträge sehen andere das Symbol nicht.
- **Dateien** (`MenuAttachmentService`): Der Typ wird am Inhalt erkannt, nicht am Namen (PDF, JPEG, PNG, GIF, WebP). Gespeichert wird unter `uploads/menus/` mit zufälligem Namen und passender Endung, damit nichts anderes ausgeliefert wird. Dieselbe Datei wird über die SHA-256-Prüfsumme erkannt und nur einmal hinterlegt.
- **Links** nur mit http/https (`javascript:` u. ä. werden abgelehnt); ohne Schema wird `https://` ergänzt. Der Server ruft Links nicht auf, sie öffnen sich im Browser der Nutzer.
- **Menü-Import:** Häkchen „Also keep the file as the menu“ bzw. „… the address as a link“ (siehe oben).

**Wer darf was:** Auf der Bestellseite ändert Artikel und Speisekarte einer Liste nur der Ersteller der Liste. Wer eine fremde Liste für seine Bestellung wiederverwendet, sieht dort deshalb keine Knöpfe zum Hinzufügen, Bearbeiten, Importieren oder Hochladen – kann die Bestellung selbst aber weiter bearbeiten. Auf der versteckten Seite der Liste (siehe *Menülisten verwalten*) darf jeder jede Liste ändern; die Regel ist also eine Ordnung für die Bestellseite, kein Schutz.

**Wann:** Bearbeitet wird die Liste, solange die Bestellung `OPEN` oder `ORDERED` ist (`canEditList` = Ersteller der Liste und Bestellung aktiv). Eine geschlossene oder archivierte Bestellung zeigt nur noch „Your Order“ und nicht mehr die Artikel der Liste; dort gibt es deshalb auch kein Umbenennen, keine Kategorien, keinen Import, kein „Add Item“ und kein Hochladen oder Entfernen von Speisekarten. Die Speisekarte lässt sich weiter ansehen. Gepflegt wird die Liste über eine aktive Bestellung, die sie nutzt, oder über ihre versteckte Seite.

### Menülisten verwalten (versteckte Seite)

Eine Menüliste hängt an keiner Bestellung fest, wurde aber lange nur auf der Bestellseite gepflegt. Dafür gibt es zwei Seiten, die nicht im Menü stehen (nur nach Login, auf `/links` eingetragen). Die Seite einer Liste ist von der Restaurantseite `/restaurants` aus verlinkt, die Übersicht nur über „All Item Lists“ auf der Seite einer Liste:

- **Übersicht `/orders/itemlists`:** alle Listen nach Restaurant (nach Standort und Name), innerhalb eines Restaurants neueste zuerst, mit Ersteller, Zahl der Artikel, Kategorien und Speisekarten-Einträge, Nutzung („3 orders, last 05 Dec 2026“ aus `OrderService.getItemListUsage`) und dem Sichtbarkeitsschalter. Name und Stift öffnen die Liste. Listen ohne Restaurant stehen zuerst unter „No restaurant yet“, jede mit Restaurantauswahl und „Assign“; ein gelber Hinweis zählt sie. Die Auswahl zeigt schon das Restaurant, bei dem alle Bestellungen der Liste waren (`RestaurantService.suggestFor(ItemList)`; Bestellungen aus der Zeit vor den Restaurants zählen nach dem eingetippten Ort), und nichts, wenn das unklar ist.
- **Seite einer Liste `/orders/itemlists/{listId}`** (`itemlist-edit.html`): links alle Artikel der Liste, ohne Filter nach Wochentag, nach Kategorie gruppiert wie auf der Bestellung (`MenuSection.group`), mit Preis, Beschreibung, Optionen, Tagen und Knöpfen zum Bearbeiten und Löschen. Bestellte Artikel tragen „ordered“ und ein Schloss statt des Papierkorbs (`OrderService.getOrderedItemIds`). Darüber „Categories“, „Import Menu“ und „Add Item“. Das Restaurant im Kopf führt zurück zur Restaurantseite, gefiltert nach seinem Standort. Rechts Name, Restaurant (Auswahl mit „Save“, bei einer Liste ohne Restaurant „Assign“ mit dem Vorschlag), Sichtbarkeit, „Copy“, die Speisekarte und die Bestellungen, die die Liste nutzen (die zehn neuesten, verlinkt, mit Status; „at another restaurant“ bei Bestellungen, die vom Restaurant der Liste weg verschoben wurden).
- **Wer:** Jeder darf hier jede Liste bearbeiten, nicht nur die eigenen. Ein Hinweis oben erinnert daran, dass Änderungen für alle Bestellungen mit dieser Liste gelten, auch für geschlossene.
- **Technik:** Die Formulare sind dieselben wie auf der Bestellseite (`fragments/list-editor.html`: `addItemForm`, `categoryPanel`, `menuFiles`) und gehen an dieselben Controller, nur ohne `orderId`. Daran erkennt `ItemListAccess`, dass der Ersteller nicht geprüft wird, und `ItemListAccess.back` führt zurück zur Seite der Liste (Kategorien mit `#categories`, Speisekarte mit `#menu`). Auch „Edit“ eines Artikels und der Menü-Import kehren ohne `orderId` hierher zurück.

### Liste kopieren (neue Preise)

Bestellungen haben keine eigene Kopie der Artikel: Eine Preisänderung gilt für jede Bestellung mit der Liste, auch für geschlossene (siehe *Neue Preise für bestellte Artikel*). Ändert ein Restaurant seine Preise, kommen die neuen deshalb in eine Kopie der Liste, und neue Bestellungen nutzen die Kopie.

- **Wo:** im Bestellformular („Create new item list“ → „Start with: A copy of …“), damit wer die nächste Bestellung anlegt, die neuen Preise gleich übernehmen kann, oder auf der versteckten Seite der Liste („Copy“).
- **Was** (`ItemListCopyService.copy`): die Kategorien (Name, Hinweis, Position), jeder Artikel mit Preis, Beschreibung, Bild, Wochentagen, Kategorie und Optionen (Name, Preis, Position) und die Speisekarte. Speisekarten-Dateien werden als neue Dateien kopiert (`MenuAttachmentService.copyAll`), weil Löschen eines Eintrags seine Datei löscht; Links werden übernommen; wer einen Eintrag wann hinzugefügt hat, bleibt; Dateien, die auf der Platte fehlen, entfallen. Bilder der Artikel werden geteilt, da Löschen eines Artikels nie sein Bild löscht. Vorgeschlagene Gerichte bleiben Vorschläge, außer der Vorschlag stammt vom Ersteller der Kopie.
- **Wer:** Wer kopiert, ist Ersteller der Kopie und kann sie gleich auf der Bestellseite ändern; in der Kopie ist noch nichts bestellt, neue Preise brauchen also keine Unterschrift. Die Kopie gehört dem Restaurant der alten Liste (im Bestellformular: dem der Bestellung).
- **Die alte Liste** bleibt, wie sie ist. Standardmäßig wird sie für neue Bestellungen ausgeblendet (`hideCopiedList` bzw. `hideSource`); die Bestellungen, die sie nutzen, behalten sie.

### Bestellungen und ihre Listen verschieben

Eine Liste gehört zu einem Restaurant, und die Liste einer Bestellung sollte die ihres Restaurants sein. Wechselt eine Bestellung das Restaurant (Bearbeiten-Formular, `/restaurants/assign`), prüft `RestaurantService.moveListAlong` ihre Liste: Sind alle Bestellungen, die sie nutzen (und ein Restaurant haben), jetzt bei einem anderen Restaurant, wandert die Liste mit, z. B. eine Liste, die zu einer Bestellung mit falsch gewähltem Restaurant angelegt wurde. Eine Liste, die andere Bestellungen bei ihrem Restaurant noch nutzen, bleibt, und die Bestellseite weist darauf hin („The item list … stays with …“); die Seite der Liste markiert die Bestellung mit „at another restaurant“. Listen ohne Restaurant werden nie automatisch zugeordnet.

### Notizen

Jeder Nutzer kann zu jeder Bestellung eine Notiz schreiben, egal ob er teilnimmt und in welchem Status die Bestellung ist (auch geschlossen oder archiviert). Die Checkbox „Public“ steuert, wer sie sieht: angehakt alle, sonst nur der Verfasser (Standard). Auch der Ersteller der Bestellung sieht fremde private Notizen nicht.

- **Bestelldetail:** Karte „Notes“ rechts über „All Participants“. Die eigene Notiz steht oben („You“, mit „Edit“), darunter die öffentlichen Notizen der anderen in der Reihenfolge, in der sie zuerst geschrieben wurden. Jede trägt ein Abzeichen „Public“ oder „Only you“ und die Zeit der letzten Änderung. Hinzufügen und Bearbeiten laufen über dasselbe aufklappbare Formular; wer den Text leert und speichert, löscht die Notiz (ebenso der Knopf „Delete“). Nach dem Speichern springt die Seite zu `#notes`.
- **Telefonbestellung:** Der Dialog „Order at …“ listet unter der Artikeltabelle alle Notizen, die der Nutzer sehen darf (die eigene private mit Schloss), damit z. B. „ohne Zwiebeln“ beim Anrufen nicht untergeht.
- **Dashboard:** Neben der Teilnehmerzahl zeigt ein Notizsymbol, wie viele Notizen der Nutzer in der Bestellung sehen darf.

Die Sichtbarkeit prüft `OrderNoteService` serverseitig (`OrderNote.isVisibleTo`); private Notizen anderer gelangen gar nicht erst ins Template. Der Text wird beim Speichern getrimmt, Zeilenumbrüche werden auf `\n` vereinheitlicht und auf 1000 Zeichen gekürzt.

---

## 8. Zahlungsabwicklung

Unterstützte Zahlungsmethoden (`PaymentMethod`-Enum):

| Methode | Beschreibung                               |
|---------|--------------------------------------------|
| CASH    | Barzahlung                                 |
| PAYPAL  | Zahlung via PayPal.me-Link des Erstellers  |
| WERO    | Zahlung via Wero-Link des Erstellers       |

**Bezahlt-Status:** Eine Auswahl gilt als bezahlt, wenn `paid == true` (Selbstmarkierung) **oder** `markedPaidByOwner == true` (vom Ersteller bestätigt).

**Dashboard-Anzeige:**
- **Für den Ersteller:** Rote Warnung mit Anzahl und Summe offener Zahlungen
- **Für andere Nutzer:** Graue Info-Box mit offenen Beträgen in der Bestellung
- **Für alle:** Ist ein Bezahler (`paidByName`) eingetragen, zeigt die Kachel „Paid by <Name>“ unter dem Ersteller

### Ka-ching! beim Bezahlen (ein Witz)

Wer sein Essen bezahlt, bekommt auf der Bestellseite eine kleine Show:
- **Öffnen des PayPal- oder Wero-Dialogs** schaltet die App in den **Money-Look** (`?theme=money`, siehe „Saisonale Looks“, nur per Link) – als Vorschau für diesen Tab, an Ort und Stelle ohne Neuladen: geldgrüne Menüleiste mit Goldmünzen, Goldmünzen-Avatare, herabfallende Münzen und Scheine, ein Goldrahmen um den Dialog, und das Badge mit dem offenen Betrag wird golden und pulsiert. 3 Sekunden später kommt ein Besucher (geflügelte Geldscheine, ein Sparschwein, …). Wer den Dialog ohne Zahlung schließt, behält den Look – als Erinnerung –, bis der Tab geschlossen oder die Zahlung bestätigt wird.
- **Bestätigen der Zahlung** („✓ Yes, I paid!“ im Dialog oder der **Cash**-Knopf) spielt vor dem Absenden eine kurze Show:
  - *PayPal / Wero:* Münzen und Geldscheine schießen aus dem Knopf und fallen wieder herunter.
  - *Cash:* Der Knopf hüpft wie ein Jackpot, ein Schwall Goldmünzen springt in hohen Bögen heraus und landet als Haufen unten am Bildschirmrand unter dem Knopf, jede Münze mit einem kleinen Aufprall-Hüpfer.
  - Beide: „Ka-ching!“ steigt aus dem Knopf auf, ein roter PAID-Stempel knallt auf den Bildschirm (Dialog bzw. Seite wackeln vom Schlag) mit einem zufälligen Spruch darunter („Lunch karma +1“, „Cash is king.“, …), und das Badge mit dem offenen Betrag in der Menüleiste dreht sich wie eine Münze und verschwindet (die nächste Seite zeigt, was gegebenenfalls noch offen ist). Danach geht das Formular wie gewohnt ab – nach 1,7 s, bei Bar nach 2,4 s; die Zahlung wird genau wie vorher gespeichert. Ein zweiter Klick während der Show bewirkt nichts.
  - Das Absenden beendet die Money-Vorschau, die Seite nach der Zahlung zeigt also wieder den gewohnten Look (in einer Saison den Saison-Look).
- Bei „Bewegung reduzieren“ im Betriebssystem gibt es keine Show, das Formular geht sofort ab; der Money-Look schaltet sich trotzdem ein, nur bewegt sich nichts.
- Markup in `order-detail.html`: `data-yy-preview-on-open="money"` an den beiden Bezahldialogen (in `theme.js` über Bootstraps `show.bs.modal` ausgewertet), `data-yy-preview-end="money"` und `data-yy-kaching` (`="cash"` am Cash-Knopf) an den drei Formularen, mit denen man den eigenen Anteil als bezahlt markiert. Die Show steckt in `static/js/kaching.js` und `static/css/kaching.css`, die nur die Bestellseite lädt. Die Knöpfe des Erstellers, mit denen er andere als bezahlt markiert, haben keine Show.

### Offene Beträge in der Menüleiste

Schuldet ein Nutzer noch Geld, steht neben seinem Namen in der Menüleiste (Dashboard, Bestelldetail, Archiv, Kontakte) ein rotes Badge mit dem offenen Gesamtbetrag. So wird er auch dann erinnert, wenn er nur über einen geteilten Link auf eine neue Bestellung kommt. Ein Klick auf Name oder Badge führt zur persönlichen Übersicht (`/`), die unter „Still to pay“ jede offene Bestellung mit Betrag und Empfänger auflistet und auf die Bestellung verlinkt.

Gezählt wird jede Teilnahme (`isParticipant`, also auch Cost splits), die
- zu einer Bestellung im Status **CLOSED** gehört (archivierte zählen nicht, dort kann man sich nicht mehr selbst als bezahlt markieren),
- weder selbst als bezahlt markiert noch vom Ersteller bestätigt ist und
- nicht dem Empfänger selbst gehört. Empfänger ist der Bezahler (`paidByName`, ohne Beachtung der Groß-/Kleinschreibung), ohne eingetragenen Bezahler der Ersteller.

Betrag je Bestellung = eigene Artikel + Trinkgeldanteil bzw. Kostenanteil (`OrderService.getOpenDebts`). Die Kacheln „Open payments“ und „Amount due“ auf der Übersicht und die gleichnamigen Spalten unter `/users` nutzen dieselbe Berechnung. Der `OpenDebtInterceptor` legt `openDebts` und `openDebtTotal` in das Model jeder Seite, die einen `user` enthält. Das Badge selbst ist das Fragment `fragments/open-debt-badge.html`.

### Zahlungsrechner (Dashboard)

Der Knopf „Calculator“ neben „New Order“ öffnet ein Pop-up, das Zahlungen aus Bestellungen auflistet und zusammenrechnet – etwa wenn jemand Geld per PayPal über eine andere Person einsammelt und diese den Betrag bar weitergibt. Alternativ öffnen es das Tastenkürzel **Alt+C** (Mac: **⌥C**) auf dem Dashboard und der Link `/orders/dashboard?calculator` (der Parameter übersteht beide Login-Schritte und wird danach aus der Adressleiste entfernt). Ein kurzer Hinweis oben im Pop-up erklärt den Zweck. Der Rechner ändert keine Daten und steht allen Nutzern zur Verfügung.

- **Zahlungen:** jede Teilnahme (`isParticipant`), die selbst als bezahlt markiert oder vom Ersteller bestätigt ist, in Bestellungen jedes Status. Archivierte Bestellungen sind standardmäßig ausgeblendet (siehe Filter *Archive*). Betrag = eigene Artikel + Trinkgeld- bzw. Kostenanteil (`getPerPersonCharge`). Gruppiert nach Bestellung (neueste zuerst) mit Ort, Datum, Ersteller und – falls abweichend – Bezahler; jede Zeile zeigt Teilnehmer, Zahlungsart und Betrag.
- **Noch nicht bezahlt** (optional, siehe Filter *Unpaid*): Teilnahmen an Bestellungen im Status CLOSED, die weder selbst als bezahlt markiert noch vom Ersteller bestätigt sind – nach denselben Regeln wie `getOpenDebts`, also ohne den Empfänger selbst. Die eigenen offenen Beträge des Betrachters fehlen hier, sie stehen unter *Eigene Schulden*; ebenso Beträge, die andere dem Betrachter schulden (er ist Empfänger), sie stehen unter *Was andere mir schulden*. Sonst würden sie doppelt zählen. Sie erscheinen als Zeilen mit „Not paid yet“ und zählen wie Zahlungen zur Summe.
- **Filter** (Mehrfachauswahl; keine Auswahl = keine Einschränkung; verschiedene Filter gelten zusammen):
  - *Paid by:* Empfänger des Geldes (`OrderService.getPayee`: `paidByName`, sonst der Ersteller; ohne Beachtung der Groß-/Kleinschreibung)
  - *Payment type:* PayPal, Wero, Cash (bei alten Datensätzen ohne Zahlungsart zusätzlich „Not specified“)
  - *PayPal link / Wero link:* die Links der Bestellungen. Ist mindestens ein Link gewählt, zählen nur Zahlungen, die über einen gewählten Link liefen – PayPal-Zahlungen über den PayPal-Link der Bestellung, Wero-Zahlungen über den Wero-Link. Barzahlungen fallen dann heraus.
  - *Order date:* von/bis
  - *Unpaid:* Schalter „Include amounts not paid yet“, standardmäßig aus. Für noch nicht bezahlte Beträge ist die Zahlungsart unbekannt: Der Filter *Payment type* gilt für sie nicht, die Link-Filter vergleichen mit dem PayPal- bzw. Wero-Link der Bestellung.
  - *Archive:* Schalter „Include archived orders“, standardmäßig aus. Solange er aus ist, nennt die Liste die Zahl der ausgeblendeten Zahlungen aus archivierten Bestellungen, und Filter-Chips, die nur aus archivierten Bestellungen stammen, werden nicht angeboten.
- **Abwählen:** Ganze Bestellungen (Checkbox im Kopf, halb gesetzt bei teilweiser Auswahl) oder einzelne Zahlungen lassen sich abwählen; die Summe aktualisiert sich sofort. „Select all“/„Select none“ betreffen die gerade sichtbaren Zahlungen.
- **Eigene Schulden** (optional, Schalter „Add my open debts“): die offenen Beträge aus `getOpenDebts` (dieselben wie im roten Badge), einzeln abwählbar; bei gesetztem „Paid by“-Filter nur die an diese Empfänger. Sie werden zur Summe addiert – wer Geld für jemanden eingesammelt hat und es bar weitergibt, zahlt so die eigenen Schulden bei dieser Person gleich mit.
- **Was andere mir schulden** (optional, Schalter „Subtract what others owe me“): noch nicht bezahlte Teilnahmen anderer an Bestellungen im Status CLOSED, bei denen der Betrachter Empfänger ist (`getPayee`), einzeln abwählbar. Bei gesetztem „Paid by“-Filter zählen nur die Beträge der gewählten Personen – hier ist der Schuldner gemeint, nicht der Empfänger. So stehen bei „Paid by: Max“ die eigenen Schulden bei Max (+) und Max' Schulden beim Betrachter (−) in derselben Rechnung. Die Beträge werden von der Summe abgezogen; solange der Schalter an ist, erscheinen die Schuldner auch als „Paid by“-Chips.
- **Adjustment (±):** freier Betrag, z. B. bereits bar übergebenes Geld (negativ), mit optionaler Notiz (max. 80 Zeichen, z. B. „cash handed over on Friday“). Die Notiz steht kursiv neben „Adjustment“ in der Fußzeile (bei Platzmangel gekürzt) und in der geteilten Zusammenfassung; ohne Betrag erscheint sie nirgends. Wie der Betrag bleibt sie nur, solange die Seite offen ist.
- **Ergebnis:** Payments + Not paid yet + My debts − Owed to me ± Adjustment = Total (negativ in Rot), fest am unteren Rand des Pop-ups. Darunter steht in Worten, wer wen bezahlt, mit dem Betrag ohne Vorzeichen: „You pay Nik“ (Summe positiv) bzw. „Nik pays you“ (negativ); bei 0 fehlt die Zeile. Der Name ist die eine Person hinter allem Angehakten (`counterpart`): Empfänger der Zahlungen (`paidBy`), Empfänger der eigenen Schulden, Schuldner bei „Owed to me“. Sind das mehrere Personen oder ist es der Betrachter selbst (Zahlungen für eigene Bestellungen gibt man an niemanden weiter), fehlt der Name: „You pay“ bzw. „You get“. Mit einem „Paid by“-Filter auf eine Person ist er immer eindeutig.
- **Teilen:** Der Knopf „Share“ im Kopf des Pop-ups (deaktiviert, solange nichts angehakt und kein Adjustment eingetragen ist) schaltet auf eine Vorschau einer kurzen Zusammenfassung für die Person, die das Geld bekommt; der Pfeil neben dem Titel führt zurück zur Liste. Die Zusammenfassung enthält nur, was angehakt ist: „Orders“ (Ort, Datum und Betrag je Bestellung; mit „With people“ zusätzlich je Teilnehmer eine Zeile mit Zahlungsart bzw. „not paid yet“, mit „Orders only“ nur die Zahl der Personen), „My debts“ (… · to *Empfänger*) und „Owed to me“ (… · from *Schuldner*), wenn ihre Schalter an sind, die Bestandteile der Summe (nur bei mehr als einem, das Adjustment immer, mit seiner Notiz – passt sie nicht in die Zeile, umgebrochen darunter, höchstens zwei Zeilen), die Summe und darunter hervorgehoben, wer wen bezahlt („Paul pays Nik €49.45“, „Nik pays Paul €9.40“, ohne eindeutige Person „Paul pays …“/„Paul gets …“, bei 0 „Nothing to pay“). Oben stehen, von wem sie ist (Name des Betrachters), und das Datum; Filter, Links, Checkboxen, Ersteller und abgewählte Zeilen fehlen. Aktionen, jeweils nur, wenn der Browser sie kann: *Share…* (Web Share API mit der PNG-Datei, z. B. auf dem Handy in einen Messenger), *Copy image* (Clipboard API; auf Touch-Geräten mit Teilen ausgeblendet, das Teilen-Menü kann selbst kopieren), *Save image* (Download `payment-summary-<Datum>.png`) und *Copy text* (dieselbe Zusammenfassung als Text; ohne Clipboard API, etwa über reines HTTP, über ein verstecktes Textfeld). Schließen des Pop-ups führt zurück zur Liste.

Technik: Das Pop-up ist das Fragment `fragments/payment-calculator.html`, die Logik steckt in `static/js/payment-calculator.js`. Bei jedem Öffnen lädt es `GET /orders/payment-calculator/data` (`PaymentCalculatorService`; Beträge in Cent, damit der Browser ohne Rundungsfehler rechnet); gefiltert und summiert wird im Browser. Filter und Schalter merkt sich der Browser in `localStorage` (`yy-payment-calculator`), abgewählte Zahlungen nur, solange die Seite offen ist. Auf dem Handy ist der Filterbereich anfangs eingeklappt; ein Badge zeigt die Zahl aktiver Filter.

Fußzeile und geteilte Zusammenfassung holen ihre Zahlen beide aus `collect()` und zeigen so immer dieselbe Summe. Die Zusammenfassung zeichnet der Browser auf ein Canvas (`paintSummary`, 560 CSS-Pixel breit in doppelter Auflösung, immer hell, egal welcher Look aktiv ist, mit einem Ausschnitt aus `logo.png`; sehr lange Listen werden mit geringerer Auflösung gezeichnet, damit das Canvas unter dem Größenlimit von Safari auf dem Handy bleibt) und hält sie schon vor dem Klick als PNG-`Blob` bereit, weil Safari nur direkt im Klick teilt. Kein Server, keine Bibliothek. Die Wahl „With people“/„Orders only“ steht im selben `localStorage`-Eintrag (`shareDetail`). Den Namen des Betrachters liefert das Attribut `data-user` am Pop-up.

### Letzte Transaktionen (versteckte Seite)

Bei vielen offenen Bestellungen verliert man leicht den Überblick, wer etwas als bezahlt markiert hat – und eine Markierung heißt nicht, dass das Geld wirklich angekommen ist. Die Seite `/orders/last-transactions` (nirgends verlinkt, nur nach Login) listet deshalb jede Bezahlt-Markierung und jede Rücknahme mit Zeitpunkt, damit der Empfänger sie mit PayPal, Wero oder der Barkasse abgleichen kann. Kam das Geld nicht an, öffnet man über den Link die Bestellung und nimmt die Markierung dort zurück („Unmark paid“). Die Seite selbst ändert keine Daten und steht allen Nutzern zur Verfügung.

- **Liste:** alle `PaymentEvent`s des gewählten Zeitraums, neueste zuerst: Zeitpunkt, Teilnehmer → Empfänger, Bestellung (verlinkt), Betrag, Zahlungsart und Status „Marked paid“ bzw. „Taken back“ mit der Person, die geklickt hat („(owner)“ = Ersteller). Eine Markierung, die später zurückgenommen wurde, ist ausgegraut, der Betrag durchgestrichen, dazu der Hinweis „taken back later“.
- **Nicht gelistet:** Anteile des Empfängers selbst – niemand bezahlt sich selbst (wie bei `getOpenDebts`).
- **Filter** (GET-Parameter, wirken sofort beim Ändern): *Period* (7, 30 – Standard –, 90 Tage, 12 Monate, alles), *Paid to* (Empfänger, ohne Beachtung der Groß-/Kleinschreibung; der eigene Name trägt „(me)“), *Payment type*. Ungültige Werte werden ignoriert.
- **Summen:** Zahl und Summe der Markierungen in der Liste, die noch bestehen, insgesamt und je Zahlungsart – zum Vergleich mit dem PayPal- bzw. Wero-Verlauf.
- **„Marked as paid earlier“:** Markierungen von vor Einführung der Seite haben keinen Zeitpunkt. Bezahlte Teilnahmen ohne ein einziges `PaymentEvent` stehen deshalb in einem eigenen Abschnitt darunter, solange ihre Bestellung den Status CLOSED hat. *Paid to* und *Payment type* gelten auch hier, *Period* nicht.

Technik: Die Daten liefert `TransactionService` (nur lesend), die Seite ist `last-transactions.html`; die Badges der Zahlungsarten kommen aus `fragments/payment-method.html`. Auf dem Handy wandern Zahlungsart und Status in die Nachbarzellen, damit die Tabelle nicht seitlich scrollt.

### Bestenliste (versteckte Seite)

Wer hat am meisten ausgegeben, wer die meisten Broiler gegessen? Die Seite `/leaderboard` (nirgends verlinkt, steht in `links.html`, nur nach Login) rankt alle Personen nach einer Kennzahl, gefiltert nach Zeitraum, Standort, Restaurants und Gerichten. Sie ändert keine Daten und steht allen Nutzern zur Verfügung.

- **Standard:** keine Filter, Zeitraum = aktuelles Jahr (1.1.–31.12.), sortiert nach „Money spent“, die meisten zuerst.
- **Zeitraum:** von/bis als Datumsfelder, dazu die Knöpfe *This year*, *Last year*, *Last 30 days* und *All time* (ab der ersten Bestellung überhaupt). **Das Enddatum zählt immer mit**, daneben steht dazu ein Hinweis („Both days count“), ebenso am Chip des Zeitraums („end date included“). Vertauschte Daten werden getauscht, und ein Hinweis sagt das.
- **Standort:** Kassel oder Frankfurt (sonst alle).
- **Restaurants:** Mehrfachauswahl mit Suche; angeboten werden die Restaurants des gewählten Standorts mit Bestellungen im Zeitraum, mit Zahl der Bestellungen und Standort. Restaurants werden über den Namen zusammengefasst (ohne Beachtung der Groß-/Kleinschreibung), Bestellungen ohne Restaurant über den eingetippten Ort.
- **Gerichte:** Mehrfachauswahl mit Suche; Gerichte mit gleichem Namen zählen über Restaurants und Menülisten hinweg zusammen, die Liste zeigt die Menge und die Restaurants, aus denen sie kamen. Darüber zwei Gruppen „From every restaurant“: *All broilers* und *All fries* (siehe `DishGroup` unten). Wer ein Gericht wählt, bekommt die Sortierung „Dishes“, sofern die Sortierung nicht selbst gewählt wurde.
- **Rank by:** *Money spent*, *Dishes* (Menge), *Orders joined*, *Ø per order*, *Tip* (eigener Trinkgeldanteil; nicht mit Gerichtsfilter), jeweils *Most first* oder *Fewest first*. Auch die Spaltenköpfe der Tabelle sortieren (zweiter Klick dreht die Richtung um).
- **Ab wann die Daten gelten:** Liegt die erste gezählte Bestellung nach dem Beginn des Zeitraums, sagt ein Hinweis das: „With these filters the data only starts in March 2026. The first order that counts is from …“. Unter den Filtern steht immer, von wann bis wann die gezählten Bestellungen reichen, mit Zahl der Bestellungen und Personen.
- **Darstellung:** Siegertreppchen für die Top 3 (Gleichstand = gleicher Platz, Zählung 1, 1, 3), ab vier Personen zusätzlich ein Balkendiagramm aller Personen (eine Farbe, Wert am Balkenende, eigene Farbe im Dark Mode), darunter die Tabelle mit allen Kennzahlen, Lieblingsgericht und erster/letzter Bestellung. Die eigene Zeile ist markiert. Aktive Filter stehen als Chips über dem Ergebnis; das × am Chip entfernt den Filter.
- **Als Link teilen:** Alle Filter, Zeitraum und Sortierung stehen in der URL. Die Seite schreibt die Adresse beim Laden in eine einheitliche Form um (`history.replaceState`, z. B. `?from=2026-01-01&to=2026-12-31&location=kassel&group=broiler`); „Copy link“ kopiert sie (ohne Clipboard API erscheint ein Textfeld zum Kopieren). Die Parameter stehen in der Routentabelle oben und auf `/links`.
- **Export:** Das Menü „Export“ lädt genau die aktuelle Ansicht herunter: *Excel* (`.xlsx` mit den Blättern Leaderboard, Orders, Dishes und Filters), *CSV* und *JSON* jeweils für die Bestenliste, die einzelnen Teilnahmen („Orders“) oder die einzelnen Gerichte („Dishes“). Zeitraum, Standort, Filter und Sortierung stehen im Dateinamen (`yatta-yam-yam-leaderboard_2026-01-01_2026-12-31_kassel_broilers_by-dishes.csv`) und in der Datei: im JSON unter `filters` und `data`, im Excel im Blatt *Filters*, mit erster und letzter gezählter Bestellung, dem Link zur Ansicht und der Zählregel. CSV: UTF-8 mit BOM, Komma, Beträge als `12.50`, Zellen, die mit `=`, `+`, `-` oder `@` beginnen, bekommen ein `'` davor (keine Formeln in Excel).

**Was zählt** (`LeaderboardService`): wie bei Wrapped Bestellungen im Status CLOSED oder ARCHIVED mit Datum im Zeitraum, und je Bestellung die Teilnehmer nach `OrderService.isParticipant`.

| Kennzahl | Ohne Gerichtsfilter | Mit Gerichtsfilter |
|----------|---------------------|--------------------|
| Money spent | eigene Artikel + `getPerPersonCharge` (Trinkgeld- bzw. Kostenanteil), bezahlt oder nicht | nur die Zeilen der gewählten Gerichte, ohne Trinkgeld |
| Dishes | Summe der eigenen Artikelmengen | Menge der gewählten Gerichte |
| Orders joined | Teilnahmen | Teilnahmen mit mindestens einem gewählten Gericht |
| Ø per order | Money spent ÷ Orders joined | ebenso |
| Tip | Summe der eigenen Trinkgeldanteile | – |

Bei Gleichstand stehen die Namen alphabetisch. Mit Gerichtsfilter fehlen Personen, die keins der Gerichte hatten.

**Broiler und Pommes erkennen** (`DishGroup`): Es gibt kein Feld „ist ein Broiler“, die Gruppen erkennen Gerichte am Namen des Artikels und an den gewählten Optionen. Verglichen wird kleingeschrieben, mit ä/ö/ü/ß als ae/oe/ue/ss und ½ als 1/2; was nach „ohne“, „statt“, „no“, „without“ … steht, zählt nicht („Salat ohne Pommes“ ist kein Pommes-Gericht).

- *Broiler:* „Broiler“, „Hendl“, „Grillhähnchen“, „Brathähnchen“, „Grillhuhn“ … im Namen oder einer Option; ein Artikel, der nur „Hähnchen“ heißt; oder „Hähnchen“/„Huhn“/„Chicken“ zusammen mit „½“, „halb…“, „ganz…“, „half“ oder „whole“ (im Namen oder einer Option). „Chicken Nuggets“ oder „Hähnchen-Döner“ zählen nicht.
- *Pommes:* „Pommes“, „Fritten“, „Frites“ oder „Fries“ im Namen oder einer Option („Currywurst mit Pommes“, Beilage „Pommes“).

Gezählt wird die Menge der Zeile. Heißen die Gerichte anders, gehören die Wörter in `DishGroup`.

Technik: `LeaderboardController` (Seite und Export), `LeaderboardService` (Filter parsen und als URL schreiben, Daten laden, ranken; nur lesend), `LeaderboardExport` (CSV, JSON und XLSX ohne Bibliothek: das XLSX ist ein von Hand geschriebenes Office-Open-XML-ZIP), `Ranking` (Platzierung mit Gleichstand, auch für Wrapped), `DishGroup`. Seite `leaderboard.html`, Styles `static/css/leaderboard.css`, Skript `static/js/leaderboard.js` (Adresse vereinheitlichen, Link kopieren, Suche in den Auswahllisten). Die Filter sind ein normales GET-Formular; die Auswahllisten und das Export-Menü sind Bootstrap-Dropdowns.

### Nutzerstatistiken

Die Übersicht (`/`, `AppUserService.getStatsForUser`) und die Seite `/users` (`getAllUserStats`) zählen eine Bestellung, wenn `OrderService.isParticipant` zutrifft: bei Artikelbestellungen mit mindestens einem Artikel, bei Cost splits jede Anmeldung (die keine Artikel hat).

- **Orders joined:** Anzahl dieser Teilnahmen
- **Total spent** (nur `/users`): Summe der bezahlten Teilnahmen, je eigene Artikel + `getPerPersonCharge` (Trinkgeldanteil bzw. Kostenanteil)
- **Open payments / Amount due:** aus `getOpenDebts`, also dieselben Werte wie das Badge in der Menüleiste
- **Thank-yous received** (nur `/`, ab dem ersten): wie oft andere für die Arbeit des Nutzers Danke gesagt haben (`ThanksService.countReceived`, siehe [Danke sagen](#danke-sagen))

### Jahresrückblick „Wrapped“

Ein Jahresrückblick im Story-Format (wie Spotify Wrapped): Folien zum Durchtippen mit den Zahlen eines Jahres, erst für alle und pro Standort, dann für den angemeldeten Nutzer. Angeboten werden abgeschlossene Jahre und, ab Mitte Dezember, das laufende: Wrapped 2026 gibt es ab dem 15.12.2026 mit den Bestellungen bis dahin („so far“) und im Januar mit den endgültigen Zahlen (`WrappedSeasons.isAvailable`, Beginn `WrappedSeasons.start`). Beginn und Ende lassen sich pro Jahr verschieben, siehe [Zeitraum pro Jahr](#jahresrückblick-wrapped) unten.

- `GET /wrapped` (`wrapped-years.html`) listet alle angebotenen Jahre mit Bestellungen als Karten, neuestes zuerst, je mit Bestellungen, insgesamt gezahlt, beliebtestem Gericht und den eigenen Bestellungen und Ausgaben (`WrappedService.getYearSummaries`). Die Karte des laufenden Jahres trägt „Orders so far · final figures in January“. Ein Klick startet die Story des Jahres. Gibt es noch kein Jahr mit Bestellungen, kündigt eine Karte das nächste Jahr mit seinem Starttag an („Coming on 15 December 2026“). Das × führt zum Dashboard.
- `GET /wrapped?year=2025` (`wrapped.html`) spielt die Story dieses Jahres. Ist das Jahr noch nicht vorbei (ab seinem Beginn, üblich 15. Dezember), zeigt die erste Folie „Orders so far · final figures in January“ und die Zusammenfassung „… of 2026 so far“. Ein Jahr vor seinem Beginn, ein zukünftiges, ein ungültiges oder kein Jahr führt zurück zur Übersicht. Das × und die letzte Folie („All years“) führen ebenfalls zur Übersicht.

**Was zählt** (`WrappedService`): Bestellungen mit Datum im gewählten Jahr im Status CLOSED oder ARCHIVED (die Beträge stehen fest) und mit mindestens einem Teilnehmer nach `OrderService.isParticipant`. Offene und bestellte Bestellungen zählen erst nach dem Schließen; Bestellungen ohne Standort zählen nur in der Gesamtfolie.

**Pro Standort (Kassel, Frankfurt) und gesamt:**

| Kennzahl | Berechnung |
|----------|------------|
| Bestellungen | Anzahl der gezählten Bestellungen |
| Gerichte | Summe aller Artikelmengen (Cost splits haben keine Artikel) |
| Insgesamt gezahlt | Artikelsumme + Trinkgeld der Artikelbestellungen, plus `splitTotal` der Cost splits |
| Trinkgeld gesamt | Summe `tipAmount` der Artikelbestellungen |
| Ø Trinkgeld pro Bestellung | Trinkgeld gesamt ÷ Anzahl Artikelbestellungen (auch die ohne Trinkgeld), dazu der Anteil am Artikelwert in Prozent |
| Personen | Anzahl verschiedener Teilnehmer |
| Beliebteste Gerichte | Top 3 nach Menge. Artikel mit gleichem Namen (ohne Beachtung der Groß-/Kleinschreibung) werden über Menülisten hinweg zusammengezählt, ebenso alle Varianten eines Artikels (Optionen, Kommentare). Zum ersten Platz das Restaurant, aus dem das Gericht am häufigsten kam, und bei Artikeln mit Optionen die häufigste Variante („usually with Kalbfleisch“, bei Extras z. B. „Chicken and Salmon“); wurde das Gericht meist ohne Extras bestellt, entfällt sie |
| Lieblingsrestaurant, stärkster Wochentag | nach Anzahl Bestellungen (Restaurant bzw. `orderDate`; Bestellungen ohne Restaurant zählen nach dem eingetippten Ort) |
| Größte Runde | Bestellung mit den meisten Teilnehmern |

Haben mindestens zwei Standorte Bestellungen, vergleicht eine Folie sie direkt (Bestellungen, Gerichte, insgesamt gezahlt, Ø Trinkgeld, Personen); der höchste Wert bekommt eine Krone.

**Persönlich** (angemeldeter Nutzer):

| Kennzahl | Berechnung |
|----------|------------|
| Ausgegeben | je Teilnahme eigene Artikel + `getPerPersonCharge` (Trinkgeld- bzw. Kostenanteil), bezahlt oder nicht |
| Bestellungen, Ø pro Bestellung, Gerichte, Cost splits | aus den eigenen Teilnahmen |
| Top-Gerichte | Top 3 nach Menge, zusammengefasst wie oben |
| Erste / letzte Bestellung | Datum und Restaurant |
| Lieblingstag, hungrigster Monat, Lieblingsrestaurant | nach Anzahl eigener Bestellungen |
| Größte Bestellung | höchster eigener Betrag einer Bestellung |
| Trinkgeldanteil | Summe der eigenen Trinkgeldanteile |
| Organisiert | gezählte Bestellungen, die der Nutzer angelegt hat |
| Geld ausgelegt | gezählte Bestellungen, deren Empfänger der Nutzer ist (`paidByName`, sonst der Ersteller – wie bei den offenen Beträgen), mit Gesamtbetrag; als Randnotiz auf „A little thank you“, oder auf „Behind the scenes“, wenn diese Folie nicht erscheint |
| Platzierung | Platz nach Anzahl Bestellungen unter allen, die im Jahr bestellt haben (gleiche Anzahl = gleicher Platz); nur angezeigt für die Top 3 oder die obere Hälfte |
| Mittagspartner („Your lunch buddy“) | wer am häufigsten in denselben gezählten Bestellungen war, mindestens zweimal (bei Gleichstand wer zuerst vorkam), mit dem Restaurant, in dem das am häufigsten war; dazu das Gericht, das beide am häufigsten hatten (die größte der beiden kleineren Mengen, bei Gleichstand das, das der Nutzer öfter hatte), und mit wie vielen verschiedenen Leuten der Nutzer insgesamt gegessen hat |
| Dankeschön („A little thank you“) | bis zu drei Personen, die für den Nutzer das Geld ausgelegt haben (Empfänger nach `getPayee`, nie der Nutzer selbst), nach Anzahl, dann nach den Beträgen des Nutzers in diesen Bestellungen; darunter abgesetzt, wie oft der Nutzer selbst ausgelegt hat („Geld ausgelegt“), damit es sich weder so liest, als fehle er, noch so, als danke er sich selbst |
| Erhaltene Danke | `OrderThanks` anderer zu gezählten Bestellungen, für die der Nutzer Empfänger ist (`ThanksService.isRecipient`); nur angezeigt, wenn es welche gibt |

Bei Gleichstand gewinnt der Eintrag, der im Jahr zuerst vorkam. Der Standort, an dem der Nutzer am häufigsten bestellt hat, kommt zuerst. Wer im Jahr an keiner Bestellung teilgenommen hat, sieht statt der persönlichen Folien eine Hinweisfolie. Die Folien „Your lunch buddy“ und „A little thank you“ erscheinen nur, wenn es einen Mittagspartner bzw. jemanden gibt, der Geld ausgelegt hat; die Zusammenfassung nennt den Mittagspartner.

**Ruhmeshalle** (nach „Locations compared“, eine Folie je Auszeichnung):

| Auszeichnung | Wert je Person |
|--------------|----------------|
| 💸 Big spender – „Who spent the most?“ | eigene Artikel + `getPerPersonCharge`, wie „Ausgegeben“ |
| 🍗 Broiler champion – „Who ate the most broilers?“ | Menge der Broiler-Gerichte (`DishGroup.BROILER`, siehe [Bestenliste](#bestenliste-versteckte-seite)) |
| 🍟 Fries champion – „Who ate the most fries?“ | Menge der Pommes-Gerichte (`DishGroup.FRIES`) |

Jede Folie zeigt ein Treppchen für alle („Everyone“) und darunter die Top 3 je Standort mit Bestellungen im Jahr (Kassel, Frankfurt; der Standort des Nutzers zuerst). Hat dort niemand eins gegessen, steht „Nobody yet“. Gleicher Wert = gleicher Platz, bei Gleichstand nach Namen; höchstens fünf Namen je Liste. Nur wer mehr als 0 hat, steht auf dem Treppchen; der angemeldete Nutzer ist mit „you“ markiert. Hat im Jahr niemand einen Broiler bzw. Pommes gegessen, entfällt die Folie. Berechnet in `WrappedService.buildHallOfFame` mit denselben Teilnahmen wie der Rest von Wrapped.

**Hinweis vom 15. Dezember bis 31. Januar** (oder wie auf `/wrapped/setup` gesetzt)**:** In dieser Zeit zeigt jede Seite mit angemeldetem Nutzer (Übersicht `/` und alle Unterseiten, nicht `/wrapped` selbst und nicht die öffentliche `/version`) unten rechts einen kleinen Hinweis „🎁 Your 2026 Wrapped“ mit Link direkt auf die Story (`/wrapped?year=2026`): im Dezember die des laufenden Jahres (bisherige Zahlen), im Januar die des Vorjahres (endgültige Zahlen). Dafür legt `WrappedHintAdvice` (`@ControllerAdvice`) `wrappedYear` (`WrappedSeasons.hintYear`: das Jahr, in dessen Zeitraum heute liegt; überschneiden sich zwei, das neuere) in jedes Model, sofern dieses Jahr Bestellungen hat; außerhalb dieser Zeit oder ohne Bestellungen ist es `null`. Dazu kommt `wrappedSoFar` (das Jahr läuft noch). Das Fragment `fragments/theme.html` rendert den Hinweis dann als `<template>` im `<head>`, `static/js/wrapped-hint.js` setzt ihn in den `<body>`. Das × verkleinert ihn auf das Geschenk-Symbol; das merkt sich der Browser in `localStorage` (`yy-wrapped-hint-min`) pro Jahr, im Dezember mit dem Zusatz `-so-far` (z. B. `2026-so-far`): Wer ihn im Dezember verkleinert, sieht ihn im Januar mit den endgültigen Zahlen wieder groß. Außerhalb dieser Zeit ist `/wrapped` weiter erreichbar, wird aber nirgends verlinkt.

**Zeitraum pro Jahr (`/wrapped/setup`):** Die versteckte Seite `wrapped-setup.html` zeigt das Vorjahr, solange sein Hinweis noch läuft, das laufende und das nächste Jahr, je mit Stand („Wrapped 2026 opens in 7 days, on Monday, 21 December 2026. …“), und setzt pro Jahr „Opens on“ (ab dann gibt es das Jahr auf `/wrapped`, für immer) und „Hint until“ (bis einschließlich dann erscheint der Hinweis). Gespeichert wird in `WrappedSeason` (`WrappedSeasonService.save`); „Back to the usual …“ löscht die Zeile wieder. Erlaubt ist ein Beginn zwischen 1. November des Jahres (gegen einen vertippten Monat) und 31. März des Folgejahres und ein Ende ab dem Beginn bis spätestens 31. Dezember des Folgejahres (`WrappedSeasons.problem`); sonst erklärt eine Meldung, was nicht passt. Die Regeln selbst stehen in `WrappedSeasons` (ohne Datenbank, damit testbar): ein Jahr ist ab seinem Beginn verfügbar, auch wenn der in den Januar fällt; vorher bleibt es auch nach Jahresende verborgen. Der Tag richtet sich nach der Uhr der Restaurants (`Clock` aus `TimeConfig`), Wrapped öffnet also um Mitternacht in Europe/Berlin, nicht um Mitternacht des Servers. Wie alles in der App ist die Seite für alle Angemeldeten offen und wirkt sofort für alle.

**Vorschau zum Testen:** `/wrapped?preview=on` lässt die Wrapped-Regeln für die eigene Browser-Sitzung so tun, als hätte der nächste Rückblick schon geöffnet (`WrappedPreview`, `WrappedSeasons.previewDate`): üblich der 15. Dezember des laufenden Jahres, oder der auf `/wrapped/setup` gesetzte Beginn; ist der des laufenden Jahres (und eines verspäteten Vorjahres) schon erreicht, gilt das echte Datum. Das laufende Jahr erscheint dann in der Übersicht und als Story (mit den Bestellungen bis heute, gekennzeichnet mit „Preview · orders so far“), und der Hinweis erscheint auf allen Seiten. Die Übersicht zeigt einen Vorschau-Hinweis mit dem vorgespielten Tag und „End preview“ (`/wrapped?preview=off`); sonst endet die Vorschau mit der Sitzung. Andere Nutzer sind nicht betroffen. Der Parameter übersteht die Namenseingabe.

**Release Notes:** Dort ist das Feature bewusst nur als „A secret statistics feature“ ohne Details erwähnt. Ruhmeshalle und Bestenliste deutet v1.17.0 nur an („And the medal goes to …“), ohne die versteckte Seite zu nennen.

**Darstellung:** `wrapped.html` rendert jede Folie als `<section class="wr-slide">`. `static/js/wrapped.js` macht daraus eine Story: rechts tippen, Pfeil rechts, Leertaste oder nach links wischen geht weiter; das linke Drittel, Pfeil links oder nach rechts wischen geht zurück. Oben zeigen Balken den Fortschritt, die Foliennummer steht im URL-Hash (Neuladen bleibt auf der Folie), große Zahlen zählen beim Erscheinen hoch (nicht bei `prefers-reduced-motion`). Ohne JavaScript stehen die Folien untereinander. Styles: `static/css/wrapped.css`.

---

## 9. Konfiguration

Alle Einstellungen befinden sich in `src/main/resources/application.properties`.

| Eigenschaft                              | Wert / Beschreibung                                    |
|------------------------------------------|--------------------------------------------------------|
| `server.port`                            | `38443`                                                |
| `spring.datasource.url`                  | `jdbc:h2:file:./data/yatta_yam_yam_db` (persistent)   |
| `spring.jpa.hibernate.ddl-auto`          | `update` (Schema wird bei Start automatisch aktualisiert) |
| `spring.h2.console.enabled`              | `false` (H2-Konsole abgeschaltet, siehe unten)         |
| `spring.security.user.name`              | `yatta`                                                |
| `spring.security.user.password`          | Aus Umgebungsvariable `YATTA_YAM_YAM_PASSWORD`         |
| `yatta.remember-me.key`                  | Aus `YATTA_YAM_YAM_REMEMBER_ME_KEY`; leer = eingebauter Schlüssel (öffentlich, siehe Abschnitt 5) |
| `spring.servlet.multipart.max-file-size` | `100MB`                                                |
| `spring.thymeleaf.cache`                 | `false`                                                |
| `yatta.menu-import.api-key`              | Aus `ANTHROPIC_API_KEY`; leer = Menü-Import nur mit einfacher Texterkennung |
| `yatta.menu-import.model`                | Aus `YATTA_MENU_IMPORT_MODEL`, Standard `claude-opus-5-5` |
| `yatta.menu-import.effort`               | `medium` (Denkaufwand von Claude beim Lesen der Karte) |
| `yatta.menu-import.fallbacks`            | `true`: abgelehnte Anfragen serverseitig auf dem empfohlenen Ausweichmodell wiederholen |
| `yatta.menu-import.base-url`             | Optional: andere Adresse für die Claude-API (z. B. ein Gateway); leer = Standard |
| `yatta.time-zone`                        | Aus `YATTA_TIME_ZONE`, Standard `Europe/Berlin`: Zeitzone der Restaurants für die Öffnungszeiten („Open now“), siehe *Öffnungszeiten* |

### Umgebungsvariablen

| Variable                   | Pflicht | Beschreibung               |
|----------------------------|---------|----------------------------|
| `YATTA_YAM_YAM_PASSWORD`   | Ja      | Gemeinsames Zugangspasswort für alle Nutzer (Spring Security) |
| `YATTA_YAM_YAM_REMEMBER_ME_KEY` | Nein, aber empfohlen | Geheimer Schlüssel, der die Remember-Me-Cookies signiert (z. B. `openssl rand -base64 32`). Ein neuer Schlüssel meldet alle ab. Ohne ihn gilt ein eingebauter, öffentlicher Schlüssel |
| `ANTHROPIC_API_KEY`        | Nein    | API-Key für den Menü-Import mit Claude (gescannte PDFs, Fotos, bessere Erkennung). Ohne Key nur einfache Texterkennung |
| `YATTA_MENU_IMPORT_MODEL`  | Nein    | Anderes Claude-Modell für den Menü-Import (Standard `claude-opus-5-5`) |
| `YATTA_TIME_ZONE`          | Nein    | Zeitzone der Restaurants (Standard `Europe/Berlin`). „Open now“ richtet sich nach der Uhrzeit dort, egal wie der Server eingestellt ist. Ein unbekannter Name stoppt den Start mit einer Meldung |

### Datei-Uploads

Hochgeladene Artikel- und Kontaktbilder werden unter `uploads/` im Arbeitsverzeichnis gespeichert und über den Pfad `/uploads/{filename}` ausgeliefert. Hinterlegte Speisekarten (PDFs, Bilder) liegen unter `uploads/menus/` und sind unter `/uploads/menus/{uuid}.{ext}` erreichbar.

Songs für die Jukebox liegen unter `music/` im Arbeitsverzeichnis – nicht unter `uploads/`, das ohne Passwort erreichbar ist – und werden nur nach beiden Login-Stufen über `/music/{id}/audio` ausgeliefert (siehe [Jukebox](#13-jukebox)). Der Ordner steht in `.gitignore`.

### H2-Konsole

Die H2-Web-Konsole ist abgeschaltet (`spring.h2.console.enabled=false`); `/h2-console` zeigt nach der Passworteingabe die 404-Seite. Nutzbar war sie auch eingeschaltet nicht: Spring Security lehnte das Absenden ihres Login-Formulars („Connect“, `POST /h2-console/login.do`) mangels CSRF-Token mit 403 ab, und ihre Frames wären danach an `X-Frame-Options: DENY` gescheitert. Sie lauffähig zu machen, hätte jedem mit dem gemeinsamen Passwort vollen SQL-Zugriff auf die Produktionsdatenbank gegeben – und über H2-Funktionen wie `CREATE ALIAS` auch das Ausführen von Code auf dem Server.

Stattdessen öffnet man die Datenbankdatei mit der Kommandozeilen-Shell von H2. Sie steckt im H2-JAR, das Maven beim Bauen nach `~/.m2/repository/com/h2database/h2/<version>/` lädt; die Version sollte die der App sein (Spring Boot 4.2.0 bringt H2 2.5.252 mit). Zugangsdaten: Benutzer `sa`, leeres Passwort. Solange die App läuft, ist die Datei gesperrt („Database may be already in use“). Daher:

- **Nur lesen, ohne die App zu stoppen:** die Datei kopieren und die Kopie öffnen. Sie zeigt den Stand beim Kopieren; Änderungen an der Kopie landen nicht in der App.
  ```bash
  cp data/yatta_yam_yam_db.mv.db /tmp/yym_copy.mv.db
  java -cp h2-2.5.252.jar org.h2.tools.Shell -url jdbc:h2:file:/tmp/yym_copy -user sa -password ""
  ```
- **Daten ändern:** die App stoppen, im Arbeitsverzeichnis der App die Originaldatei öffnen und die App danach wieder starten.
  ```bash
  java -cp h2-2.5.252.jar org.h2.tools.Shell -url jdbc:h2:file:./data/yatta_yam_yam_db -user sa -password ""
  ```

Die Shell zeigt dann eine `sql>`-Eingabe (Anweisungen enden mit `;`, z. B. `SELECT COUNT(*) FROM APP_USER;`, beenden mit `quit`). Mit `-sql "SELECT COUNT(*) FROM APP_USER"` führt sie eine einzelne Anweisung aus und endet.

---

## 10. Lokales Setup

### Voraussetzungen

- Java 17+
- Maven 3.6+

### Starten

```bash
# Umgebungsvariable setzen
export YATTA_YAM_YAM_PASSWORD=deinPasswort

# App starten
mvn spring-boot:run
```

Anwendung erreichbar unter: `http://localhost:38443`

### Build als JAR

```bash
mvn package
java -DYATTA_YAM_YAM_PASSWORD=deinPasswort -jar target/yatta-yam-yam-1.17.0.jar
```

### Tests

```bash
mvn test
```

Unit-Tests für Wochentage, Kategorien (Gruppierung, Anlegen, Verschieben, Löschen, Einsortieren, Import), wer Menülisten wo bearbeiten darf, Restaurants und ihre Listen, Listen kopieren, Preis- und Texterkennung, die Adressprüfung des Web-Imports sowie `ClaudeMenuReader` gegen einen lokalen Ersatz-Server (ohne Netz und ohne API-Key). Dazu die kleinen Momente: Danke sagen (wer wem, die Dashboard-Karte), Meilensteine, Jahrestag, „Alle haben zurückgezahlt“, „The usual?“ und die Wrapped-Folien Mittagspartner und Dankeschön, und wann Wrapped öffnet (Standard und auf `/wrapped/setup` verschoben).

---

## 11. Projektstruktur

```
Yatta-Yam-Yam/
├── pom.xml
├── src/test/java/com/nameapp/              # Unit-Tests (mvn test)
│   ├── config/DatabaseMigrationCallerTest.java # Anrufer älterer Bestellungen aus dem Kontaktnamen, nur beim ersten Start
│   ├── config/SecurityConfigRememberMeTest.java # Remember-Me übersteht Neustarts
│   ├── config/TimeConfigTest.java          # Zeitzone der Restaurants, Standard Europe/Berlin
│   ├── controller/ItemListAccessTest.java  # Wer Menülisten wo bearbeiten darf, Rückweg
│   ├── controller/WrappedSetupStatusTest.java # /wrapped/setup: Stand eines Jahres („opens in 7 days …“)
│   ├── model/ItemOptionsTest.java          # Preise und Namen mit Extras und Auswahl
│   ├── model/WeekdaysTest.java
│   ├── model/OpeningHoursTest.java         # Öffnungszeiten: eintragen, speichern, anzeigen, „Open now“, über Mitternacht
│   ├── model/MenuSectionTest.java
│   ├── model/ItemListRestaurantTest.java   # Zu welchem Restaurant eine Liste gehört, davon weg verschobene Bestellungen
│   ├── model/RestaurantLocationTest.java   # Welche Restaurants zum Standort einer Bestellung passen
│   ├── service/DishGroupTest.java          # Broiler und Pommes am Namen erkennen, „ohne Pommes“, andere Hähnchengerichte
│   ├── service/ItemCategoryServiceTest.java
│   ├── service/ItemListCopyServiceTest.java # Liste kopieren: Artikel, Optionen, Kategorien, Speisekarten-Dateien; die alte bleibt
│   ├── service/LeaderboardExportTest.java  # Export: CSV (Formel-Schutz), JSON mit Filtern, XLSX-Teile, Dateinamen
│   ├── service/LeaderboardServiceTest.java # Bestenliste: Standardfilter, Link hin und zurück, Zählregeln, Gleichstand, Enddatum inklusive, „starts later“
│   ├── service/MenuAttachmentServiceTest.java
│   ├── service/MomentServiceTest.java      # Meilensteine, Jahrestag (auch 29. Februar), „Alle haben zurückgezahlt“
│   ├── service/OrderServiceCallerTest.java  # Anrufer: beim „Mark as Ordered“ gemerkt, bleibt beim Reopen
│   ├── service/OrderServiceOptionsTest.java # Auswahl und Kommentare speichern, Telefonbestellung, Artikel- und Preisprüfung
│   ├── service/OrderServiceSuggestionTest.java # Gericht vorschlagen: Prüfungen, wer entfernen darf, eins in die Bestellung
│   ├── service/RestaurantServiceTest.java  # Restaurants, ältere Bestellungen zuordnen, die Listen der Restaurants
│   ├── service/SongAlbumServiceTest.java
│   ├── service/SongServiceTest.java
│   ├── service/ThanksServiceTest.java      # Danke sagen: wer wem, einmal pro Bestellung, die Karte auf dem Dashboard
│   ├── service/UsualDishServiceTest.java   # „The usual?“: häufigstes Gericht, Optionen, Kommentar, heutige Karte, kopierte Listen
│   ├── service/WrappedBuddyTest.java       # Wrapped: Mittagspartner, gemeinsames Gericht, wer Geld ausgelegt hat, erhaltene Danke
│   ├── service/WrappedHallOfFameTest.java  # Wrapped: Ruhmeshalle gesamt und je Standort, Gleichstand, leere Auszeichnungen
│   ├── service/WrappedSeasonServiceTest.java # Wrapped-Zeitraum speichern, prüfen, zurücksetzen; Tag in Europe/Berlin
│   ├── service/WrappedSeasonTest.java      # Wann Wrapped öffnet und der Hinweis erscheint, Standard und verschoben
│   ├── service/WrappedVariantTest.java     # Wrapped: Top-Gerichte mit häufigster Variante
│   └── service/menuimport/                 # Preise, Textparser, Adressprüfung, Claude-Anfrage, Kategorien im Import
└── src/main/
    ├── java/com/nameapp/
    │   ├── YattaYamYamApplication.java       # Spring Boot Entry Point
    │   ├── config/
    │   │   ├── DatabaseMigration.java        # Datenbankmigrationslogik
    │   │   ├── OpenDebtInterceptor.java      # Offene Beträge des Nutzers für das Badge in der Menüleiste
    │   │   ├── SecurityConfig.java           # Spring Security Konfiguration
    │   │   ├── TimeConfig.java               # Uhr in der Zeitzone der Restaurants (yatta.time-zone) für „Open now“
    │   │   ├── WebConfig.java                # Web-Konfiguration (z. B. statische Ressourcen)
    │   │   ├── WrappedHintAdvice.java        # wrappedYear während der Wrapped-Zeit (üblich 15.12.–31.01.) für den Hinweis
    │   │   └── WrappedPreview.java           # Wrapped-Vorschau zum Testen (?preview=on, pro Sitzung)
    │   ├── controller/
    │   │   ├── ChatController.java           # Chat der Symbolics-Kommandozeile (JSON)
    │   │   ├── ContactController.java        # Kontaktbuch: Liste, Anlegen, Bearbeiten, Löschen
    │   │   ├── ItemCategoryController.java   # Kategorien einer Liste: anlegen, ändern, verschieben, löschen, einsortieren
    │   │   ├── ItemListAccess.java           # Wer eine Menüliste ändern darf (Bestellseite: Ersteller, versteckte Seite: alle) und der Rückweg
    │   │   ├── ItemListController.java       # Versteckte Seiten /orders/itemlists: Übersicht nach Restaurant, Sichtbarkeit, Restaurant, Kopieren, eine Liste bearbeiten
    │   │   ├── LeaderboardController.java    # Versteckte Seite /leaderboard: Bestenliste mit Filtern, Export (XLSX, CSV, JSON)
    │   │   ├── LoginController.java          # Cookie-Login, Nutzer-Flow, /users, /version, /themes, /links
    │   │   ├── MenuAttachmentController.java # Speisekarte hinterlegen: Dateien hochladen, Links, entfernen
    │   │   ├── MenuImportController.java     # Menü-Import: hochladen/URL, prüfen, übernehmen
    │   │   ├── MusicController.java          # Jukebox: versteckte Seite /music, Alben, Song-Dateien, Playlist, Zähler
    │   │   ├── OrderController.java          # Bestellungen, Auswahl, Zahlungen, Artikelverwaltung
    │   │   ├── RestaurantController.java     # Restaurants: Liste, Anlegen, Bearbeiten, Löschen; versteckte Seite /restaurants/assign
    │   │   └── WrappedController.java        # Jahresrückblick /wrapped, Zeitraum pro Jahr /wrapped/setup
    │   ├── model/
    │   │   ├── AppUser.java                  # Nutzer-Entität
    │   │   ├── ChatMessage.java              # Nachricht im Chat #lunch
    │   │   ├── Contact.java                  # Kontakt (Name, Standort, Adresse, Telefonnummern, Bild)
    │   │   ├── FoodOrder.java                # Bestellungs-Entität (inkl. Status- und Standort-Enum)
    │   │   ├── Item.java                     # Einzelner Menüartikel
    │   │   ├── ItemCategory.java             # Kategorie einer Liste („Mittagsmenü“) mit Hinweis und Reihenfolge
    │   │   ├── ItemList.java                 # Menüliste (Sammlung von Items) eines Restaurants
    │   │   ├── ItemOption.java               # Extra (mit Grundpreis) oder Auswahl (ohne) eines Artikels
    │   │   ├── MenuAttachment.java           # Hinterlegte Speisekarte: PDF, Bild oder Link
    │   │   ├── MenuSection.java              # Artikel nach Kategorie gruppiert (Anzeige, keine Entität)
    │   │   ├── OpeningHours.java             # Öffnungszeiten eines Restaurants: speichern, lesen, „Tue–Fri“, „Open now“
    │   │   ├── OrderNote.java                # Notiz eines Nutzers zu einer Bestellung (privat oder öffentlich)
    │   │   ├── OrderThanks.java              # „Say thanks“: wer sich für eine Bestellung bedankt hat
    │   │   ├── PaymentEvent.java             # Änderung des Zahlungsstatus (für „Last transactions“)
    │   │   ├── Restaurant.java               # Restaurant (Name, Standort, Kontaktbuch-Eintrag, Öffnungszeiten)
    │   │   ├── SelectionItem.java            # Verbindet UserOrderSelection mit Item + gewählten Optionen + Kommentar + Menge
    │   │   ├── Song.java                     # Song für die Jukebox (Titel, Datum, Zähler, Album)
    │   │   ├── SongAlbum.java                # Album auf /music, gruppiert Songs
    │   │   ├── UserOrderSelection.java       # Nutzerauswahl für eine Bestellung
    │   │   ├── Weekdays.java                 # Wochentage eines Artikels: speichern, lesen, „Mon–Fri“
    │   │   └── WrappedSeason.java            # Abweichender Wrapped-Zeitraum eines Jahres (/wrapped/setup)
    │   ├── repository/
    │   │   ├── AppUserRepository.java
    │   │   ├── ChatMessageRepository.java
    │   │   ├── ContactRepository.java
    │   │   ├── FoodOrderRepository.java
    │   │   ├── ItemCategoryRepository.java
    │   │   ├── ItemListRepository.java
    │   │   ├── ItemRepository.java
    │   │   ├── MenuAttachmentRepository.java
    │   │   ├── OrderNoteRepository.java
    │   │   ├── OrderThanksRepository.java
    │   │   ├── PaymentEventRepository.java
    │   │   ├── RestaurantRepository.java
    │   │   ├── SelectionItemRepository.java
    │   │   ├── SongAlbumRepository.java
    │   │   ├── SongRepository.java
    │   │   ├── UserOrderSelectionRepository.java
    │   │   └── WrappedSeasonRepository.java
    │   └── service/
    │       ├── AppUserService.java           # Nutzer anlegen, umbenennen, Statistiken
    │       ├── ChatService.java              # Chat: Nachrichten, Limits, Aufräumen, wer online ist
    │       ├── ContactService.java           # Kontakte speichern (inkl. Bild-Upload), löschen
    │       ├── DishGroup.java                # Gerichtsgruppen „Broiler“ und „Pommes“: erkennt Gerichte an Name und Optionen
    │       ├── ItemCategoryService.java      # Kategorien: anlegen, umbenennen, Reihenfolge, löschen, einsortieren
    │       ├── ItemListCopyService.java      # Liste kopieren (z. B. für neue Preise), die alte bleibt
    │       ├── LeaderboardExport.java        # Bestenliste als CSV, JSON und XLSX (ohne Bibliothek), Dateinamen
    │       ├── LeaderboardService.java       # Bestenliste: Filter (aus und in die URL), zählen, ranken (nur lesend)
    │       ├── MenuAttachmentService.java    # Speisekarten-Dateien prüfen und speichern, Links, Duplikate, in eine andere Liste kopieren
    │       ├── MomentService.java            # Meilensteine, Jahrestag, „Alle haben zurückgezahlt“
    │       ├── OrderNoteService.java         # Notizen: speichern, löschen, Sichtbarkeit
    │       ├── OrderService.java             # Bestelllogik, Kostenberechnung, Zahlungen
    │       ├── PaymentCalculatorService.java # Daten für den Zahlungsrechner (nur lesend)
    │       ├── Ranking.java                  # Platzierung mit Gleichstand (1, 1, 3) für Bestenliste und Wrapped
    │       ├── RestaurantService.java        # Restaurants: speichern mit Kontakt, Duplikate, ältere Bestellungen zuordnen, ihre Menülisten
    │       ├── SongAlbumService.java         # Alben: anlegen, umbenennen, löschen, Songs nach Album gruppiert
    │       ├── SongService.java              # Songs: Dateien prüfen und speichern, in Alben verschieben, Playlist eines Links, Zähler
    │       ├── ThanksService.java            # Danke sagen: wer wem, die Karte auf dem Dashboard, Zähler
    │       ├── TransactionService.java       # Daten für „Last transactions“ (nur lesend)
    │       ├── UsualDishService.java         # „The usual?“: das übliche Gericht für eine offene Bestellung
    │       ├── WrappedSeasons.java           # Wann Wrapped eines Jahres öffnet und der Hinweis erscheint (Regeln)
    │       ├── WrappedSeasonService.java     # Wrapped-Zeitraum lesen und speichern, heutiger Tag in Europe/Berlin
    │       ├── WrappedService.java           # Zahlen für den Jahresrückblick, Ruhmeshalle
    │       └── menuimport/                   # Menü-Import
    │           ├── MenuImportService.java    # Ablauf: Quelle → Claude oder Textparser → Prüfformular → Artikel
    │           ├── MenuSourceLoader.java     # Upload/Webseite → PDF, Foto (verkleinert) oder Seitentext
    │           ├── WebPageFetcher.java       # Lädt Webseiten, nur öffentliche Adressen
    │           ├── ClaudeMenuReader.java     # Liest die Karte mit Claude (Structured Output, Streaming)
    │           ├── MenuTextParser.java       # Einfache Erkennung ohne KI (Preiszeilen, Wochentage)
    │           ├── MenuPrices.java           # Preise lesen: „8,50 €“, „9,-“, „1.234,50“
    │           ├── ScannedMenu.java          # Erkannte Karte (zugleich JSON-Schema für Claude)
    │           ├── MenuImportForm.java       # Prüfformular (Zeilen mit Häkchen)
    │           ├── MenuSource.java           # Eingelesene Quelle
    │           └── MenuImportException.java  # Fehler mit Meldung für den Nutzer
    └── resources/
        ├── application.properties
        ├── static/
        │   ├── css/
        │   │   ├── christmas.css             # Weihnachts-Look (ohne Wirkung außerhalb der Saison)
        │   │   ├── dashboard.css
        │   │   ├── easter.css                # Oster-Look (ohne Wirkung außerhalb der Saison)
        │   │   ├── garlic.css                # Knoblauch-Look (ohne Wirkung außerhalb der zwei Tage)
        │   │   ├── gta.css                   # GTA-VI-Hommage (nur per Link, ohne Saison)
        │   │   ├── halloween.css             # Halloween-Look (ohne Wirkung außerhalb der Saison)
        │   │   ├── jukebox.css               # Jukebox unten rechts (?music=…)
        │   │   ├── kaching.css               # Ka-ching!-Show beim Bestätigen einer Zahlung (nur Bestellseite)
        │   │   ├── leaderboard.css           # Bestenliste: Filter, Treppchen, Balken, Tabelle
        │   │   ├── mario.css                 # Super-Mario-Hommage (MAR10-Tag, 10. März)
        │   │   ├── moments.css               # Kleine Momente: Danke-Knopf, Karten, „The usual?“, Feier-Dialog, Konfetti
        │   │   ├── money.css                 # Money-Look (nur per Link; außerdem über die Bezahldialoge)
        │   │   ├── muertos.css               # Día-de-los-Muertos-Look (ohne Wirkung außerhalb der Saison)
        │   │   ├── pasta.css                 # Pasta-Look (nur per Link, ohne Saison)
        │   │   ├── pelmeni.css               # Pelmeni-Look (nur per Link, ohne Saison)
        │   │   ├── pokemon.css               # Pokémon-Hommage (nur per Link, ohne Saison)
        │   │   ├── pizza.css                 # Pizza-Look (ohne Wirkung außerhalb der Pizza-Woche)
        │   │   ├── style.css                 # Basis-Styles + Farb-Tokens (--yy-*) für hell/dunkel
        │   │   ├── symbolics.css             # Easter Egg: Symbolics-Modus (ohne Wirkung, solange aus)
        │   │   ├── triplex.css               # Triple-X-Look (nur per Link, ohne Saison)
        │   │   ├── visitors.css              # Besucher: Bühne und Animationen
        │   │   └── wrapped.css               # Folien des Jahresrückblicks
        │   ├── images/
        │   │   ├── favicon.svg
        │   │   └── logo.png
        │   └── js/
        │       ├── christmas.js              # Weihnachts-Besucher: Weihnachtsmann und Rentiere
        │       ├── easter.js                 # Oster-Besucher: Osterhase und Küken
        │       ├── file-size.js              # checkFileSize(): warnt vor zu großen Bildern vor dem Hochladen
        │       ├── garlic.js                 # Knoblauch-Besucher: Knolle, Fledermaus, Vampir
        │       ├── gta.js                    # GTA-Besucher: Verfolgungsjagd, Hubschrauber, Speedboot, Flamingo, Geldsack
        │       ├── halloween.js              # Halloween-Besucher: Hexe, Skelett, Gespenst, Spinne, Katze
        │       ├── item-options.js           # Optionen im Artikelformular: Zeilen hinzufügen/entfernen, Hinweise, Prüfung
        │       ├── jukebox.js                # Jukebox: Playlist aus ?music=…, bleibt im Tab, zählt Wiedergaben
        │       ├── kaching.js                # Ka-ching! beim Bestätigen einer Zahlung: Münzregen, Münzhaufen bei Bar, PAID-Stempel
        │       ├── leaderboard.js            # Bestenliste: Adresse vereinheitlichen, Link kopieren, Suche in Restaurants und Gerichten
        │       ├── mario.js                  # Mario-Besucher: Pixel-Koch, Brokkoli, Vogel mit Pizza, Ziegelblock
        │       ├── moments.js                # Kleine Momente: Feiern nacheinander, schließbare Karten, Konfetti und Herzen
        │       ├── money.js                  # Money-Besucher: geflügelte Scheine, Sparschwein, rollende Münze, Münze an der Schnur, leeres Portemonnaie
        │       ├── muertos.js                # Día-de-los-Muertos-Besucher: Monarchfalter, Catrina, Skelett mit Gitarre
        │       ├── music-links.js            # /music: Link-Generator, Album ankreuzen, Angekreuztes verschieben, immer nur ein Song gleichzeitig
        │       ├── opening-hours.js          # Öffnungszeiten im Restaurant-Formular: Zeitspannen pro Tag, „Same as Mon“, Prüfungen
        │       ├── pasta.js                  # Pasta-Besucher: Farfalle, Fleischbällchen, Nudel-Parade
        │       ├── payment-calculator.js     # Zahlungsrechner auf dem Dashboard: Filter, Abwahl, Summen, Teilen
        │       ├── pelmeni.js                # Pelmeni-Besucher: Löffel-Surfer, Teigtaschen-Parade, Gabel
        │       ├── pokemon.js                # Pokémon-Besucher: erfundene Pixel-Essensmonster, Grillhähnchen, Spielmodul
        │       ├── pizza.js                  # Pizza-Besucher: fliegende Pizza, Pizzastück, Pizzabäcker
        │       ├── restaurant-select.js      # Restaurantauswahl im Bestellformular: nur die des Standorts, „New restaurant…“, Duplikat-Hinweis, Zeiten am Bestelldatum
        │       ├── symbolics.js              # Symbolics-Modus: bedienbare Kommandozeile mit Tab-Vervollständigung
        │       ├── symbolics-apps.js         # Programme der Kommandozeile: GREP, TOP, PS, NEOFETCH, VIM, SL, ...
        │       ├── symbolics-chat.js         # Chat #lunch (CHAT, WALL, WHO) und der Küchen-Bot (TALK)
        │       ├── symbolics-towel.js        # TELNET und der Film „Broiler Bros“ (Hommage an towel.blinkenlights.nl)
        │       ├── theme-info.js             # (i)-Knopf in der Menüleiste mit Infos zum aktiven Look
        │       ├── theme.js                  # Hell/dunkel nach Systemeinstellung, Saison-Looks, Symbolics-Easter-Egg
        │       ├── triplex.js                # Triple-X-Besucher: Stuntfahrer, Muscle-Car, Diesel-Kanister, Eiswürfel, Filmklappe, Burger
        │       ├── visitors.js               # Besucher: Zeitplan, Bewegungen, Rufwort
        │       ├── wrapped-hint.js           # Wrapped-Zeit (üblich 15.12.–31.01.): Hinweis auf den Jahresrückblick unten rechts
        │       └── wrapped.js                # Story-Navigation des Jahresrückblicks
        └── templates/                        # Thymeleaf HTML-Templates
            ├── index.html                    # Namenseingabe
            ├── confirm.html                  # Bestehenden Nutzer bestätigen
            ├── confirm-new.html              # Neuen Account bestätigen
            ├── welcome.html                  # Willkommensseite nach Login (mit Liste offener Zahlungen)
            ├── login.html                    # Spring Security Login
            ├── error.html                    # Fehlerseite (404, 500, …) statt Whitelabel-Seite
            ├── dashboard.html                # Übersicht offener Bestellungen
            ├── archive.html                  # Archiv
            ├── order-create.html             # Neue Bestellung erstellen
            ├── order-detail.html             # Bestelldetail & Artikelauswahl
            ├── order-edit.html               # Bestellung bearbeiten
            ├── order-close.html              # Bestellung schließen
            ├── item-edit.html                # Artikel bearbeiten (inkl. Beschreibung, Wochentage, Optionen, Unterschrift bei neuen Preisen)
            ├── menu-import.html              # Menü-Import: Quelle wählen, Ergebnis prüfen
            ├── contacts.html                 # Kontaktbuch (Liste mit Standortfilter)
            ├── contact-edit.html             # Kontakt anlegen / bearbeiten
            ├── restaurants.html              # Restaurants (Liste mit Standortfilter)
            ├── restaurant-edit.html          # Restaurant anlegen / bearbeiten (mit Kontaktbuch-Eintrag und Öffnungszeiten)
            ├── restaurant-assign.html        # Versteckte Seite: älteren Bestellungen ihr Restaurant geben
            ├── itemlists.html                # Versteckte Seite: alle Menülisten nach Restaurant mit Nutzung + Sichtbarkeitsschalter, Restaurant zuordnen
            ├── itemlist-edit.html            # Versteckte Seite: eine Menüliste ohne Bestellung bearbeiten
            ├── links.html                    # Versteckte Seite: Übersicht aller versteckten Seiten und Funktionen
            ├── music.html                    # Versteckte Seite: Songs für die Jukebox nach Album und der Link-Generator
            ├── last-transactions.html        # Versteckte Seite: letzte Bezahlt-Markierungen und Rücknahmen
            ├── leaderboard.html              # Versteckte Seite: Bestenliste mit Treppchen, Balken, Tabelle und Export
            ├── themes.html                   # Versteckte Seite: alle Looks mit Vorschau-Links
            ├── users.html                    # Nutzerstatistiken
            ├── version.html                  # Versionsinfo
            ├── wrapped.html                  # Jahresrückblick „Wrapped“ (Story-Folien eines Jahres)
            ├── wrapped-setup.html            # Wrapped: wann es pro Jahr öffnet (versteckte Seite)
            ├── wrapped-years.html            # Wrapped: Übersicht aller Jahre
            └── fragments/
                ├── item-options.html         # Optionen eines Artikels bearbeiten (Name + Preis pro Zeile)
                ├── list-editor.html          # „Add Item“, Kategorien-Panel, Speisekarte: Bestellseite und Seite der Liste
                ├── open-debt-badge.html      # Rotes Badge mit offenem Betrag neben dem Namen
                ├── payment-calculator.html   # Pop-up „Payment calculator“ auf dem Dashboard
                ├── payment-method.html       # Badge für eine Zahlungsart (PayPal, Wero, Cash)
                ├── restaurant-select.html    # Restaurantauswahl (nach Standort gruppiert, „New restaurant…“)
                ├── theme.html                # Einbindung im <head>: Theme-Skripte und -Styles, die Jukebox, in der Wrapped-Zeit der Wrapped-Hinweis
                └── weekdays.html             # Wochentag-Knöpfe Mo–So für Artikel, Badge „Tue only“
```

---

## 12. Farbschema (Dark Mode)

Die App folgt der Hell/Dunkel-Einstellung des Betriebssystems; einen eigenen Umschalter gibt es nicht.

- `static/js/theme.js` wird über das Fragment `fragments/theme.html` im `<head>` jeder Seite geladen. Es setzt vor dem ersten Rendern `data-bs-theme="light"` bzw. `"dark"` auf `<html>` (aus `prefers-color-scheme`) und passt das Attribut live an, wenn sich die Systemeinstellung ändert (z. B. automatischer Dark Mode am Abend).
- Bootstrap 5.3 schaltet seine Komponenten über dieses Attribut um. Alles, was die App selbst einfärbt (`style.css`, `dashboard.css`, die Inline-Styles von `welcome.html`), nutzt die CSS-Variablen `--yy-*` oben in `style.css` – mit je einem Wertesatz für hell und dunkel.
- Das Logo (`logo.png`, schwarze Strichzeichnung auf deckend weißem Grund) hat die Klasse `app-logo` und wird im Dark Mode invertiert.

**Regeln für neue Seiten und Styles:**
- `<th:block th:replace="~{fragments/theme :: head}"></th:block>` als letztes Element im `<head>` einbinden.
- Keine fest codierten Farben: `--yy-*`-Tokens oder Bootstrap-Variablen (`--bs-body-bg`, `--bs-border-color`, `--bs-secondary-color`, …) verwenden.
- `bg-light` und `text-bg-light` vermeiden, sie bleiben im Dark Mode hell; stattdessen `bg-body-tertiary` und `text-body-emphasis`. Zentrierte Ein-Karten-Seiten nutzen `<body class="page-muted">`.
- Ausnahme: Die Folien von `/wrapped` (`wrapped.css`, Variablen `--wr-*`) behalten in hell und dunkel bewusst ihre eigenen kräftigen Farben (weiße Schrift auf gesättigtem Verlauf); nur die Seite drumherum folgt dem Theme.

### Saisonale Looks: Feste und Aktionstage

Zu sieben Zeiten im Jahr zieht sich die App von selbst um. `theme.js` prüft dafür beim Laden jeder Seite das lokale Datum des Browsers und setzt `data-yy-theme` auf `<html>` (`pizza`, `mario`, `easter`, `garlic`, `halloween`, `muertos`, `christmas`); kein Server-Code, keine Konfiguration. Alle Looks folgen weiter der Hell/Dunkel-Einstellung des Systems und haben je eine eigene helle und dunkle Palette.

**Pizza** – die Woche um den Tag der Pizza (9. Februar): vom 6. bis einschließlich 12. Februar. Tomatenrote Menüleiste mit einer rot-weiß gestreiften Pizzeria-Markise, basilikumgrüne Buttons, jeder Avatar wird zur Pizza (die Initiale liegt auf dem Mozzarella), herabfallende Beläge (Salami, Basilikum, Oliven, Pilze, Tomaten) hinter den Inhalten, eine rot-weiß karierte Tischdecke mit Pizza, Olivenöl, Basilikum und Streuern am unteren Rand (44 px Abstand unten), ein 🍕 neben dem App-Namen; Paletten „Trattoria“ / „Holzofen-Nacht“. Styles: `static/css/pizza.css`.

**Super-Mario-Hommage** („Lunch World 1-1“) – nur am MAR10-Tag (10. März, abgekürzt geschrieben „MAR10“), von 0:00 bis 23:59 Uhr. Eine Verbeugung vor den 8-Bit-Jump-'n'-Runs, als eigene Pixel-Grafik – keine Figuren, Gegner, Gegenstände, Logos, Musik oder Levelgrafiken aus den Spielen (kein Klempner, keine Pilze, Schildkröten, „?“-Blöcke oder Röhren). Menüleiste als Ziegelmauer mit sich drehenden Münzen darunter, rote Buttons, jeder Avatar wird zur großen Pixel-Münze mit der Initiale, herabfallende Münzen und Ziegelbrocken, Bodenblöcke mit Büschen und Münzen am unteren Rand (48 px Abstand unten), ein 🕹️ neben dem App-Namen. Hell ist „über der Erde“ (braune Ziegel, heller Himmel), dunkel „unter der Erde“ (blaue Ziegel). Das (i)-Fenster enthält eine Hommage aus Sicht eines Kindes der NES-Zeit; der Hinweis im Symbolics-Modus nennt den Anlass „MAR10 Day“ (`occasion` in `theme-info.js`). Fällt der 10. März in die Osterwochen (nur bei Ostersonntag am 22. oder 23. März, zuletzt 2008), hat Mario an diesem Tag Vorrang. Styles: `static/css/mario.css`.

**Ostern** – vom Montag zwei Wochen vor Ostersonntag (dem Montag vor Palmsonntag), 0:00 Uhr, bis einschließlich Ostermontag (ab dem Dienstag danach, 0:00 Uhr, wieder aus). Der Ostersonntag wird mit der Gaußschen Osterformel (gregorianisch) berechnet; 2027 läuft der Look also vom 15. bis 29. März. Himmelblaue Menüleiste mit einer Schnur bemalter Ostereier, die leicht schaukeln, rosa Buttons und Avatare, Hasenohren auf allen Avataren, langsam herabschwebende Blütenblätter hinter den Inhalten, eine Wiese mit versteckten Eiern und Blumen am unteren Rand (jede Seite bekommt dafür 40 px Abstand unten), ein 🐣 neben dem App-Namen; Paletten „Frühlingsmorgen“ / „Frühlingsnacht“. Styles: `static/css/easter.css`.

**Knoblauch** – nur am Knoblauch-Tag (19. April) und am Tag der Knoblauch-Fans (6. Oktober), jeweils von 0:00 bis 23:59 Uhr. Olivgrüne Menüleiste mit einem schaukelnden Knoblauchzopf, knoblauchviolette Buttons, jeder Avatar wird zur Knoblauchknolle (die Initiale in der Mitte), herabfallende Knoblauchzehen hinter den Inhalten, ein Knoblauchbeet mit aufsteigendem Duft am unteren Rand (46 px Abstand unten), ein 🧄 neben dem App-Namen; Paletten „Küche“ / „Gartennacht“. Styles: `static/css/garlic.css`. Fällt der 19. April in die Osterwochen (z. B. 2025, oder 2030 auf Karfreitag), hat Knoblauch an diesem einen Tag Vorrang.

**Halloween** – vom 18. Oktober, 0:00 Uhr, bis einschließlich 31. Oktober (ab dem 1. November, 0:00 Uhr, wieder aus). Nachtviolette Menüleiste mit einer Kette flackernder Kürbislaternen, orange Buttons, jeder Avatar wird zum Totenkopf (Augenhöhlen über der Initiale, Zahnreihe darunter – die Initiale bleibt lesbar), langsam herabfallendes Herbstlaub hinter den Inhalten, ein Friedhof mit Grabsteinen, Zaun und Kürbissen am unteren Rand (jede Seite bekommt dafür 44 px Abstand unten), ein 🎃 neben dem App-Namen; Paletten „neblige Dämmerung“ / „Geisternacht“. Styles: `static/css/halloween.css`.

**Día de los Muertos** (mexikanisches Totenfest) – in der ersten Novemberwoche (1. bis 7. November), direkt nach Halloween (ab dem 8. November, 0:00 Uhr, wieder aus). Menüleiste in Rosa mexicano bis Violett mit einer flatternden Girlande aus Papel picado (Scherenschnitt-Fähnchen mit Blüten, Rauten und Schädeln), pinke Buttons, jeder Avatar wird zum Zuckerschädel (Calavera: Augen mit Blütenkränzen, Ringelblume auf der Stirn, genähtes Lächeln – die Initiale bleibt in der Mitte lesbar), herabschwebende Cempasúchil-Blüten (Studentenblumen) hinter den Inhalten, eine Ofrenda mit flackernden Kerzen, Blüten und kleinen Zuckerschädeln am unteren Rand (jede Seite bekommt dafür 50 px Abstand unten), ein 🌼 neben dem App-Namen; Paletten „warmer Tag“ / „Kerzennacht“. Styles: `static/css/muertos.css`.

**Weihnachten** – vom Montag nach Totensonntag, 0:00 Uhr, bis einschließlich 26. Dezember (ab dem 27. Dezember, 0:00 Uhr, wieder aus). Totensonntag ist der letzte Sonntag vor dem 1. Advent, also immer zwischen dem 20. und 26. November (2026: Start am 23. November). Tannengrüne Menüleiste mit funkelnder Lichterkette (auf Seiten ohne Menüleiste am oberen Rand), rote Buttons und Avatare, Nikolausmützen auf allen Avataren, leise fallender Schnee hinter den Inhalten, ein 🎄 neben dem App-Namen; Paletten „verschneiter Tag“ / „Winternacht“. Styles: `static/css/christmas.css`.

**Nur per Link** – Looks ohne Saison, zum gezielten Verteilen an bestimmten Tagen (Liste `LINK_ONLY` in `theme.js`). Sie gelten wie jede Vorschau nur in diesem Browser-Tab, bis er geschlossen wird, und das Datum schaltet sie nie ein. Ihr (i)-Fenster zeigt nur Titel, Ankündigung und Tipp (`when: null`, `previewNote: false` in `theme-info.js`).

**Pelmeni** („Triple-T (Teig-Taschen-Tag)“, `?theme=pelmeni`): Gzhel-blaue Menüleiste mit weißer Spitzenborte, rote-Bete-farbene Buttons, jeder Avatar wird zum blau-weißen Teller mit Pelmeni (die Initiale liegt auf einem Klecks Smetana), herabfallende Pelmeni, Dill und Pfefferkörner hinter den Inhalten, ein Nudelbrett mit Mehl, Teigkreisen, Nudelholz und einer Schüssel Pelmeni am unteren Rand (46 px Abstand unten), ein 🥟 neben dem App-Namen; Paletten „Mehlküche“ / „Sibirische Nacht“. Styles: `static/css/pelmeni.css`.

**Pasta** („Pasta Day“, `?theme=pasta`): Menüleiste in Amalfi-Petrol mit Tagliatelle, die an einer Holzstange trocknen, tomatenrote Buttons, jeder Avatar wird zum Teller Spaghetti (die Initiale liegt auf einer Burrata), herabfallende Farfalle, Penne, Fusilli, Muschelnudeln, Basilikum und Parmesan, eine blau-weiß gestreifte Tischdecke mit Spaghettitopf, Sieb, einem Glas Penne, Parmesan und einem Teller am unteren Rand (46 px Abstand unten), ein 🍝 neben dem App-Namen; Paletten „Zitronenküche“ / „Trattoria-Nacht“. Styles: `static/css/pasta.css`.

**GTA-VI-Hommage** („Food Order in Vice City“, `?theme=gta`): eigene Zeichnungen im Miami-Neon-Stil, keine Inhalte aus dem Spiel (keine Logos, Figuren, Schriften oder Grafiken von Rockstar). Menüleiste von Nachtviolett zu Neonpink mit flackernden Neonröhren an der Unterkante, pinke Buttons, jeder Avatar wird zur gestreiften Synthwave-Sonne (die Initiale darauf), herabfallende Dollarscheine und Palmwedel, eine Ocean-Drive-Skyline mit Art-déco-Hotels, Palmen und Meer am unteren Rand (52 px Abstand unten, nachts mit Neonrand), ein 🌴 neben dem App-Namen; Paletten „Sonnenuntergang“ / „Neonnacht“. Das (i)-Fenster enthält eine Hommage aus Sicht eines Fans, der seit GTA V (2013) gewartet hat. Styles: `static/css/gta.css`.

**Pokémon-Hommage** („A Wild Lunch Appeared!“, `?theme=pokemon`): eine Verbeugung vor den 151 und der Roten, Blauen und Gelben Edition für den Game Boy, als eigene Pixel-Grafik – keine Pokémon, kein Poké Ball, keine Logos, Sprites, Musik oder Slogans aus den Spielen. Die vier Grüntöne des alten Handheld-Bildschirms (Pixel scharf gerendert), dunkelgrüne Menüleiste mit roten, blauen und gelben Spielmodulen an einem Link-Kabel, Buttons in der Farbe der A/B-Knöpfe, jeder Avatar wird zum kleinen grünen Handheld-Bildschirm mit der Initiale, herabfallende Pixel-Herzen, -Sterne, -Noten und -Blätter, hohes Pixel-Gras mit Blumen in den drei Editionsfarben am unteren Rand (40 px Abstand unten), ein 🎮 neben dem App-Namen; Paletten „Schulbusfenster“ / „unter der Bettdecke mit Taschenlampe“. Das (i)-Fenster enthält eine Hommage aus Sicht eines 90er-Kindes. Styles: `static/css/pokemon.css`.

**Triple-X** („Triple-X: Extreme Lunch“, `?theme=triplex`): eine Verbeugung vor den xXx-Actionfilmen, als eigene Zeichnungen – nichts aus den Filmen (kein Logo, keine Szenenbilder, keine Porträts); die Stars kommen nur als Anspielung vor: Vin Diesel als Kanister Diesel und mit „Family“, Ice Cube als Eiswürfel überall, mit Ghettoblaster und „Today was a good day“. Hinter allem pulsiert ein riesiges XXX (drei Schablonen-X mit eisblauem Schatten, fast bildschirmbreit) wie ein Bass-Beat: ein starker Schlag, ein schwächerer, dann Pause, alle 1,8 Sekunden; nur Größe und Deckkraft ändern sich, es liegt noch hinter dem Herabfallenden. Menüleiste von Gunmetal zu Glutorange mit einem Absperrband („XXX / EXTREME LUNCH / NO SAFETY NET“) an der Unterkante, orange Buttons, eisblaue Links und Fokusrahmen, jeder Avatar wird zum Gunmetal-Abzeichen mit orangem Schablonen-X (die Initiale weiß darauf), herabfallende Eiswürfel, Diesel-Tropfen und Schablonen-X hinter den Inhalten, ein Stunt-Hof am unteren Rand mit Sprungrampe, Reifenstapel, Dieselfass, Feuertonne, Kühlbox „ICE“, Ghettoblaster und einer Betonbarriere mit „XXX“-Tag (52 px Abstand unten, nachts mit orangem Rand), ein 🕶️ neben dem App-Namen; Paletten „Stunt-Tag“ / „Nachteinsatz“. Das (i)-Fenster enthält eine Hommage voller Anspielungen auf beide („straight outta Compton“, „a quarter mile at a time“, „a full can of diesel“, „keep it ice cold“, „check your order before you wreck your order“, „It’s family.“). Styles: `static/css/triplex.css`.

**Money** („Payday“, `?theme=money`): geldgrüne Menüleiste mit feinem Banknoten-Guilloche, Goldkante und Goldmünzen an einer Kette, grüne Buttons, jeder Avatar wird zur Goldmünze (die Initiale darauf geprägt), herabfallende Euromünzen und Geldscheine, Münzstapel, Geldbündel und Goldbarren am unteren Rand (52 px Abstand unten), ein 💰 neben dem App-Namen; das „Du schuldest noch“-Badge in der Menüleiste wird golden und pulsiert, Dialoge bekommen einen Goldrahmen; Paletten „druckfrische Scheine“ / „Tresor bei Nacht“. Außer per Link schaltet er sich als Witz selbst ein, wenn jemand auf einer Bestellung den PayPal- oder Wero-Dialog öffnet, und das Bestätigen der Zahlung beendet ihn wieder (siehe „Ka-ching! beim Bezahlen“ in Abschnitt 8); seine Karte auf `/themes` sagt das (`linkWhen` in `theme-info.js`). Styles: `static/css/money.css`.

**Übersicht `/themes`:** Eine versteckte Seite (nirgends verlinkt, nur nach Login) listet alle Looks als Karten: Saison-Looks in der Reihenfolge, in der sie als Nächstes kommen, mit Regel, aktuellem bzw. nächstem Zeitraum (aus `theme.js` berechnet), Zahl der Besucher und Rufwort; danach die Link-Looks, Symbolics und der Standard-Look. Jede Karte hat einen Knopf, der das Dashboard mit `?theme=…` in einem neuen Tab öffnet, und den Link zum Kopieren. Die Karten entstehen im Browser aus `window.yyTheme` (`theme.js`), `window.yyThemeInfo` (`theme-info.js`) und `yyVisitors.castOf()` (`visitors.js`) – ein neuer Look erscheint dort also von selbst.

- **Vorschau per Link:** `?theme=pizza`, `?theme=mario`, `?theme=easter`, `?theme=garlic`, `?theme=halloween`, `?theme=muertos` bzw. `?theme=christmas` (und die Link-Looks `?theme=pelmeni`, `?theme=pasta`, `?theme=gta`, `?theme=pokemon`, `?theme=triplex`, `?theme=money`) an die URL einer beliebigen Seite hängen (z. B. `/orders/dashboard?theme=pizza`, bzw. `&theme=pizza`). Der Parameter übersteht beide Login-Schritte und wird danach aus der Adressleiste entfernt. Die Vorschau gilt nur für diesen Browser-Tab, bis er geschlossen wird (`sessionStorage`, `yy-theme-preview` = Name des Looks) – eine vergessene Vorschau bleibt also nicht über den Anlass hinaus hängen. `?theme=default` beendet sie vorher.
- **Info-Knopf:** Solange ein besonderer Look aktiv ist (auch der Symbolics-Modus), steht in der Menüleiste ganz vorne in der rechten Gruppe ein (i)-Knopf. Er öffnet ein Bootstrap-Modal mit dem Anlass in ein paar Sätzen, dem Zeitraum, einem Hinweis auf die Besucher samt Rufwort und – bei einer Vorschau – dem Hinweis, wie sie endet. `static/js/theme-info.js` setzt den Knopf per Skript in jede Seite mit Menüleiste (Formularseiten, deren Leiste nur den App-Namen zeigt, bekommen rechts eine eigene Gruppe) und blendet ihn ein, aus oder um, sobald sich `data-yy-theme` ändert. Die Texte stehen in `INFO` in derselben Datei; Seiten ohne Menüleiste (Login, Namenseingabe, Startseite, Release Notes) haben keinen Knopf.
- **Hinweis im Symbolics-Modus:** Symbolics verdeckt die Saison-Looks. Damit auch diese Nutzer sie mitbekommen, erscheint auf jeder Seite unten rechts (über der Kommandozeile) ein Fenster „Incoming message“, solange Symbolics an ist und das Datum einen Saison-Look vorsieht – mit dem Anlass und dem Knopf „Switch to the standard look“. Der schaltet Symbolics an Ort und Stelle ab (ohne Neuladen, Eingaben bleiben erhalten; ohne JavaScript führt der Link auf `?theme=default`), danach ist der Saison-Look zu sehen; `symbolics` tippen bringt den Modus zurück. „Not now“ (×) blendet den Hinweis für den Rest dieses Anlasses aus (`localStorage`, `yy-season-hint-dismissed` = z. B. `christmas:2026`, bei Knoblauch mit Monat, weil er zweimal im Jahr kommt); beim nächsten Anlass erscheint er wieder. Derselbe Weg zurück steht im (i)-Fenster des Symbolics-Modus. Umgesetzt in `theme-info.js` (über `window.yyTheme` aus `theme.js`), Styles in `symbolics.css`.
- **Vorrang:** Vorschau in diesem Tab › eingeschalteter Symbolics-Modus › Look des Tages (einzelne Aktionstage vor mehrwöchigen Festen) › normaler Look. Wer Symbolics an hat, behält es also auch in der Saison; Ausschalten (`symbolics` tippen oder `?theme=default`) führt zum Look des Tages zurück. Einen Schalter, um einen Look abzuwählen, gibt es nicht.
- Bei „Bewegung reduzieren“ im Betriebssystem (`prefers-reduced-motion`) fällt und schwebt nichts, Girlanden, Kerzen und Lichter stehen still und es kommen keine Besucher.
- Alle Regeln sind auf `html[data-yy-theme="…"]` des jeweiligen Looks beschränkt, die Dateien wirken also sonst nicht. Alle Bilder (Hüte, Ohren, Masken, Girlanden, Herabfallendes, Ränder unten) sind Inline-SVGs in CSS-Variablen (keine zusätzlichen Requests). Das Herabfallende liegt mit `z-index: -1` hinter allen Karten; nichts davon fängt Klicks ab.

### Besucher

Während eines Looks kommt alle 1–5 Minuten (zufällig) ein Besucher über den Bildschirm, nie zweimal derselbe hintereinander. Der Auftritt in der Spalte „Fliegt“ kommt doppelt so häufig wie die anderen (bei Knoblauch der tanzende Knoblauch, bei GTA die Verfolgungsjagd, bei Mario der springende Koch).

| Look (Skript) | Fliegt durch die obere Hälfte | Am unteren Rand entlang | Lässt sich von oben herab | Schaut vom Rand herein und winkt | Rufwort |
|---|---|---|---|---|---|
| Pizza (`pizza.js`) | Pizza dreht sich wie eine Frisbee | Pizzastück tanzt; Pizzabäcker wirft Teig | Pizzastück an einem Käsefaden | Pizzastück | `pizza` |
| Super-Mario-Hommage (`mario.js`) | Vogel mit einem Stück Pizza im Schnabel | springender Pixel-Koch mit zwei Münzen (doppelt so häufig); grimmiger Brokkoli | Ziegelblock an der Kette, aus dem eine Münze springt | Pixel-Koch | `mario` |
| Ostern (`easter.js`) | Osterhase im Ei-Heißluftballon | Osterhase hoppelt mit Körbchen; Küken tanzt | – | Osterhase oder Küken im Ei | `hoppel` |
| Knoblauch (`garlic.js`) | Fledermaus auf der Flucht | Knoblauchknolle tanzt | Knoblauch an der Schnur | Vampir („Ugh, garlic!“) oder Knoblauchknolle | `knoblauch` |
| Halloween (`halloween.js`) | Hexe auf dem Besen mit schwarzer Katze | Skelett mit Fliege tanzt; Gespenst schwebt | Spinne | schwarze Katze oder Gespenst („Boo!“) | `spuk` |
| Día de los Muertos (`muertos.js`) | Schwarm Monarchfalter | Catrina tanzt; Skelett mit Blumenkranz spielt Gitarre | – | Skelett im bestickten Hemd oder die Catrina | `calavera` |
| Weihnachten (`christmas.js`) | Weihnachtsmann im Schlitten mit zwei Rentieren | Weihnachtsmann oder Rentier tanzt | – | Weihnachtsmann oder Rentier | `hohoho` |
| Pelmeni, nur per Link (`pelmeni.js`) | Pelmen surft auf einem Holzlöffel | Parade aus Gyoza, Ravioli und Pelmen; Pelmen mit Dillfrisur tanzt | Gabel mit aufgespießtem Pelmen | Pelmen mit Smetana-Häubchen | `pelmeni` |
| GTA-VI-Hommage, nur per Link (`gta.js`) | Hubschrauber mit Suchscheinwerfer | Verfolgungsjagd Sportwagen und Polizeiauto (doppelt so häufig); Speedboot | Geldsack am Seil | Flamingo mit Sonnenbrille | `vicecity` |
| Pokémon-Hommage, nur per Link (`pokemon.js`) | Donut mit Flügeln | wilder BURGLIN mit Textbox „A wild BURGLIN appeared!“; tanzender Taco; hüpfendes, dampfendes Grillhähnchen („A wild BROILER appeared!“, goldbraun wie mit dem Super Game Boy eingefärbt) | Spielmodul (rot, blau oder gelb) am Link-Kabel | Reisbällchen | `pokemon` |
| Triple-X, nur per Link (`triplex.js`) | Stuntfahrer im Mantel mit Fellkragen auf dem Motorrad, Flamme aus dem Auspuff, ab und zu ein Rückwärtssalto | schwarzes Muscle-Car mit Flammen; tanzender Diesel-Kanister mit Sonnenbrille und dem typischen X auf der Seite („No colleagues. Only family.“); hüpfender Eiswürfel mit Sonnenbrille und Goldkette („Today was a good day.“) | Triple-Burger am Windenhaken | Filmklappe „LUNCH, TAKE XXX“, die klappt | `xxx` |
| Money, nur per Link (`money.js`) | Schwarm Geldscheine mit Flügeln (doppelt so häufig) | Sparschwein trabt, über dem Schlitz hüpft eine Münze; große Münze rollt vorbei | Münze mit Klebeband an der Angelschnur, wird wieder hochgerissen | leeres Portemonnaie mit Motte und Kassenbon „€0.00“ | `kaching` |
| Pasta, nur per Link (`pasta.js`) | Schwarm Farfalle | Fleischbällchen mit Spaghetti-Haaren tanzt; Parade aus Penne, Fusilli und Muschelnudel | Fleischbällchen an einem Spaghetti | Fleischbällchen | `pasta` |

- Zeitplan, Bewegungen und Rufwort steuert `static/js/visitors.js`; die Skripte der Looks (`static/js/*.js` aus der Tabelle) zeichnen nur die Figuren und melden sie mit `yyVisitors.add(...)` an (alle laden mit `defer`, `visitors.js` zuerst).
- Das Rufwort tippt man außerhalb eines Formularfelds; es ruft sofort einen Besucher, aber nur während des passenden Looks.
- Der nächste Termin steht in `sessionStorage` (`yy-visitor-next`), damit der Rhythmus über Seitenwechsel hinweg weiterläuft statt bei jedem Klick neu zu starten; ist er beim Laden einer Seite schon fällig, kommt der Besuch 3 Sekunden später. Fällt er in eine Zeit, in der der Tab im Hintergrund ist, kommt er 3 Sekunden nach der Rückkehr. Beim ersten Aufruf einer Vorschau (`?theme=…`) erscheint der erste Besucher schon nach 3 Sekunden, ebenso wenn sich ein Look ohne Seitenwechsel einschaltet (der Money-Look beim Öffnen eines Bezahldialogs, ein Saison-Look beim Ausschalten von Symbolics).
- Die Figuren sind Inline-SVGs, fangen keine Klicks ab (`pointer-events: none`) und werden danach wieder entfernt. Bewegung über die Web Animations API, Arme, Beine, Ohren und Flügel per CSS (`.yy-v-*` in `static/css/visitors.css`); der Faden beim Herablassen ist `.yy-visitor-drop::before` (Farbe und Stärke pro Besucher).

### Easter Egg: Symbolics-Modus

Ein versteckter dritter Look im Stil von symbolics.com, der ersten jemals registrierten .com-Domain: Neon-Retro-Terminal mit Scanlines auf Schwarz, leuchtenden cyanfarbenen Überschriften und Rahmen, grüner Monospace-Schrift, Magenta- und Gelb-Akzenten, Fenstertiteln mit drei Punkten und einer Kommandozeile am unteren Rand (`C:\YATTA-YAM-YAM\ORDERS\DASHBOARD>`), die anzeigt, welchen Befehl ein Klick auf das Element unter dem Mauszeiger ausführen würde – und die sich auch wirklich bedienen lässt.

- **Effekte wie auf symbolics.com:** Die Haupt-Buttons (`.btn-primary`, außer den kleinen `.btn-sm` in Zeilen) blinken im Wechsel Magenta, Cyan, Gelb, Grün und stehen still, sobald der Mauszeiger darauf ist; das Glühen der Fenster (Karten, Bestellkarten, Zusammenfassungen, Dialoge) wird stärker und wieder schwächer, benachbarte Karten versetzt; Menüleiste und Kommandozeile pulsieren, eine Warnkarte gelb; das Schuld-Badge in der Menüleiste blinkt Magenta/Gelb; große Überschriften und der App-Name flackern ab und zu wie eine Neonröhre; andere Buttons flackern beim Zeigen kurz auf. Farbwechsel höchstens zweimal pro Sekunde, das Glühen liegt auf einer `::after`-Ebene, deren Deckkraft animiert wird (kein Neuzeichnen der Seite). Mit `prefers-reduced-motion` steht alles still.
- **Kommandozeile** (`static/js/symbolics.js`, ersetzt die reine Anzeige aus `theme.js`): Klick auf die Zeile oder `/` außerhalb eines Formularfelds (nicht bei offenem Dialog), Befehl tippen, Enter. Hatte die Zeile beim Verlassen einer Seite den Fokus (Befehl, mit `RUN` abgeschicktes Formular, Zurück-Taste des Browsers), hat sie ihn auf der nächsten Seite wieder (`sessionStorage`, `yy-terminal-focus`) – man kann also durchgehend mit der Tastatur arbeiten. Bild↑/Bild↓ scrollen die Seite, ohne die Zeile zu verlassen (mit Shift das Ausgabefenster).
  - `OPEN "<Link>"`, `RUN "<Button>"`, `SELECT "<Option>"` (Checkbox/Radio), `EDIT "<Feld>"` (springt ins Feld) – die Namen sind genau das, was die Zeile beim Zeigen anzeigt (`aria-label`, `title`, Label des Felds bzw. die Beschriftung davor, Platzhalter, Text; ab 40 Zeichen mit „…“ gekürzt). Groß-/Kleinschreibung egal, Anführungszeichen optional. Berücksichtigt werden nur sichtbare, nicht deaktivierte Elemente außerhalb von `aria-hidden`.
  - **Tab** vervollständigt das erste Wort (Befehle) bzw. den Namen; ohne Befehl wird die ganze Eingabe unter allen Namen gesucht (`pizza` + Tab → `OPEN "OPEN 27 Nov 2026 Pizza Palace Created b…"`). Ein Treffer wird ausgeschrieben, mehrere werden über der Zeile gelistet und so weit ergänzt, wie sie übereinstimmen; erneutes Tab geht sie der Reihe nach durch (Shift+Tab rückwärts), ebenso ↑/↓, solange die Liste offen ist; Enter führt den gewählten Eintrag aus (ein gewählter Befehl, der noch einen Namen braucht, bleibt nur in der Zeile stehen). Ein Klick auf einen Eintrag setzt ihn in die Zeile. Bei leerer Zeile springt Tab wie gewohnt zum nächsten Element.
  - **Enter** führt einen exakten Treffer aus oder den einzigen Namen, der mit der Eingabe beginnt bzw. ein Wort hat, das damit beginnt. Sonst erscheint eine Meldung: `LINK NOT FOUND: "CLOSED 99"` (mit „Did you mean“-Vorschlägen, falls ein Name die Eingabe enthält) oder bei mehreren Treffern die Liste zur Auswahl. Ein bloßer Name ohne Befehl wird nur bei exaktem Treffer ausgeführt.
  - Weitere Befehle: `OPEN #12` bzw. `#12` (öffnet Bestellung 12, nachdem ein Abruf im Hintergrund geprüft hat, dass es sie gibt), `DIR [OPEN|RUN|SELECT|EDIT|<Name>]` (Liste wie bei DOS), `LS -LA` (dasselbe im Unix-Format: Links als Symlinks mit Ziel, Buttons als ausführbare Dateien, Felder als Dateien), `CD "<Link>"`, `CD ..`/`BACK`, `FORWARD`, `HOME`, `CLS`, `WHOAMI`, `DATE`, `ECHO`, `EXIT` (schaltet Symbolics über `window.yyTheme.useStandard()` ab). Unbekanntes: `BAD COMMAND OR FILE NAME`; ein Fehler im Code eines Befehls: `SEGMENTATION FAULT (CORE DUMPED)`.
  - **Hilfe:** `HELP`, `--help`, `-h` und `/?` listen die Befehle; `<Befehl> --help` zeigt die Kurzhilfe (Aufruf, Zweck, andere Namen), `MAN <Befehl>` die Manpage im klassischen Layout – auch für Befehle, die `HELP` nicht listet. Die Befehle stehen in einem Register (`define()` mit Aufruf, Zweck, Manpage-Text, Zeile für `HELP`, Vervollständigung der Argumente, `hidden` für die Überraschungen); Tab vervollständigt alle nicht versteckten Befehle, eigene Aliase und bei `MAN`, `THEME` und `DIR` auch das Argument.
  - **Shell-Komfort:** `|` leitet die Ausgabe eines Befehls an den nächsten (`HISTORY | GREP OPEN`, `LS -LA | GREP LRWX`, `FORTUNE | COWSAY | LOLCAT`; Befehle, die erst Daten laden, werden abgewartet). `HISTORY` (`-C` leert), `!!`, `!N`, `!-N`, `!Text`; Strg+R sucht rückwärts im Verlauf (`(REVERSE-I-SEARCH)`), Strg+L leert, Strg+C bricht die Eingabe oder ein laufendes Programm ab (ohne markierten Text; mit Markierung kopiert es wie gewohnt). `ALIAS LL='LS -LA'`, `ALIAS`, `UNALIAS <Name>`/`-A`; Aliase bleiben pro Browser (`localStorage`, `yy-terminal-aliases`).
  - **Programme** (`static/js/symbolics-apps.js`, über `window.yySymbolics.define()`; brauchen nichts Neues vom Server – was sie zeigen, kommt von der Seite oder aus Seiten der App, die im Hintergrund abgerufen werden):
    - In `HELP`: `GREP <Text>` (alias `FIND`; markiert alle Fundstellen über die CSS Custom Highlight API, ohne das DOM zu ändern, Enter auf leerer Zeile springt weiter, `GREP` allein hebt auf; nach `|` filtert es Zeilen), `ORDER <Ort>` (öffnet „New Order“ mit diesem Restaurant ausgewählt, sonst „New restaurant…“ mit vorausgefülltem Namen), `PS` und `TOP`/`HTOP` (die Bestellungen des Dashboards als Prozesse: PID = Bestellnummer, %CPU = Teilnehmer; `TOP` als Vollbild, alle 5 s neu, ↑/↓ wählen, Enter öffnet, K „tötet“, Q beendet), `OWE` (was man noch zahlen muss, aus der Liste der Startseite), `CALC <Rechnung>` (alias `BC`; + - * / % ^ und Klammern ohne `eval`, Komma als Dezimalzeichen; allein öffnet es den Zahlungsrechner), `THEME [LIST|<Look>]` (Vorschau eines Looks per `?theme=`), `NEOFETCH` (Systeminfos mit ASCII-Logo).
    - Versteckt, für Admins: `VIM`/`VI` (Vollbild-Editor mit Normal-, Einfüge- und Befehlsmodus; raus nur mit `:q!`, `:wq`, `ZZ`, `ZQ` – oder auf dem Handy per Knopf; wer herumirrt, bekommt Hinweise bis zum Stack-Overflow-Zitat; `NANO`/`EMACS` öffnen mit einem Seitenhieb ebenfalls Vim), `SL` (eine Dampflok fährt über den Bildschirm, Strg+C wirkt nicht), `CMATRIX` (Matrix-Regen mit „WAKE UP, …“), `REBOOT` (BIOS-Startbildschirm, danach lädt die Seite neu), `SHUTDOWN` (Herunterfahren bis „It's now safe to turn off your computer.“), `UPTIME`, `PING <Host>` (Antwortzeiten in Minuten, Strg+C stoppt), `KILL`, `RM`, `MAKE` (`make love` → „NOT WAR?“, `make coffee` → 418), `SSH`, `FORTUNE`, `COWSAY`, `LOLCAT`, `JUKEBOX` (siehe [Jukebox](#easter-egg-jukebox-tippen)), dazu `XYZZY` und `HELLO`.
    - Versteckt, in eigener Datei (`static/js/symbolics-towel.js`): `TELNET <Host> [<Port>]`. `telnet towel.blinkenlights.nl` oder `telnet towel.broiler.de` (Groß-/Kleinschreibung und Port egal, immer verfügbar) zeigt die Verbindungszeilen (`TRYING …`, `CONNECTED TO …`, `ESCAPE CHARACTER IS '^]'.`) und dann im Vollbild den Film „Broiler Bros“: eine Hommage an Simon Jansens Star-Wars-ASCIImation, die viele von `telnet towel.blinkenlights.nl` kennen, mit eigener Geschichte und ohne Material aus dem Original (keine Frames, kein Logo, keine Figuren, keine Musik). Auf Deutsch: blaue Einleitungszeile, Titel, ein schräg in die Sterne laufender Lauftext („Episode V – Die Rückkehr der Broiler Bros“, das Broiler-Ritual am Freitag), dann ASCII-Szenen in Kapiteln – die Bestellung auf der Bestellseite, Niks Anruf beim Rosmarin Grill, der Weg zum Edeka, der Verkäufer, der sich verzählt, Pauls Broiler-Ruf, das Festmahl mit Musik – und als Finale Pommes, die vom Himmel fallen und sich am Boden stapeln (Canvas), mit tanzenden Hähnchenkeulen in einer Polonaise; zum Schluss der Abspann mit Link auf asciimation.co.nz. Leertaste, Enter, → oder Tippen springen zur nächsten Szene (der Hinweis dazu am unteren Rand verschwindet dann sofort); Esc, Q, Strg+C oder Strg+] (auf dem Handy der Knopf `^]`) trennen die Verbindung. Ohne Eingabe läuft der Film gut zwei Minuten und endet mit `CONNECTION CLOSED BY FOREIGN HOST.` Bei `prefers-reduced-motion` steht alles auf einer Seite zum Scrollen. Andere Hosts bekommen Sprüche wie bei `SSH` (`telnet kitchen`, `telnet localhost`, andere „towel“-Hosts: „DON'T PANIC.“). Styles: Abschnitt „TELNET“ in `symbolics.css`; damit der Film auch auf einem hochkant gestellten Bildschirm passt, richtet sich der Titel nach Breite und Höhe (`min(13vw, 20vh)`) und die Perspektive des Lauftexts nach der Höhe.
    - Bildschirmschoner: Nach 10 Minuten ohne Eingabe (sichtbarer Tab, kein offener Dialog, nicht bei `prefers-reduced-motion`) kommt der Matrix-Regen; jede Taste, Maus- oder Touch-Bewegung beendet ihn.
    - Vollbild-Programme liegen als Ebene über allem in der Kommandozeile, bekommen die Tasten (die Seite und das Rufwort `symbolics` nicht) und geben den Fokus beim Schließen an die Zeile zurück.
  - **Chat** (`static/js/symbolics-chat.js`, Server: `ChatController`/`ChatService`, siehe Routen): `CHAT` öffnet den Kanal `#lunch` für alle Eingeloggten als Vollbild im IRC-Stil – Zeitstempel, farbige Nicknamen (jeder Name eine eigene Farbe), `/me <Aktion>`, `/who`, `/clear`, `/join #kitchen`, `/help`, `/quit` oder Esc; Tab vervollständigt Namen, ↑/↓ holen eigene Zeilen zurück; wer kommt und geht, steht als `-!-`-Zeile im Verlauf, ebenso ein Datumswechsel. Erwähnungen des eigenen Namens sind gelb hinterlegt. `WALL <Text>` schreibt nach `#lunch`, ohne den Chat zu öffnen (auch `FORTUNE | WALL`), `WHO` listet, wer die Kommandozeile gerade offen hat.
    - Der Browser fragt nur im Symbolics-Modus nach neuen Nachrichten: alle 3 s bei offenem Chat, sonst alle 20 s (60 s in einem versteckten Tab), sofort wieder beim Zurückkehren in den Tab. Neue Nachrichten zeigt die Kommandozeile rechts statt „System status: online“ blinkend an („2 new messages · type chat“ bzw. „Message for you“ bei einer Erwähnung); ein Klick darauf öffnet den Chat. Die zuletzt gesehene Nachricht steht pro Browser in `localStorage` (`yy-chat-seen`), andere Tabs ziehen mit; beim allerersten Mal gilt nichts Altes als neu.
    - Zeilen gehen der Reihe nach raus; sagt der Server 429, wartet der Browser `retryAfter` ab und schickt sie dann (nichts geht verloren, die Reihenfolge bleibt). Alles wird als Text angezeigt, nie als HTML.
  - **Küchen-Bot:** `TALK` (oder `TALK KITCHEN`, `ELIZA`, `/join #kitchen`) öffnet `#kitchen` im selben Fenster – ein kleiner Bot im ELIZA-Stil, der nur im Browser läuft (niemand liest mit, nichts geht an den Server). Er antwortet auf Deutsch oder Englisch, je nachdem, wie man schreibt, kennt die offenen Bestellungen (über die Dashboard-Abfrage von `symbolics-apps.js`) und die Uhrzeit, hat Meinungen zu Pizza, Ananas, Salat und Kaffee, erzählt Witze und spiegelt Sätze wie „Ich bin müde“ zurück; „tschüss“ beendet das Gespräch.
  - **SUDO** klappt nie, sorgt aber für Unterhaltung: `sudo make me a sandwich` → „OKAY.“ und Sandwiches steigen auf; `sudo rm …` → gespielter Absturz mit Lösch-Protokoll, Glitch-Effekt und Kernel Panic („OUT OF LUNCH“), dann Entwarnung; alles andere fragt nach dem Passwort (unsichtbar wie bei sudo, Esc bricht ab) und meldet nach drei Versuchen „… IS NOT IN THE SUDOERS FILE. THIS INCIDENT WILL BE REPORTED.“ mit rotem Alarm, wackelnder Seite, Status „INTRUDER ALERT“ und einem zufälligen Nachsatz. Passwörter landen nicht im Verlauf.
  - Ausgabefenster „Dynamic Lunch Listener“ über der Zeile (`role="log"`, `aria-live`), schließt mit Esc, Klick daneben oder nach einem ausgeführten Befehl; ohne offene Liste holen ↑/↓ frühere Befehle zurück (`sessionStorage`, `yy-terminal-history`, 50 Einträge, übersteht Seitenwechsel im Tab). Eigener Block-Cursor (der echte ist ausgeblendet), auf dem Handy 16 px Schrift gegen das Zoomen und ein gekürzter Prompt (`C:\…\DASHBOARD>`).
  - Beim Einschalten (nicht beim Laden einer Seite) fährt der Bildschirm hoch wie ein alter Röhrenmonitor.

- **Ein/aus:** irgendwo außerhalb eines Formularfelds `symbolics` tippen oder auf `/version` 7-mal hintereinander auf das Versions-Badge tippen (funktioniert auch auf dem Handy).
- **Per Link:** `?theme=symbolics` an die URL einer beliebigen Seite hängen (z. B. `/orders/12?theme=symbolics`, bzw. `&theme=symbolics`, wenn die URL schon Parameter hat); `?theme=default` schaltet zurück (und beendet auch eine Saison-Vorschau). Der Parameter übersteht beide Login-Schritte. Sobald die Wahl gespeichert ist, entfernt `theme.js` ihn aus der Adressleiste, damit Neuladen oder Kopieren der URL nicht erneut umschaltet.
- Die Wahl wird pro Browser in `localStorage` gespeichert (`yy-theme` = `symbolics`); andere offene Tabs ziehen mit. Ist der Speicher blockiert, gilt der Modus nur für die aktuelle Seite.
- Styles: `static/css/symbolics.css`. Alle Regeln sind auf `html[data-yy-theme="symbolics"]` beschränkt, die Datei wirkt also sonst nicht. In diesem Modus ist `data-bs-theme` unabhängig von der Systemeinstellung immer `dark`.
- Die [Jukebox](#13-jukebox) erscheint als Terminal-Programm `JUKEBOX.EXE`.
- In den Release Notes (ab 1.13.0) nur angedeutet, ohne zu verraten, wie man den Modus einschaltet.

---

## 13. Jukebox

Eine versteckte Musikecke: Songs werden auf der versteckten Seite `/music` hochgeladen, und ein Link mit `?music=3,7,12` lässt unten rechts auf jeder Seite der App eine kleine Jukebox aufploppen, die genau diese Songs spielt. Wie alle versteckten Funktionen steht sie auf `/links`. Die Release Notes (ab 1.15.0) deuten sie nur an („Something's spinning in the corner …“: ein Diner der 50er, A1, „think inside the box“), ohne sie zu nennen oder zu verraten, wie man sie findet.

### Die versteckte Seite `/music`

`music.html`, `MusicController`, `SongService`. Nirgends verlinkt; ohne Namens-Cookie schickt sie Besucher zur Namenseingabe und danach zurück.

- **Hochladen:** eine oder mehrere Dateien auf einmal, mit einem Datum für alle (Standard: heute) und einem Album für alle (Standard: „Unsorted“). Erlaubt sind MP3, M4A/AAC, OGG/Opus, WAV, FLAC und WebM, bis 50 MB pro Datei. Der Typ wird an den ersten Bytes der Datei erkannt, nicht am Namen oder an der Angabe des Browsers; alles andere wird mit Meldung abgelehnt. Der Titel kommt aus dem Dateinamen (ohne Endung, `_` → Leerzeichen). Dieselbe Datei zweimal (gleicher SHA-256) wird nur einmal gespeichert – die Seite meldet, dass sie schon da war.
- **Liste:** die Songs nach Album gruppiert: jedes Album nach Namen (Groß-/Kleinschreibung egal), auch leere, danach **Unsorted** mit den Songs ohne Album (fehlt, wenn leer, außer es gibt gar keine Alben; alle Songs aus der Zeit vor den Alben stehen anfangs dort). Eine Reihe Knöpfe darüber springt zu einem Album (mit der Zahl seiner Songs). Innerhalb einer Gruppe stehen die Songs mit dem neuesten Datum zuerst, jeweils mit Titel, Datum, Format und Größe, wie oft er in der Jukebox lief (Tooltip: wann zuletzt), wer ihn hinzugefügt hat, einem Player und einem **Download**-Knopf (die Datei heißt wie der Titel; Zeichen, die Dateisysteme nicht mögen, werden ersetzt). Ein Song, der auf der Seite startet, pausiert die anderen und die Jukebox.
- **Alben** (`SongAlbum`, `SongAlbumService`): Jeder kann mit **New album** eines anlegen; Namen sind eindeutig (Groß-/Kleinschreibung und Leerzeichen egal), „Unsorted“ geht nicht. Nur wer ein Album angelegt hat, kann es **umbenennen** oder **löschen**; beim Löschen bleiben die Songs erhalten und kommen zurück nach „Unsorted“. Jedes Album und „Unsorted“ hat **Tick all** (kreuzt seine Songs für den Jukebox-Link an) und **Upload here** (wählt es im Upload-Formular und scrollt dorthin; ohne JavaScript tut der Link `/music?album=3#upload` dasselbe).
- **Einsortieren:** Jeder darf jeden Song einsortieren, es ändert sonst nichts: mit **Move** am Song (ein Menü mit den anderen Alben und „Unsorted“), direkt beim Hochladen (das Feld **Album** gilt für alle Songs des Uploads; eine Datei, die schon da ist, bleibt, wo sie ist) oder für mehrere Songs auf einmal: ankreuzen und unter dem Link-Generator **Move the ticked songs to** nutzen. Nach dem Verschieben springt die Seite zum Song bzw. zum Album.
- **Bearbeiten / Löschen:** nur wer einen Song hochgeladen hat, kann Titel und Datum ändern oder ihn löschen (samt Datei).
- **Link-Generator:** Songs in der Liste ankreuzen; sie erscheinen rechts in der Reihenfolge des Ankreuzens, ↑/↓ ändern die Reihenfolge, × nimmt einen heraus („All“/„None“ für alle). Dazu die Seite wählen, auf der der Link öffnet: Dashboard, Startseite, Archiv, Kontakte, diese Seite oder eine andere Seite der App (ein eingefügter Link behält seine eigenen Parameter und seinen `#Anker`; Links auf fremde Seiten werden abgelehnt). Der Link (z. B. `…/orders/dashboard?music=3,1,2`) lässt sich kopieren oder in einem neuen Tab öffnen. Höchstens 50 Songs pro Link.

### Die Jukebox (`?music=…`)

`static/js/jukebox.js` und `static/css/jukebox.css`, auf jeder Seite über `fragments/theme.html` eingebunden.

- `?music=3,7,12` an der URL einer beliebigen Seite (`&music=…`, wenn sie schon Parameter hat) öffnet die Jukebox mit diesen Songs in dieser Reihenfolge. Die Titel lädt sie über `GET /music/playlist`; unbekannte Ids fallen weg, ohne einen bekannten Song öffnet sich nichts.
- **Nichts spielt von selbst**, wenn ein Link geöffnet wird – im Büro soll ein Song erst nach einem Klick starten. Bis dahin pulsiert der Play-Knopf.
- Playlist, aktueller Song, Position und ob er lief oder die Jukebox verkleinert war, bleiben für den Rest des Tabs erhalten (`sessionStorage`, `yy-jukebox`): Auf der nächsten Seite ist die Jukebox wieder da, und ein laufender Song spielt an derselben Stelle weiter (wenn der Browser dort Ton ohne Klick erlaubt; sonst pulsiert der Play-Knopf). Sobald gespeichert, verschwindet der Parameter aus der Adressleiste, damit Neuladen oder eine kopierte URL sie nicht erneut öffnet.
- **×** oder `?music=off` schließt sie für den Tab, **−** verkleinert sie zu einer Pille mit kleiner Platte und Titel (ein Klick öffnet sie wieder).
- Bedienung: Play/Pause, zurück (an den Anfang des Songs, außer er hat gerade erst begonnen), weiter, Fortschrittsbalken, Songliste, Stummschalten und Lautstärke. Die Lautstärke gilt pro Browser (`localStorage`, `yy-jukebox-volume`); auf Touch-Geräten gibt es nur Stummschalten, den Rest machen die Tasten des Geräts. Nach dem letzten Song geht es zurück zum ersten und hält an; ein Song, der sich nicht abspielen lässt, wird beim Spielen übersprungen. Medientasten und Sperrbildschirm funktionieren über die Media Session API.
- Songs brauchen beide Login-Stufen: davor (und auf `/login`) wartet die Jukebox auf die nächste Seite.
- Position: fest unten rechts, unter Dialogen (`z-index` 1035). Solange der Wrapped-Hinweis erscheint (üblich 15. Dezember bis 31. Januar), sitzt sie über ihm, im Symbolics-Modus über der Kommandozeile und schiebt den Saison-Hinweis nach oben (`--yy-jukebox-space`, per `ResizeObserver` aus ihrer Höhe gesetzt). Wird nicht gedruckt.

### Der Look

- **Standard (hell, dunkel, Saison-Looks):** eine Jukebox der 50er – ein gewölbtes Holzgehäuse mit einem Rand aus Bubble-Lights, die durch die Farben laufen, solange ein Song spielt, eine Glaskuppel mit einer Platte, die sich dreht, und einem Tonarm, der auf sie schwenkt, ein cremefarbener Titelstreifen mit dem Wahlcode (A1…A9, B1…, wie die Tasten einer echten Jukebox), Chromknöpfe mit rotem Play-Knopf, Titelstreifen für die Songliste und ein Lautsprechergitter mit Stummschalter und Lautstärke. Das Plattenetikett nimmt die Akzentfarbe des Looks an (`--yy-accent`, z. B. rot zu Weihnachten, orange zu Halloween). Auf niedrigen Bildschirmen (Handy quer) fällt die Kuppel weg. Mit `prefers-reduced-motion` halten Lichter, Platte und Tonarm still.
- **Symbolics-Modus:** das Terminal-Programm `JUKEBOX.EXE` – ein Fenster mit den drei Punkten in der Titelleiste, ein Spektrum-Analyzer mit 16 Balken (grün → cyan → magenta) statt der Platte, die Songliste als DOS-Listing (`▶` vor dem aktuellen Song), eckige Neon-Knöpfe und -Regler; die Pille zeigt einen kleinen Equalizer. Alle Regeln stehen in `static/css/symbolics.css`.

### Easter Egg: `jukebox` tippen

Wer irgendwo außerhalb eines Formularfelds `jukebox` tippt (wie `symbolics`), öffnet die Jukebox mit dem **ersten Song** – dem mit dem ältesten Datum, bei gleichem Datum dem zuerst hinzugefügten – und sie spielt ihn sofort (Tippen ist eine bewusste Handlung, anders als das Öffnen eines Links; verweigert der Browser es trotzdem, pulsiert der Play-Knopf). Jedes weitere `jukebox` hängt einen **zufälligen Song, der noch nicht drin ist**, ans Ende der Liste; er leuchtet kurz auf, und eine verkleinerte Jukebox geht auf. Sind alle Songs drin (oder 50), wackelt die Jukebox kurz und sagt das anstelle von „Song 2 of 5“. So hinzugefügte Songs bleiben wie die Playlist eines Links für den Tab erhalten und zählen wie jede andere Wiedergabe.

- Server: `GET /music/pick?have=3,1` (`SongService.pick`): ohne `have` der erste Song, sonst ein zufälliger aus dem Rest; 204, wenn keiner mehr übrig ist.
- Browser: `jukebox.js` lauscht auf das Wort und stellt `window.yyJukebox.wish()` bereit, das der versteckte Symbolics-Befehl `JUKEBOX` nutzt (`symbolics-apps.js`; er antwortet `JUKEBOX.EXE STARTED. NOW PLAYING A1 "…"`, `INSERTED A2 "…"` oder `EVERY SONG IS IN THE JUKEBOX ALREADY.`).

### Wiedergaben zählen

Eine Wiedergabe zählt einmal pro Song-Start nach 30 Sekunden Zuhören, bei kürzeren Songs nach 90 %. Es zählt nur tatsächlich gehörte Zeit – sie wird in kleinen Schritten aus dem Fortschritt des Players aufaddiert, Vorspulen zählt also nicht. Dann schickt die Jukebox `POST /music/{id}/played` (mit CSRF-Token im Header, `keepalive`), und der Server erhöht `playCount` in einem einzigen Update um eins und setzt `lastPlayedAt` (`SongRepository.countPlay`). Wiedergaben auf der versteckten Seite selbst zählen nicht. Ein Song, der nach einem Seitenwechsel weiterspielt, behält seine gehörte Zeit und wird nicht doppelt gezählt.

### Dateien

Songs liegen als `<uuid>.<endung>` unter `music/` im Arbeitsverzeichnis (siehe [Datei-Uploads](#datei-uploads)), der Originalname lebt nur als Titel weiter. `/music/{id}/audio` und `/music/{id}/download` liefern sie mit dem beim Hochladen erkannten Typ aus, mit Range-Requests (206) zum Spulen, ETag (SHA-256) und `Cache-Control: private, max-age=30 Tage`; ein Dateiname, der aus dem Ordner herauszeigt, wird nie ausgeliefert.

---

## 14. Kleine Momente

Kleine Überraschungen, die sich gut anfühlen sollen: selten, verdient und ohne jemanden mit anderen zu vergleichen oder bloßzustellen. Meilensteine und Jahrestag nennen keine Beträge. Jeder Moment lässt sich über einen Link ausprobieren (siehe [Ausprobieren](#ausprobieren)).

### Danke sagen

`ThanksService`. Wer bei einer Bestellung mitgegessen hat (`OrderService.isParticipant`), kann ab dem Bestellen (Status ORDERED, CLOSED oder ARCHIVED) unter „My Summary“ einmal „🙏 Say thanks to …“ klicken (`POST /orders/{id}/thanks`). Bedankt werden der Ersteller, wer telefoniert hat (`FoodOrder.caller`, siehe *Als bestellt markieren*), und wer das Geld ausgelegt hat (`OrderService.getPayee`), jeder nur einmal („Say thanks to Otto, Paula and Nik“); man selbst nie. Wer alles selbst gemacht hat, sieht den Knopf nicht. Direkt nach dem eigenen „Paid“ leuchtet der Knopf kurz auf („Paid and done. Make their day:“). Beim Klick steigen ein paar Herzen auf, dann geht das Formular ab; danach steht dort „You said thanks to …“. Unter „All Participants“ steht ein 🙏 neben den Namen derer, die Danke gesagt haben.

Die Bedankten sehen auf dem Dashboard eine Karte „A little thank you“: pro Bestellung, wer Danke gesagt hat („Paula, Lea and 3 others say thank you for Pizzeria Roma“), neueste zuerst. „💛 Aww, thanks!“ schließt sie (`POST /orders/thanks/seen` setzt `AppUser.thanksSeenAt`); spätere Danke bringen sie zurück. Ohne Schließen fallen Danke nach 14 Tagen heraus (`ThanksService.CARD_DAYS`). Die Übersicht (`/`) zählt alle erhaltenen Danke („Thank-yous received“), Wrapped die des Jahres.

### The usual?

`UsualDishService`. Öffnet jemand eine offene Artikelbestellung (kein Cost split), in der er noch nichts gewählt hat, schlägt eine Karte über der Auswahl das Gericht vor, das er bei diesem Restaurant am häufigsten hatte (bei Bestellungen aus der Zeit vor den Restaurants: bei dieser Liste), genau so wie damals, mit Optionen und Kommentar. Ein Gericht zählt einmal pro Bestellung; bei Gleichstand gewinnt das zuletzt bestellte. Hatte er jedes nur einmal, fragt die Karte „Same as last time?“ statt „The usual?“.

Vorgeschlagen wird nur, was am Wochentag der Bestellung auf der Karte steht: dasselbe Item, sonst eines mit gleichem Namen (z. B. nach dem Kopieren der Liste für neue Preise), mit jeder Option von damals (per ID oder Name); bei Pflichtauswahl genau eine. Passt das häufigste Gericht nicht mehr, kommt das nächste. „Yes, please“ setzt Menge, Optionen und Kommentar im Auswahlformular und speichert es auf dem normalen Weg (`/orders/{id}/select`, mit allen Prüfungen). Das × schließt die Karte für diese Bestellung (im Browser gemerkt: `localStorage` `yy-card-usual-<id>`).

### Meilensteine

`MomentService.celebrateMilestone`. Kommt jemand zu einer Bestellung dazu (erstes Gericht gespeichert, ein vorgeschlagenes Gericht in die eigene Bestellung gelegt oder einem Cost split beigetreten), zählt der Server, an wie vielen Bestellungen er jetzt teilnimmt (`isParticipant`, jeder Status). Ist das die 1., 10., 25., 50., 100., 150., 200., 250., 300., 400., 500., 750. oder 1000. (danach jede 250.) und noch nicht gefeiert (`AppUser.milestoneCelebrated`), zeigt die Bestellseite eine Feier mit Konfetti: „Your 10th order!“, wann, womit und wo alles anfing, das Lieblingsgericht (wenn öfter als einmal) und wie viele verschiedene Restaurants es bisher waren. Die erste Bestellung begrüßt nur („Welcome to the table“). Eine Auswahl zu ändern löst nichts aus, und alles herauszunehmen und wieder hineinzulegen feiert nicht noch einmal.

### Jahrestag

`MomentService.anniversary`. Ein Jahr (zwei, drei …) nach dem Tag, an dem jemand zu Yatta-Yam-Yam kam (`AppUser.registeredAt`; bei Nutzern aus der Zeit vor dieser Spalte das Datum der ersten Bestellung), zeigt das Dashboard am Tag selbst und an den sechs Tagen danach eine Karte „One year of Yatta-Yam-Yam!“ mit Konfetti und der Geschichte bisher: Bestellungen, Restaurants, Lieblingsgericht und womit alles anfing. Wer an einem 29. Februar kam, feiert in den anderen Jahren am 28. Wer noch nie bestellt hat, bekommt keine Karte. Das × schließt sie für dieses Jubiläum (`localStorage` `yy-card-anniversary-<userId>-<Datum>+<Jahre>`).

### Alle haben zurückgezahlt

`MomentService.paidBack`. Ist eine Bestellung geschlossen (CLOSED) und haben alle Teilnehmer außer dem Empfänger bezahlt (selbst markiert oder vom Ersteller), sehen der Empfänger und der Ersteller auf der Bestellseite eine Feier: „Everyone has paid you back!“ (für einen Ersteller, der nicht ausgelegt hat: „Everyone has paid Nik back!“) mit Betrag und Anzahl Personen; der Ersteller kann die Bestellung gleich dort archivieren. Das gilt nur, wenn die letzte Zahlung (`PaymentEvent` `PAID` oder `PAID_BY_OWNER`, `PaymentEventRepository.findLatestAt`) höchstens 14 Tage her ist, damit alte Bestellungen nicht plötzlich feiern, und nur einmal pro Browser (`localStorage` `yy-moment-paid-back-<id>`).

### Ausprobieren

Auf `/links` unter „Little moments“: `/orders/dashboard?moment=anniversary` zeigt die Jahrestag-Karte heute (mindestens ein Jahr), `/orders/{id}?moment=milestone` die Meilenstein-Feier mit der aktuellen Bestellzahl und `/orders/{id}?moment=paid-back` „Alle haben zurückgezahlt“ mit den Zahlen dieser Bestellung, auch wenn noch nicht alle bezahlt haben. Nichts davon wird gespeichert oder im Browser gemerkt, der echte Moment kommt also trotzdem.

### Technik

`static/js/moments.js` und `static/css/moments.css`, eingebunden auf Bestellseite und Dashboard:

- **Feiern** (`[data-yy-moment]`) erscheinen nach dem Laden nacheinander als Dialog mit Konfetti; der Fokus bleibt im Dialog, Esc, ein Klick daneben oder der Knopf schließt ihn. `data-yy-moment-once="<key>"` zeigt eine Feier nur einmal pro Browser (`localStorage` `yy-moment-<key>`).
- **Karten** (`[data-yy-card="<key>"]`) werden versteckt gerendert und nur gezeigt, wenn sie in diesem Browser nicht geschlossen wurden (`localStorage` `yy-card-<key>`); `always` zeigt sie immer (Vorschau).
- **Herzen** steigen beim Danke-Knopf auf (`form[data-yy-thanks]` wartet 900 ms) und einmal nach dem Senden (`[data-yy-hearts]`); `[data-yy-confetti]` lässt Konfetti aus einer Karte platzen.
- Konfetti und Herzen laufen über die Web Animations API in Ebenen, die keine Klicks abfangen. Bei `prefers-reduced-motion` fliegt nichts, Karten und Dialoge erscheinen trotzdem.

**Release Notes:** Danke sagen und „The usual?“ werden offen beschrieben, Meilensteine, Jahrestag, „Alle haben zurückgezahlt“ und die neuen Wrapped-Folien nur angedeutet.
