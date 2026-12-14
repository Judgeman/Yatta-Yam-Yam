# Yatta-Yam-Yam – Technical Documentation

**Version:** 1.17.0  
**Date:** December 2026

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Tech Stack](#2-tech-stack)
3. [Architecture](#3-architecture)
4. [Data Model](#4-data-model)
5. [Authentication & Session](#5-authentication--session)
6. [Route Reference](#6-route-reference)
7. [Order Lifecycle](#7-order-lifecycle)
8. [Payment Handling](#8-payment-handling)
9. [Configuration](#9-configuration)
10. [Local Setup](#10-local-setup)
11. [Project Structure](#11-project-structure)
12. [Colour Scheme (Dark Mode)](#12-colour-scheme-dark-mode)
13. [Jukebox](#13-jukebox)
14. [Little moments](#14-little-moments)

---

## 1. Project Overview

Yatta-Yam-Yam is an internal web application for collective food ordering. Users select dishes from predefined menu lists, the order creator calls the restaurant to place the combined order, and then manages incoming payments.

**Core features:**
- Shared access password for the app, then name-based sign-in without a personal password (cookie)
- Order management with a status lifecycle
- Reusable menu lists with a visibility toggle (hidden lists are excluded from new orders) and a hidden page to edit any list without an order
- Weekday menus: items can be limited to certain weekdays (Monday schnitzel and burgers, Tuesday pizza …); an order only shows what is on the menu on its weekday
- Menu import: read a menu from a PDF, a photo or a website, check the result and add it to the menu list (with Claude; without an API key a simple text recognition)
- Keep the restaurant's own menu with a menu list (PDFs, photos, links); everyone opens it with the book icon of an order to check items and prices
- Click an item image in an order to view it large (modal with name and price; browse with arrows, arrow keys or swiping)
- Location filter (Kassel / Frankfurt)
- Per-person tip distribution
- "Cost split" order type: one person buys everything and the total is split equally among everyone who joins
- Tracking of who advanced/fronted the money (with a quick self-fill button)
- Payment tracking (Cash, PayPal, Wero)
- Restaurants to pick from instead of a typed-in place, created right in the order form, optionally with address and phone numbers from the contact book; an order can get an extra name ("Christmas order")
- Menu lists belong to a restaurant: the order form offers the chosen restaurant's lists only; a new list can start as a copy of an old one, e.g. for new prices, while the old orders keep theirs
- Contact book (name, location, address, phone numbers, image) with a quick lookup in the phone-order dialog
- User statistics (total spend, open amounts)
- Red badge with the open amount next to your own name in the navbar
- Dark mode that follows the operating system setting
- Seasonal looks with occasional visitors: Pizza (6–12 February), Easter (two weeks before Easter until Easter Monday), Garlic (19 April and 6 October), Halloween (18–31 October), Día de los Muertos (1–7 November), Christmas (Monday after Totensonntag until 26 December)
- Year-end review "Wrapped" with statistics per location and per person and a hall of fame (who spent the most, ate the most broilers, ate the most fries; overall, in Kassel and in Frankfurt) (`/wrapped`)
- Leaderboard on a hidden page (`/leaderboard`): filter by time span, location, restaurants and dishes, rank by money spent, dishes, orders, average per order or tip; podium for the top 3, bar chart and table; shareable as a link, export as Excel, CSV and JSON
- Jukebox: songs uploaded on a hidden page play in a small player at the bottom right that a link (`?music=1,2,3`) opens on any page; counts how often each song was played. The songs are grouped in albums created by hand; songs without an album are listed under "Unsorted"
- Little moments: "Say thanks" to the creator, whoever phoned the order through and whoever advanced the money, "The usual?" (the usual dish in one click), milestones (1st, 10th, 25th, 50th … order), an anniversary card on the dashboard and a small celebration when everyone has paid back; in Wrapped the lunch buddy and a thank-you to everyone who advanced the money

---

## 2. Tech Stack

| Layer          | Technology                           |
|----------------|--------------------------------------|
| Backend        | Spring Boot 4.2.0, Spring MVC        |
| Security       | Spring Security 7                    |
| ORM            | Hibernate / Spring Data JPA          |
| Database       | H2 (file-based, persistent)          |
| Templates      | Thymeleaf 3                          |
| Frontend       | Bootstrap 5.3                        |
| Menu import    | Anthropic Java SDK (Claude), Apache PDFBox 3, jsoup |
| Build          | Maven 3 / Java 17                    |

---

## 3. Architecture

The application follows the classic MVC pattern with a single deployable artifact (Fat JAR).

```
Browser
  │
  ▼
Spring MVC Controller
  │         │
  │         ▼
  │     Thymeleaf Template → HTML Response
  │
  ▼
Service Layer (Business Logic)
  │
  ▼
Spring Data JPA Repository
  │
  ▼
H2 Database (file: ./data/yatta_yam_yam_db)
```

**Two sign-in steps, one after the other:**

| Step | Mechanism | Purpose |
|------|-----------|---------|
| 1. Access password (`/login`) | Spring Security form login with remember-me | Unlocks the app – one shared account `yatta` for all users |
| 2. Name (`nameapp_user`) | Custom implementation via `LoginController` | Determines who you are in the app (no personal password) |

---

## 4. Data Model

### Entities and Relationships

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
  ├─── 1:n ──► ItemCategory ◄─────────────────────────┘   (category, optional: "Lunch menu", "Pizza")
  └─── 1:n ──► MenuAttachment  (restaurant menu: PDF, picture or link)

SelectionItem ──── n:m ──► ItemOption   (chosen option or extras)

Item ──── n:1 ──► AppUser   (suggestedBy: who suggested the dish while ordering; null = from the list's creator)

FoodOrder ──── 1:n ──► OrderNote ◄── n:1 ──── AppUser   (at most one note per user and order)

FoodOrder ──── 1:n ──► OrderThanks ◄── n:1 ──── AppUser   ("Say thanks": at most one per user and order)

FoodOrder ──── n:1 ──► Restaurant ──── n:1 ──► Contact   (both optional: older orders have none; address and phone numbers live in the contact)

ItemList ──── n:1 ──► Restaurant   (a restaurant can have several lists, e.g. a new one after a price change; lists from before have none until assigned)

Song ──── n:1 ──► AppUser   (addedBy: who uploaded it; songs for the jukebox)

Song ──── n:1 ──► SongAlbum ──── n:1 ──► AppUser   (album optional: without one the song is "Unsorted"; createdBy: who created the album)

WrappedSeason   (on its own: when a year's Wrapped opens and until when the hint shows)
```

### AppUser

| Field          | Type       | Description                                    |
|----------------|------------|------------------------------------------------|
| `id`           | Long (PK)  | Auto-generated primary key                     |
| `name`         | String     | Unique username (case-insensitive)             |
| `registeredAt` | LocalDate  | Set automatically via `@PrePersist`; start of the [anniversary](#anniversary) |
| `thanksSeenAt` | LocalDateTime | When the user last closed the thanks card on the dashboard; `null` = never |
| `milestoneCelebrated` | Integer | Highest [milestone](#milestones) celebrated so far (number of participations); `null` = none yet |

### FoodOrder

| Field              | Type             | Description                                          |
|--------------------|------------------|------------------------------------------------------|
| `id`               | Long (PK)        |                                                      |
| `restaurant`       | Restaurant (FK)  | Where the order is from. Required for new orders; `null` on orders from before restaurants existed |
| `placeName`        | String           | With a restaurant: optional name of the order ("Christmas order"), shown next to the restaurant. Without one: the place as it was typed in back then, kept until the order gets its restaurant |
| `orderDate`        | LocalDate        |                                                      |
| `creator`          | AppUser (FK)     | Creator / responsible person                         |
| `itemList`         | ItemList (FK)    | Linked menu list (optional)                          |
| `status`           | OrderStatus      | OPEN, ORDERED, CLOSED, ARCHIVED                      |
| `location`         | Location         | KASSEL or FRANKFURT (optional)                       |
| `tipAmount`        | BigDecimal       | Total tip amount (split evenly among participants)   |
| `paypalLink`       | String           | Creator's PayPal.me link                             |
| `weroLink`         | String           | Creator's Wero link                                  |
| `orderedByContact` | String           | Contact name the caller gives on "Mark as Ordered"; shown in the "Order already placed!" notice while the order is ORDERED. Reopen clears it |
| `caller`           | AppUser (FK)     | Who phoned the order through: the user who confirmed "Mark as Ordered" (column `caller_id`). Shown in the order page's header once the order is placed ("Called in by …") and thanked along with the others (see [Say thanks](#say-thanks)). Reopen keeps it, marking as ordered again replaces it. Orders from before get it once from `orderedByContact` (see *Mark as ordered*). `null` on cost splits and where the contact name isn't a user's |
| `paidByName`       | String           | Name of the person who advanced/fronted the money (can be set when creating, closing and editing the order, pre-fillable with your own name via the "I'm paying" button) |
| `orderType`        | OrderType        | ITEMS (pick items from a menu list) or SPLIT (cost split); `null` on older rows = ITEMS |
| `splitTotal`       | BigDecimal       | SPLIT only: total amount split among all participants. Optional when creating, required to close |

**OrderStatus lifecycle:**

```
OPEN ──► ORDERED ──► CLOSED ──► ARCHIVED
  ▲           │
  └───────────┘  (Reopen possible from ORDERED or CLOSED)
```

### ItemList

| Field     | Type        | Description                     |
|-----------|-------------|---------------------------------|
| `id`      | Long (PK)   |                                 |
| `name`    | String      | Name of the menu list           |
| `creator` | AppUser     | Creator of the list             |
| `restaurant` | Restaurant (FK) | The restaurant whose menu this is. Required for new lists; `null` on lists from before lists had a restaurant, until someone assigns one on `/orders/itemlists`. A restaurant can have several lists |
| `visible` | boolean     | Whether the list is offered when creating a new order (default `true`); hidden lists can be created by mistake and toggled off via the hidden item-list page |
| `items`   | List\<Item\>| Menu items contained in the list|
| `categories` | List\<ItemCategory\> | The list's categories (e.g. "Lunch menu", "Pizza"), sorted by `position` |
| `attachments` | List\<MenuAttachment\> | The restaurant's own menu (files and links), in the order they were added |

### ItemCategory

A category (section) of a menu list (table `item_category`), e.g. "Lunch menu" or "Pizza". The order page groups the items by it.

| Field      | Type      | Description                                     |
|------------|-----------|-------------------------------------------------|
| `id`       | Long (PK) |                                                 |
| `itemList` | ItemList  | Parent menu list                                |
| `name`     | String    | Name, unique within the list (ignoring case), max. 100 characters |
| `note`     | String    | Optional note under the heading, e.g. "Mon–Fri 11:30–14:30 only" (max. 200 characters) |
| `position` | int       | Order on the order page (lowest first)          |

### MenuAttachment

The restaurant's own menu kept with a menu list (table `menu_attachment`), shown behind the book icon of an order.

| Field         | Type          | Description                                     |
|---------------|---------------|-------------------------------------------------|
| `id`          | Long (PK)     |                                                 |
| `itemList`    | ItemList      | Parent menu list                                |
| `kind`        | Enum          | `FILE` (PDF or picture) or `LINK` (web page)    |
| `title`       | String        | File name as uploaded, or the link's title      |
| `url`         | String        | Files: `/uploads/menus/<uuid>.<ext>`; links: the web address (http/https only) |
| `contentType` | String        | Files only: `application/pdf`, `image/jpeg`, `image/png`, `image/gif` or `image/webp` |
| `fileSize`    | long          | Files only: size in bytes                       |
| `sha256`      | String        | Files only: checksum, so the same file is kept only once |
| `addedAt`     | LocalDateTime | When it was added                               |
| `addedBy`     | AppUser       | Who added it                                    |

### Item

| Field      | Type       | Description                                     |
|------------|------------|-------------------------------------------------|
| `id`       | Long (PK)  |                                                 |
| `name`     | String     | Name of the dish                                |
| `price`    | BigDecimal | Base price in euros; `null` for items where an option has to be chosen (the price then comes from the option) |
| `description` | String  | Optional description, e.g. ingredients (max. 500 characters) |
| `imageUrl` | String     | Image URL or path to an uploaded file           |
| `availableDays` | String | Weekdays the item is offered on, e.g. `MONDAY,TUESDAY`; `null` = every day (also for all items from before 1.14.0). Read/written via `getAvailableDaySet()` / `setAvailableDaySet()`, helper class `Weekdays` |
| `itemList` | ItemList   | Parent menu list                                |
| `options`  | List\<ItemOption\> | Extras or choices, sorted by `position`  |
| `category` | ItemCategory | Category of the list the item is shown under; `null` = none (also for all items from before categories existed) |
| `suggestedBy` | AppUser | Who put the dish on the list with "Suggest a dish" (see *Suggested dishes*); `null` = the list's creator's own item, or a suggestion they kept |

Helpers: `isChoiceRequired()` (no base price, but options), `isWithExtras()` (base price and options), `getBasePrice()` (base price or 0), `getStartingPrice()` (base price or the cheapest option, shown as "from €…" when the options cost different amounts: `isStartingPriceOnly()`), `isSuggested()` / `isSuggestedBy(user)` (suggested dish, suggested by this user).

### ItemOption

Something picked with an item. What the price means depends on the item (see *Extras and choices* in section 7):

| Field      | Type       | Description                                          |
|------------|------------|------------------------------------------------------|
| `id`       | Long (PK)  |                                                      |
| `name`     | String     | Name, e.g. "Chicken" (max. 100 characters)           |
| `price`    | BigDecimal | Item with a base price: surcharge; without one: full price |
| `position` | int        | Display order                                        |
| `item`     | Item       | Parent item                                          |

### UserOrderSelection

Links a user to an order and holds their item choices as well as payment status.

| Field               | Type                 | Description                                         |
|---------------------|----------------------|-----------------------------------------------------|
| `id`                | Long (PK)            |                                                     |
| `order`             | FoodOrder            | Associated order                                    |
| `user`              | AppUser              | Participating user                                  |
| `items`             | List\<SelectionItem\>| Selected items                                      |
| `paid`              | boolean              | User has self-marked as paid                        |
| `markedPaidByOwner` | boolean              | Creator has confirmed the payment                   |
| `paymentMethod`     | PaymentMethod        | CASH, PAYPAL, or WERO                               |

`getSubtotal()` adds up the line totals of the selection (`SelectionItem.getLineTotal()`).

### Contact

Contact book entry (e.g. a restaurant or delivery service). A `Restaurant` can point to one; its address and phone numbers are then those of this entry. Deleting the entry only unlinks the restaurant.

| Field          | Type          | Description                                         |
|----------------|---------------|-----------------------------------------------------|
| `id`           | Long (PK)     |                                                     |
| `name`         | String        | Contact name (required)                             |
| `location`     | Location      | KASSEL or FRANKFURT (required, same enum as `FoodOrder`) |
| `address`      | String        | Address (optional)                                  |
| `phoneNumbers` | List<String>  | Any number of phone numbers, order is preserved (table `contact_phone_number`) |
| `imageUrl`     | String        | Image URL or path to an uploaded image (optional)   |

### Restaurant

A place to order from (table `restaurant`). Picked in the order form instead of typing the place in, so the same restaurant always has the same name (e.g. for "Wrapped").

| Field      | Type          | Description                                         |
|------------|---------------|-----------------------------------------------------|
| `id`       | Long (PK)     |                                                     |
| `name`     | String        | Name (required, at most 100 characters); unique per location, ignoring case and extra spaces |
| `location` | Location      | KASSEL or FRANKFURT (required for new ones). An order can only have a restaurant of its location (`isAt`); one without location fits everywhere |
| `contact`  | Contact (FK)  | Contact book entry with address and phone numbers (optional) |
| `openingHoursText` | String | Opening hours as text (column `opening_hours`, optional), e.g. `TUESDAY=11:30-14:30,17:30-22:00;SATURDAY=12:00-22:00`; see *Opening hours* |
| `openingHoursNote` | String | What the hours don't say, e.g. "Closed on public holidays" (optional, at most 255 characters) |

`getAddress()` comes from the contact. `getOpeningHours()` reads the hours as an `OpeningHours` (`OpeningHours.NONE` when nobody entered any), `isClosedOn(day)` says whether they leave that weekday out. `Restaurant.normalize` (trimmed, single spaces, lower case) is used to compare names.

A restaurant has its menu lists (`ItemList.restaurant`), usually one, more after a price change (see *Copying a list*). A restaurant with orders or lists can't be deleted. `ItemList.fits(restaurant)`: the list is the restaurant's or has none yet; `ItemList.isOf(restaurant)`: it is the restaurant's. `FoodOrder.isListOfOtherRestaurant()`: the order was moved to another restaurant and its list stayed (see *Moving orders and their lists*).

### SelectionItem

| Field       | Type                 | Description                        |
|-------------|----------------------|------------------------------------|
| `id`        | Long (PK)            |                                    |
| `selection` | UserOrderSelection   | Parent selection                   |
| `item`      | Item                 | Selected dish                      |
| `quantity`  | int                  | Quantity ordered                   |
| `options`   | Set\<ItemOption\>    | Chosen option or extras (table `selection_item_option`); empty for items without options |
| `comment`   | String (max. 200)    | Wish for this dish, e.g. "no onions"; `null` = none |

A line stands for one kind of dish: two curries with chicken are one line with quantity 2, a curry with chicken and one with tofu are two lines, and so are a kebab without onions and one without a comment. `normalizeComment()` collapses whitespace, cuts to 200 characters and turns blanks into `null`. `getUnitPrice()` = base price (or 0) + prices of the picked options, `getLineTotal()` = unit price × quantity, `getDisplayName()` = the name as said on the phone: "Red curry (Chicken)" or "Mixed salad + Chicken + Salmon".

### OrderNote

A user's note on an order, whether or not they take part in it. There is at most one note per user and order (unique constraint on `order_id` + `user_id`, table `order_note`).

| Field        | Type          | Description                                                      |
|--------------|---------------|------------------------------------------------------------------|
| `id`         | Long (PK)     |                                                                  |
| `order`      | FoodOrder     | Parent order                                                     |
| `user`       | AppUser       | Author                                                           |
| `text`       | String        | Free text with line breaks, at most 1000 characters (`OrderNote.MAX_LENGTH`) |
| `publicNote` | boolean       | `true`: everyone sees the note; `false` (default): only the author |
| `updatedAt`  | LocalDateTime | Set automatically via `@PrePersist` / `@PreUpdate`               |

### ChatMessage

A message in the `#lunch` chat of the Symbolics command line (see [Easter egg: Symbolics mode](#easter-egg-symbolics-mode)). Independent of the other entities; `ChatService` deletes messages older than 30 days whenever someone writes.

| Field       | Type          | Description                                                    |
|-------------|---------------|----------------------------------------------------------------|
| `id`        | Long (PK)     | Ascending; the browser asks for "everything after `id` X"      |
| `author`    | String        | The user's name when writing (a later rename does not change it) |
| `text`      | String        | One line, at most 500 characters, no control characters        |
| `createdAt` | LocalDateTime | Set automatically via `@PrePersist`                            |

### PaymentEvent

One change of a participation's payment status, for the hidden page [Last transactions](#last-transactions-hidden-page). `OrderService` writes one for every marking as paid and every take-back (`/pay`, `/unpay`, `/owner-paid`, `/owner-unpaid`); a repeated click that changes nothing is not stored. Names and the amount are stored as they were at that moment.

| Field         | Type           | Description                                                     |
|---------------|----------------|-----------------------------------------------------------------|
| `id`          | Long (PK)      |                                                                 |
| `createdAt`   | LocalDateTime  | Set automatically via `@PrePersist`                             |
| `order`       | FoodOrder (FK) | The order                                                       |
| `selectionId` | Long           | Id of the `UserOrderSelection`, deliberately without a foreign key: a selection can be deleted later (all items removed, left a cost split) |
| `participant` | String         | Whose share it is                                               |
| `markedBy`    | String         | Who clicked: the participant or the creator                     |
| `payee`       | String         | Who receives the money (`OrderService.getPayee`)                |
| `amount`      | BigDecimal     | Own items + tip share or cost share at that moment              |
| `method`      | PaymentMethod  | Payment method; on a take-back, the one taken back              |
| `action`      | Action         | `PAID` (marked by the participant), `PAID_BY_OWNER` (marked by the creator), `UNDONE` (taken back by the participant), `UNDONE_BY_OWNER` (taken back by the creator) |

### OrderThanks

A thank-you for an order (table `order_thanks`, unique per `order_id` and `user_id`), see [Say thanks](#say-thanks). Whom it is for isn't stored but derived from the order (`ThanksService.recipientsOf`: the creator, the caller `FoodOrder.caller` and the payee per `OrderService.getPayee`, each only once). If "Paid by" changes or someone else calls, it goes to the new ones.

| Field       | Type           | Description                         |
|-------------|----------------|-------------------------------------|
| `id`        | Long (PK)      |                                     |
| `order`     | FoodOrder (FK) | The order                           |
| `user`      | AppUser (FK)   | Who said thanks                     |
| `createdAt` | LocalDateTime  | Set automatically via `@PrePersist` |

### Song

A song for the [jukebox](#13-jukebox) (table `song`), uploaded on the hidden page `/music`.

| Field          | Type          | Description                                                     |
|----------------|---------------|-----------------------------------------------------------------|
| `id`           | Long (PK)     | Also the song's number in jukebox links (`?music=3,7,12`)        |
| `title`        | String        | Shown in the list and the jukebox (at most 200 characters); at first the file name without its extension, `_` as a space |
| `songDate`     | LocalDate     | The song's own date (made, released, …); chosen on upload, default the upload day, can be changed |
| `fileName`     | String        | `<uuid>.<ext>` under `music/`; the extension matches the detected content |
| `contentType`  | String        | `audio/mpeg`, `audio/mp4`, `audio/aac`, `audio/ogg`, `audio/wav`, `audio/flac` or `audio/webm` |
| `fileSize`     | long          | Size in bytes                                                    |
| `sha256`       | String        | Checksum, so the same file is kept only once; also the ETag of the file |
| `playCount`    | int           | How often the song was played in the jukebox (see [Play count](#play-count)) |
| `lastPlayedAt` | LocalDateTime | When a play was last counted                                     |
| `addedAt`      | LocalDateTime | Upload time                                                      |
| `addedBy`      | AppUser       | Who uploaded it; only they may edit or delete it                 |
| `album`        | SongAlbum     | The album it is sorted into (column `album_id`); `null` = "Unsorted", like every song from before albums existed. Anyone may change it |

### SongAlbum

An album on the hidden page `/music` (table `song_album`), created by hand. It only groups songs: deleting it keeps its songs, which go back to "Unsorted".

| Field       | Type          | Description                                                          |
|-------------|---------------|----------------------------------------------------------------------|
| `id`        | Long (PK)     | Also in the anchor of its section (`/music#album-3`)                  |
| `name`      | String        | At most 100 characters, unique (case and spaces ignored); "Unsorted" is taken by the songs without an album |
| `createdAt` | LocalDateTime | When it was created                                                   |
| `createdBy` | AppUser       | Who created it; only they may rename or delete it                     |

### WrappedSeason

When a year's review is offered other than usual (15 December to 31 January) (table `wrapped_season`, one row per year), set on the hidden page `/wrapped/setup`, see [Days per year](#year-end-review-wrapped). Years without a row follow the default.

| Field        | Type         | Description                                                              |
|--------------|--------------|--------------------------------------------------------------------------|
| `reviewYear` | Integer (PK) | The year of the review (column `review_year`; `year` is a keyword in H2) |
| `startDate`  | LocalDate    | From this day on the year's review is offered (between 1 November of the year and 31 March of the next) |
| `endDate`    | LocalDate    | Up to and including this day every page shows the hint (from `startDate`, at the latest 31 December of the next year) |

---

## 5. Authentication & Session

Access works in two steps: first a shared access password unlocks the app (Spring Security), then each user identifies themselves by name (custom cookie). The password protects the app from the outside; the name only determines who you are in the app and is not protected by a personal password.

### Step 1: Access Password (Spring Security)

Spring Security protects all routes. Only these are publicly accessible (without the password):
- `/css/**`, `/js/**`, `/images/**`, `/uploads/**`
- `/version`
- `/error` (error page, see below)

Every other request – including the name entry on `/` – redirects visitors who have not entered the password to `/login`. There they enter the shared access password; the username `yatta` is a hidden field in the form. The account is configured in `application.properties`:
```
spring.security.user.name=yatta
spring.security.user.password=${YATTA_YAM_YAM_PASSWORD}
```

After a successful login, Spring Security redirects to the originally requested URL, otherwise to `/`. Only page visits are remembered for this: GET requests whose `Accept` header contains `text/html` (a bare `*/*` does not count), and no XHR requests (`SecurityConfig.pageVisitRequestCache()`). Before, any GET request counted, so a request the browser makes in the background (`/apple-touch-icon.png`, `/robots.txt`, Chrome's `/.well-known/appspecific/com.chrome.devtools.json`, a missing file under `/css/**`) replaced the page actually wanted, and the login ended on a 404 page.

**Error page:** `templates/error.html` replaces Spring Boot's "Whitelabel Error Page". `BasicErrorController` renders it with `status`, `error`, `path` and `timestamp`; depending on the status it shows a matching text (404, 401/403, other 4xx, 5xx), a button to the dashboard, "Try again" for server errors and "Back" when the previous page was one of ours. `/error` is public so that an error before the password is entered is not itself remembered as the target after the login.

Remember-Me is always on (hidden field `remember-me=true`) with a token validity of one year, so each browser only needs the password once a year. The UI has no logout button; "Switch Account" only clears the name cookie from step 2, not the password login.

The remember-me cookie is signed with the username, its expiry, the stored password and the key from `YATTA_YAM_YAM_REMEMBER_ME_KEY` (`yatta.remember-me.key`). It therefore survives restarts as long as password and key stay the same; a new password or a new key ends every remember-me login, and everyone has to enter the password once. For this, `SecurityConfig.userDetailsService()` defines the account itself from `spring.security.user.*` and stores the password as `{noop}password`. Before, Spring Boot's user store did that, and because it can also change passwords, Spring Security replaced the password with a bcrypt hash with a random salt on the first login after each start. Cookies were signed with that hash, so after every restart all of them were invalid and everyone had to log in again (in the log: `Invalid remember-me cookie: Cookie contained signature '…' but expected '…'`). A password that already names its encoding (e.g. `{bcrypt}$2a$10$…`) is stored as it is, as Spring Boot did.

The key should be a random secret, e.g. from `openssl rand -base64 32`. Without the variable (or with it empty), `SecurityConfig` falls back to a built-in key and logs a warning at startup. That key is in the public repository, so with it anyone holding a stolen cookie could guess the shared password offline by trying passwords against the signature. Setting the variable for the first time also ends every remember-me login once.

CSRF protection is disabled for `POST /login` (`csrf.ignoringRequestMatchers("/login")`). The CSRF token lives in the server-side session; if that session had expired by the time the form was submitted (timeout, restart, restored tab), the login was rejected silently and the user ended up on `/login` again. With a single shared account, login CSRF gives an attacker nothing. All other forms remain CSRF-protected.

### Step 2: Name Login (Cookie)

After the password, each user identifies themselves by name. The identity is stored in an HttpOnly cookie `nameapp_user` containing the URL-encoded username. The controllers read this cookie themselves; if it is missing or the name is unknown, they redirect to `/` for name entry.

**Flow:**
1. `GET /` — Cookie present with a known name → logged in immediately
2. `POST /check-name` — Name found in DB → confirmation screen; new → create account
3. `POST /confirm-login` / `POST /confirm-new-login` — Set cookie, redirect

The cookie has an expiry of `Integer.MAX_VALUE` seconds (~68 years), is `HttpOnly`, and applies to path `/`.

**Redirect preservation:** When someone without a name cookie opens an order or contact page (`/orders/**`, `/contacts/**`), the year-end review (`/wrapped`) or the music page (`/music`), the URL is stored in the session under `redirectAfterLogin` and restored after name entry. Together with the redirect from step 1, a shared link ends up on the right page after the password and name entry.

---

## 6. Route Reference

### Login Flow (`LoginController`)

| Method | Path                 | Description                                         |
|--------|----------------------|-----------------------------------------------------|
| GET    | `/`                  | Home: auto-login via cookie or show name input      |
| POST   | `/check-name`        | Check name: known → confirm, new → create account   |
| POST   | `/confirm-login`     | Log in existing user, set cookie                    |
| POST   | `/not-me`            | Return to name input                                |
| POST   | `/confirm-new-login` | Log in new user, set cookie                         |
| POST   | `/switch-account`    | Clear cookie, redirect to `/`                       |
| GET    | `/login`             | Enter the access password (Spring Security)         |
| POST   | `/rename`            | Rename user, update cookie                          |
| GET    | `/version`           | Version page (public)                               |
| GET    | `/users`             | User statistics (logged-in users only)              |
| GET    | `/themes`            | All looks with preview links (hidden page, not linked anywhere; logged-in users only) |
| GET    | `/links`             | Overview of all hidden pages, links with parameters and secret inputs (hidden page, not linked anywhere; logged-in users only) |

Whoever adds a new hidden page or feature lists it in `links.html` too, so the overview at `/links` stays complete.

### Year-end review (`WrappedController`)

| Method | Path                 | Description                                         |
|--------|----------------------|-----------------------------------------------------|
| GET    | `/wrapped`           | Overview of all years with a review and orders      |
| GET    | `/wrapped?year=2025` | That year's "Wrapped" story                         |
| GET    | `/wrapped/setup`     | Hidden page: when Wrapped opens per year and until when the hint shows |
| POST   | `/wrapped/setup`     | Save start (`start`) and end of the hint (`end`) for a year (`year`) |
| POST   | `/wrapped/setup/reset` | A year (`year`) back to 15 December to 31 January |

### Leaderboard (`LeaderboardController`)

Hidden page, not linked anywhere (listed in `links.html`); logged-in users only.

| Method | Path                    | Description                                         |
|--------|-------------------------|-----------------------------------------------------|
| GET    | `/leaderboard`          | Leaderboard. Parameters: `from`, `to` (ISO or `1.3.2026`), `location` (`kassel`/`frankfurt`), `restaurant` (repeatable), `group` (`broiler`/`fries`, repeatable), `dish` (repeatable), `sort` (`spent`, `dishes`, `orders`, `average`, `tip`), `dir=asc`. Without parameters: the current year, no filters |
| GET    | `/leaderboard/export`   | Download of the current view: the same parameters plus `format` (`xlsx`, `csv`, `json`) and `data` (`leaderboard`, `orders`, `dishes`; `xlsx` holds all three and the filters in one file). 401 without login |

### Orders (`OrderController`, prefix `/orders`)

| Method | Path                         | Description                                      |
|--------|------------------------------|--------------------------------------------------|
| GET    | `/orders/dashboard`          | Dashboard with open orders                       |
| GET    | `/orders/archive`            | Archive of closed orders                         |
| GET    | `/orders/payment-calculator/data` | JSON for the payment calculator: all payments + own open amounts |
| GET    | `/orders/create`             | Form: create new order                           |
| POST   | `/orders/create`             | Create order                                     |
| GET    | `/orders/{id}`               | View order detail                                |
| GET    | `/orders/{id}/edit`          | Form: edit order (creator only)                  |
| POST   | `/orders/{id}/edit`          | Update order                                     |
| GET    | `/orders/{id}/close`         | Form: close order                                |
| POST   | `/orders/{id}/close`         | Close order (status → CLOSED); `tipAmount` or `totalAmount` |
| POST   | `/orders/{id}/archive`       | Archive order (status → ARCHIVED)                |
| POST   | `/orders/{id}/reopen`        | Reopen order (status → OPEN)                     |
| POST   | `/orders/{id}/mark-ordered`  | Mark as called in (status → ORDERED)             |
| POST   | `/orders/{id}/select`        | Save user's item selection                       |
| POST   | `/orders/{id}/suggest`       | Suggest a dish (status OPEN only, see *Suggested dishes*): `suggestName`, `suggestPrice`, optional `suggestDescription`, `suggestCategoryId`; `suggestAddToOrder` puts one in the user's order; with `carrySelection` the fields of the selection form (`qty_…`, `opt_…`, `comment_…`) are saved first |
| POST   | `/orders/{id}/suggestions/{itemId}/delete` | Take a suggested dish off the list again (order creator or whoever suggested it); their own picks of it in this order go with it, picked by anyone else it stays |
| POST   | `/orders/{id}/join`          | Cost split: join (status OPEN only)              |
| POST   | `/orders/{id}/leave`         | Cost split: leave again (status OPEN only)       |
| POST   | `/orders/{id}/note`          | Save own note (`text`, checkbox `publicNote`); an empty text deletes it |
| POST   | `/orders/{id}/note/delete`   | Delete own note                                  |
| POST   | `/orders/{id}/thanks`        | Say thanks (see *Say thanks*); back to the order (`#my-summary`) with `thanksSent` |
| POST   | `/orders/thanks/seen`        | Close the thanks card on the dashboard (`AppUser.thanksSeenAt` = now) |

To try out the [little moments](#14-little-moments): `GET /orders/dashboard?moment=anniversary` shows the anniversary card, `GET /orders/{id}?moment=milestone` the milestone celebration and `GET /orders/{id}?moment=paid-back` "everyone has paid you back", each right away and only for whoever opens the link.

Creating and editing take the restaurant as `restaurantId` (id of a restaurant, or `new` together with `newRestaurantName`: an existing restaurant with that name at the order's location is reused, otherwise it is created) and the optional `orderName`. A name that is the same as the restaurant's is not stored. Without a restaurant the form comes back with `restaurantError`. On editing an order from before restaurants existed, the form suggests a matching restaurant, or fills in "New restaurant…" with the old place.

The list (`itemListId`) has to fit the restaurant (`ItemList.fits`); otherwise the form comes back with `restaurantError` (the form only offers fitting ones, so this only catches stale or tampered forms). A new list (`itemListId=0` with `newListName`) becomes the restaurant's. With `copyFromListId` it starts as a copy of that list, which has to fit the restaurant as well (an empty name takes the old list's); `hideCopiedList=true` takes the old list off the form. On editing, an order moved to another restaurant takes its list along if no other restaurant's orders use it; otherwise the list stays and the order page says so (`listNotice`, `listWarning`; see *Moving orders and their lists*).

### Items & Menu Lists

Lists are edited in two places (`ItemListAccess`): on the order page (the forms send the `orderId`) only by the list's creator, on the hidden page `/orders/itemlists/{listId}` (no `orderId`) by everyone. This applies to all actions of this and the next three sections; the item must also belong to the list in the URL. They go back to the order, or without an `orderId` to the list's page (`ItemListAccess.back`). On the order page, everyone who didn't make the list can also suggest a dish (see *Suggested dishes* and the routes under *Orders*).

| Method | Path                                                    | Description                           |
|--------|---------------------------------------------------------|---------------------------------------|
| GET    | `/orders/itemlists`                                     | All menu lists by restaurant with their use, a link to edit each, toggle visibility; lists without restaurant first, with a form to assign one (hidden page, not in the menu; only "All Item Lists" on a list's page leads here; `ItemListController`) |
| GET    | `/orders/itemlists/{listId}`                            | Edit one menu list: name, restaurant, visibility, copy, items, categories, restaurant menu, orders using it (not in the menu, but linked from `/restaurants`; everyone may edit every list) |
| POST   | `/orders/itemlists/{listId}/visibility`                 | Show/hide a menu list (`detail=true`: back to the list's page instead of the overview) |
| POST   | `/orders/itemlists/{listId}/restaurant`                 | Give the list a restaurant (`restaurantId`; `detail=true`: back to the list's page). Its orders stay where they are |
| POST   | `/orders/itemlists/{listId}/copy`                       | Copy the list (`name`, empty = the same name; `hideSource=true` hides the old one) and open the copy (see *Copying a list*) |
| POST   | `/orders/itemlist/{listId}/items/add`                   | Add item (`name`, `price` (empty = price comes from the option), optional `description`, `days` = weekdays, `categoryId`, image, options as parallel lists `optionId`/`optionName`/`optionPrice`) |
| GET    | `/orders/itemlist/{listId}/items/{itemId}/edit`         | Edit item (form)                      |
| POST   | `/orders/itemlist/{listId}/items/{itemId}/edit`         | Update item (same fields as adding; `optionId` of the existing options) |
| POST   | `/orders/itemlist/{listId}/items/{itemId}/delete`       | Delete item (only if not yet ordered; otherwise an error on the order page, or `itemError` on the list's page) |
| POST   | `/orders/itemlist/{listId}/items/{itemId}/accept`       | Keep a suggested dish: it becomes one of the list's own items (`suggestedBy` → `null`) |
| POST   | `/orders/itemlist/{listId}/rename`                      | Rename menu list                      |

### Categories (`ItemCategoryController`)

After each action the order page or the list's page opens the categories panel again (flash attribute `openCategories`, jump to `#categories`); errors such as a duplicate name come as `categoryError`.

| Method | Path                                                       | Description                           |
|--------|------------------------------------------------------------|---------------------------------------|
| POST   | `/orders/itemlist/{listId}/categories/add`                 | Add a category at the end (`name`, optional `note`; `orderId`) |
| POST   | `/orders/itemlist/{listId}/categories/{categoryId}/edit`   | Rename, change the note (`name`, `note`) |
| POST   | `/orders/itemlist/{listId}/categories/{categoryId}/move`   | One place up/down (`direction=up|down`) |
| POST   | `/orders/itemlist/{listId}/categories/{categoryId}/delete` | Delete the category; its items stay, without a category |
| POST   | `/orders/itemlist/{listId}/categories/assign`              | Sort many items at once (`cat_{itemId}` = category id or empty) |

### Menu Import (`MenuImportController`)

| Method | Path                                         | Description                           |
|--------|----------------------------------------------|---------------------------------------|
| GET    | `/orders/itemlist/{listId}/import`           | Import page: upload a PDF/photo or enter a web address (`orderId` for the way back) |
| POST   | `/orders/itemlist/{listId}/import/scan`      | Read the menu (`file` or `url`) and show the result for review – saves nothing yet |
| POST   | `/orders/itemlist/{listId}/import/save`      | Create items from the ticked rows (`rows[i].include/name/price/description/days/category`), add missing categories with the note from `sections[i].name/note`, back to the order or the list's page |

`/import/scan` also takes `keep=true` ("also keep the file / address as the menu", ticked by default): the file or link is then kept as a `MenuAttachment` before reading, so also when the recognition fails (e.g. a photo without an API key).

### Restaurant Menu (`MenuAttachmentController`)

Everyone can look; after each action the order page opens the menu dialog again (flash attribute `openMenuModal`), the list's page jumps to `#menu`.

| Method | Path                                                  | Description                           |
|--------|-------------------------------------------------------|---------------------------------------|
| POST   | `/orders/itemlist/{listId}/menu/files`                | Upload PDFs/pictures (`files`, several at once; `orderId`) |
| POST   | `/orders/itemlist/{listId}/menu/link`                 | Add a link (`url`, optional `title`; `orderId`) |
| POST   | `/orders/itemlist/{listId}/menu/{attachmentId}/delete`| Remove an entry (deletes the file too) |

### Payment Status

| Method | Path                                      | Description                                       |
|--------|-------------------------------------------|---------------------------------------------------|
| POST   | `/orders/selection/{selId}/pay`           | User marks themselves as paid                     |
| POST   | `/orders/selection/{selId}/unpay`         | User reverts their own paid mark                  |
| POST   | `/orders/selection/{selId}/owner-paid`    | Creator confirms payment for a user               |
| POST   | `/orders/selection/{selId}/owner-unpaid`  | Creator reverts payment confirmation              |
| GET    | `/orders/last-transactions`               | Last transactions: who marked what as paid or took it back, and when (hidden page, not linked anywhere); optional `?days=7\|30\|90\|365\|0`, `payee=<name>`, `method=CASH\|PAYPAL\|WERO` |

Each of the four POST actions stores a `PaymentEvent` when it changes the status.

### Restaurants (`RestaurantController`, prefix `/restaurants`)

| Method | Path                        | Description                                             |
|--------|-----------------------------|---------------------------------------------------------|
| GET    | `/restaurants`              | List with order count, item lists (linked to their pages under `/orders/itemlists/{listId}`), address and phone numbers, opening hours, optionally filtered (`?location=KASSEL`) |
| GET    | `/restaurants/new`          | Form: new restaurant (`returnTo`, optional `location`)   |
| POST   | `/restaurants/new`          | Create restaurant                                        |
| GET    | `/restaurants/{id}/edit`    | Form: edit restaurant                                    |
| POST   | `/restaurants/{id}/edit`    | Update restaurant                                        |
| POST   | `/restaurants/{id}/delete`  | Delete restaurant (only without orders and item lists; its contact stays) |
| GET    | `/restaurants/assign`       | Give older orders their restaurant (hidden page, not linked anywhere; logged-in users only) |
| POST   | `/restaurants/assign`       | Assign the ticked orders (`orderIds`) to a restaurant (`restaurantId` or `new` with `newRestaurantName` and `newRestaurantLocation`); `keepOldText` keeps the old place as the order's name |

The list is reachable via the "Restaurants" button on the dashboard. Create and edit take `name`, `location`, `contactChoice` (`new`, the id of a contact, or `none` to unlink), `detailsFor`, `address`, `phoneNumbers`, the opening hours (`hoursDay`, `hoursOpens`, `hoursCloses`: one value each per time range, in the same order, e.g. `TUESDAY`, `11:30`, `14:30`) with `hoursNote`, and `returnTo`. Address and phone numbers are stored in the contact: in the one picked (changing it there as well), or in a new one, which is only created when an address or a number was entered. `detailsFor` names the entry whose details the form showed, so details are never written to another entry by mistake. A second restaurant with the same name at the same location is refused.

**Hidden page `/restaurants/assign`:** lists all orders without a restaurant, grouped by the place typed in. Spellings that only differ in case, spaces, punctuation or umlauts ("Döner Bude", "Doener-Bude") land in one group (`RestaurantService.groupKey`). Each group suggests a matching restaurant, otherwise "New restaurant…" with the most common spelling and location. All orders of a group are ticked; single ones can be unticked. With "Keep the old text as the order's name" the typed-in place stays as the name, unless it is the same as the restaurant's. Below, "By restaurant" lists every restaurant's orders, to move wrongly assigned ones; restaurants without orders can be deleted there. Moved orders take their list along where no other restaurant's orders use it any more; the message names those lists.

### Contacts (`ContactController`, prefix `/contacts`)

| Method | Path                     | Description                                                |
|--------|--------------------------|------------------------------------------------------------|
| GET    | `/contacts`              | Contact list, optionally filtered (`?location=KASSEL`)     |
| GET    | `/contacts/new`          | Form: new contact                                          |
| POST   | `/contacts/new`          | Create contact                                             |
| GET    | `/contacts/{id}/edit`    | Form: edit contact                                         |
| POST   | `/contacts/{id}/edit`    | Update contact                                             |
| POST   | `/contacts/{id}/delete`  | Delete contact                                             |

The contact book is reachable via the "Contacts" button on the dashboard. In the phone-order dialog on the order detail page, the contact-book icon opens a read-only lookup pop-up (no edit) listing all contacts and their numbers; the order's restaurant's contact comes first, then contacts at the order's location. If the restaurant has a contact, the dialog also shows its numbers (as `tel:` links) and address right away. The list marks contacts used by restaurants with a badge; the edit form names those restaurants, and deleting such a contact only unlinks them.

### Chat (`ChatController`, prefix `/chat`)

| Method | Path             | Description                                                                  |
|--------|------------------|------------------------------------------------------------------------------|
| GET    | `/chat/messages` | JSON `{ me, messages, online }`: the latest 50 messages, or with `?after=<id>` up to 100 newer ones; `online` = who asked within the last 90 s (with the seconds since their last message). Counts as being online itself. |
| POST   | `/chat/messages` | JSON `{ text }` → the saved message. Needs the CSRF token in a header (the theme fragment puts it into every page as `<meta name="yy-csrf">`). More than 5 messages in 5 seconds: 429 with `retryAfter` (ms). |

Both need the name cookie (otherwise 401). Who is online is kept in memory by `ChatService` (empty after a restart).

### Jukebox (`MusicController`, prefix `/music`)

Everything needs the name cookie: the page sends visitors without it to the name entry and back again, the other routes answer 401. See [Jukebox](#13-jukebox).

| Method | Path                         | Description                                                      |
|--------|------------------------------|------------------------------------------------------------------|
| GET    | `/music`                     | Hidden page (not linked anywhere): upload, play, download and edit songs, build jukebox links |
| GET    | `/music?album=3`             | The same, with album 3 chosen in the upload form ("Upload here" without JavaScript) |
| POST   | `/music/upload`              | Upload songs (`files`, several at once; `songDate` = `yyyy-MM-dd` for all of them, default today; `albumId` = the album for all of them, empty = "Unsorted") |
| POST   | `/music/{id}/edit`           | Change title and date (`title`, `songDate`); uploader only       |
| POST   | `/music/{id}/delete`         | Delete the song and its file; uploader only                      |
| POST   | `/music/{id}/move`           | Move the song into an album (`albumId`), or back to "Unsorted" (`albumId` empty); anyone |
| POST   | `/music/move`                | Move several songs at once (`ids=3,7,12`, the ticked songs; `albumId` as above); anyone |
| POST   | `/music/albums`              | Create an album (`name`); anyone                                 |
| POST   | `/music/albums/{id}/rename`  | Rename the album (`name`); creator only                          |
| POST   | `/music/albums/{id}/delete`  | Delete the album; its songs go back to "Unsorted". Creator only  |
| GET    | `/music/{id}/audio`          | The song file to play; range requests (seeking) are answered with 206 |
| GET    | `/music/{id}/download`       | The song file as a download, named after its title               |
| GET    | `/music/playlist?ids=3,7,12` | JSON for the jukebox: `[{ id, title, date, url }]` in the link's order; unknown ids are left out |
| GET    | `/music/pick?have=3,1`       | The "jukebox" easter egg: JSON of one song – the first one without `have`, otherwise a random one not in `have`; 204 when none is left |
| POST   | `/music/{id}/played`         | Counts one play (from the jukebox, after 30 s of listening). Needs the CSRF token in a header; 204, or 404 for an unknown song |

---

## 7. Order Lifecycle

### Status Transitions

```
OPEN
  │  Whoever calls clicks "Mark as ordered"
  ▼
ORDERED  ←──── (Reopen resets status back to OPEN)
  │  Creator clicks "Close order"
  ▼
CLOSED
  │  Creator clicks "Archive"
  ▼
ARCHIVED
```

### Detailed Flow

1. **Create order** — Creator chooses a location, the restaurant, date and menu list.
   - The restaurant is picked from a list that holds only the chosen location's restaurants (and those without location). While no location is chosen, all of them are there, grouped by location, and picking one fills in its location. When the location changes, the restaurant only stays if it fits there; otherwise it's back to "Choose a restaurant…" (`js/restaurant-select.js`, on the edit form too). "New restaurant…" creates one from the name typed in at the location; if that name already exists there, a hint offers to pick it instead. The server refuses a restaurant of another location ("Burger Barn is in Frankfurt. …").
   - Below the restaurant, its opening hours on the weekday of the chosen date, or that it's closed then (see *Opening hours*).
   - On the edit form the order's own restaurant stays selectable while its location stays, even if the restaurant is at another location (older orders). The server only checks the location there when the restaurant or the location changes, and otherwise sends the user back to the form with the message.
   - Optionally the order gets a name ("Christmas order"), shown on the tile next to the restaurant.
   - "Paid By" as well as the PayPal and Wero links can optionally be entered right away if already known.
   - The PayPal and Wero links are pre-filled from the creator's most recent order and can be changed or cleared.
   - Only **visible** menu lists are offered for selection, and only those of the chosen restaurant (plus lists nobody has given a restaurant yet, marked "no restaurant yet"). The script in `order-create.html` filters them when the restaurant changes: a restaurant with exactly one list gets it preselected, one without lists starts a new list. The script makes that choice again whenever the restaurant changes; a list picked by hand stays picked as long as it is shown. Before a restaurant is chosen, a hint asks for it.
   - When creating a brand-new list inline, it becomes the restaurant's list, and a "Use this item list next time" checkbox (preselected, but uncheckable) controls whether the list stays visible for future orders.
   - "Start with" makes the new list a copy of one of the restaurant's lists, hidden ones included (see *Copying a list*). "Don't offer "…" for new orders any more" (ticked) hides the old list. An empty name takes the old list's.
   - With "Fill it from a menu right away", creating the order leads straight to the menu import for the new list.
   - For lists with weekday items, a badge shows how many items there are on the chosen date ("4 on Monday").
2. **Participants select dishes** — Each user picks menu items with quantities, from what is on the menu on the order's weekday (see *Weekday menus*), and for items with options the choice or extras per dish (see *Extras and choices*). The selection is saved as a `UserOrderSelection` with `SelectionItem` entries.
3. **Mark as ordered** (ORDERED) — Whoever phoned the order through confirms "Mark as Ordered" in the phone dialog and gives a contact name (prefilled with their own name). The signed-in user is stored as the caller (`FoodOrder.caller`): from then on the order page's header says "Called in by …" (next to "Created by" and "Paid by"), and the caller is thanked along with the others (see *Say thanks*). If the order is reopened, the caller is kept but only shown again once the order is placed or closed again; whoever marks it as ordered after that becomes the new caller. Orders placed before this version get their caller once, on the first start, from their contact name (`DatabaseMigration.backfillCallers`): if it is the name of exactly one user (ignoring case and surrounding spaces) who was registered by the order's date. "Otto (ext. 42)" and cost splits stay without a caller. The migration only runs while no order has a caller yet, so later renames or new users don't move old orders to someone else. Users see a warning if they try to change their selection afterwards.
4. **Close order** (CLOSED) — Creator optionally enters the total tip **or** the total amount paid (the other field is calculated: tip = total paid − order sum) and can fill in or correct "Paid By" as well as the PayPal and Wero links. The tip is split evenly among all participants who have at least one item.
5. **Manage payments** — Users mark themselves as paid; the creator can confirm or revoke payments. In "All Participants", everyone who still has to pay on a closed or archived order stands out: light red row with a red bar on the left, amount in red and a red "UNPAID" badge (`.participant-unpaid` in `dashboard.css`). Rows without items on a regular order owe nothing and keep the grey badge, as do all rows while the order is still open or ordered.
6. **Archive** (ARCHIVED) — Order disappears from the dashboard and moves to the archive.

### Tip Calculation

```java
tipPerPerson = tipAmount / numberOfParticipantsWithItems
// Rounding: HALF_UP to 2 decimal places

// Only the total entered (totalAmount, no tipAmount):
tipAmount = totalAmount - sumOfAllSelections   // only if >= 0
```

### "Cost split" Order Type (SPLIT)

One person buys everything; there is no menu list and there are no items. Users join via "I'm in" (a `UserOrderSelection` without `SelectionItem`s) and can leave again while the order is OPEN. Everyone who joined is a paying participant.

- **When creating**, the total amount (`splitTotal`) is optional. Tip, menu list, phone order and the ORDERED status do not apply.
- **While open**, participants only see the number of participants and join. Only the creator sees amounts: the total and the *current maximum* per person (it drops with every person who joins; also on their dashboard tile), and without a total a calculator: price per person × participants = total. The final amount and payment options appear for everyone only after closing.
- **When closing**, the creator enters either the total (`splitTotal`) or a price per person (`splitPerPerson`); the other field is calculated. If only `splitPerPerson` arrives, the server sets `splitTotal = splitPerPerson × participants`. The order is not closed without an amount.

```java
splitShare = splitTotal / numberOfParticipants
// Rounding: UP to 2 decimal places, so the person who paid never loses cents
```

### Weekday menus

A menu list can contain items that are only offered on certain weekdays – for example a lunch menu with schnitzel and burgers on Monday and pizza on Tuesday. The weekdays are chosen per item with the Mon–Sun buttons when adding, editing or importing it; with none ticked, the item is offered every day.

- The order page only shows items offered on the **weekday of the order date** (`OrderController.buildOrderDetailModel` → `menuItems`), with a "Tuesday menu" badge next to the heading as soon as the list has weekday items.
- When the date changes, the menu changes with it. Items the user already picked stay visible to them, so they don't silently disappear on the next save: first in the grid, as a card with an amber frame, the flag "Not on Wednesday's menu" and "Normally only offered on Tue".
- Below, the creator can expand "Not on Tuesday" with the list's other items to edit or delete them.
- Phone order, totals and payments still count every picked item.
- **Picks from another day's menu** (picked before the date or the item's days changed; `offDayItemIds`, `offDayPicks`, `offDayPickers` in the model):
  - While the order is open or ordered, an amber "Not on Wednesday's menu" banner above the summary lists every such pick (who, how many, what, which days; your own first). The creator is told to check with the restaurant before calling.
  - The phone order dialog shows the same banner; the affected rows are highlighted, with a days badge and "Picked by …". The date there includes the weekday.
  - In "My Summary", "All Participants" and "Your Order" every such line carries an amber badge such as "Tue only" (fragment `fragments/weekdays :: offDayTag`, look `daysTag`).
  - **Already while changing the date** (`order-edit.html`, open or ordered order) a "Not on Thursday's menu" warning below the date field lists every pick that isn't offered on the chosen date's weekday. It updates in the browser whenever the date changes (the picks with days come as `dayPicks` from `OrderController.editForm`, their days are in `data-days`) and disappears when everything fits. Saving still works; the warning doesn't block anything.

### Opening hours

A restaurant can have opening hours: per weekday up to three time ranges (`OpeningHours.MAX_RANGES_PER_DAY`, e.g. lunch and dinner), and a note for what they don't say ("Closed on public holidays"). Public holidays and holiday closures aren't modelled; that's what the note is for.

- **Entering** on the restaurant form (`restaurant-edit.html`, script `js/opening-hours.js`): "+ Time range" adds one to a day, × removes it, "Same as Tue" takes over the day before's hours, "Remove all" clears the week. A range with only one time, or the same time twice, can't be sent: the browser says why, and the server refuses it too (`OpeningHours.fromForm`, message via `RestaurantService.openingHours`). Ranges that overlap or touch become one; seconds are dropped.
- **Stored** in the column `restaurant.opening_hours` as text, Monday first: `TUESDAY=11:30-14:30,17:30-22:00;WEDNESDAY=…` (`OpeningHours.format` / `parse`). As soon as any day has hours, a day without counts as closed. Without any (null) nothing is known: no status, no warnings. A range that ends at or before its start runs past midnight (`18:00-02:00`, still open on the next day until 02:00); `18:00-00:00` ends at midnight.
- **Restaurants page:** "Open now · until 14:30", "Closed now · opens at 17:30" or "Closed today · opens tomorrow at 11:30" (`OpeningHours.statusAt`). A click unfolds the week: days in a row with the same hours share a line ("Tue–Fri", "Sat, Sun"; `getLines`), today's line in bold, then the note.
- **Order form** (create and edit): below the restaurant select, its hours on the weekday of the chosen date ("Open on Tuesday 11:30–14:30, 17:30–22:00") or, in amber, "Pizza Palace is closed on Mondays." The hint follows the restaurant and the date as they change; each option carries the week as `data-hours` (Monday first, separated by `|`, empty for a closed day: `OpeningHours.getDayLabels`). It doesn't block anything.
- **Order page,** while the order is open or ordered: the hours of the order's day next to the date. If the restaurant is closed on that weekday (`Restaurant.isClosedOn`), an amber banner "Pizza Palace is closed on Mondays." tells the creator to check with the restaurant or change date or restaurant, and everyone else to check with the creator.
- **Phone order dialog:** next to numbers and address, the hours of the order's day or "Closed on Mondays"; on the order's day itself also "Open now, until 14:30" or "Closed now, opens at 17:30" (the model's `now`); then the note.
- **What time it is** goes by the restaurants' clock, not the server's: the `Clock` bean from `config/TimeConfig` runs in the time zone `yatta.time-zone` (env `YATTA_TIME_ZONE`, default `Europe/Berlin`). A server on UTC would otherwise be an hour off in winter and two in summer, and around midnight even on the wrong day. The browser's clock isn't used; the order forms only need the weekday of the date chosen.

### Categories

A menu list can be divided into categories, e.g. "Lunch menu" and "Menu", or "Pizza", "Pasta", "Drinks". Each category can have a note that the order shows right under its heading – typically when it is offered ("Mon–Fri 11:30–14:30 only"). The note is plain text; the order date or time is not checked against it.

- **Order page:** if the list has categories, the day's items are grouped under them (`MenuSection.group`): heading with the number of items, the note on a tinted background, categories in their order, items without a category last under "Other items". Categories without items that day are left out. Your own picks from another day's menu come first, before the first heading (`MenuSection.dayMenu`, a section with `offDay`); without categories they lead the grid as before. From three headed sections on there are jump links at the top. Without categories the page looks as before.
- **Managing** (list creator only): the "Categories" button in the list's header opens a panel to add, rename, change the note, move (↑/↓) and delete. Deleting removes only the category; its items stay in the list. "Sort the items into categories" shows every item of the list (other weekdays too) with a select each, to sort many at once.
- **Items:** "Add Item" and the edit page get a "Category" select as soon as the list has categories.
- **Phone order:** the lines follow the order of the categories, with the category under the name (e.g. "Lunch menu"), so it's clear on the phone which menu a dish is from.
- Categories belong to the list: someone using another person's list for their order sees the grouping but can't change it. At most 50 categories per list.

### Suggested dishes

The restaurant has a dish the list is missing, and whoever made the list isn't around: anyone else who orders along can put it on the list while the order is **open** ("Suggest a dish" next to "Select Your Items"; the list's creator uses "Add Item" instead).

- **Dialog:** name and price (both required), optionally a description and, if the list has categories, a category. "Put one in my order" (ticked by default) adds one dish of it to the user's order. The dish goes on the list for this and later orders, offered every day and without options; the list's creator can refine it in the item form.
- **Nothing gets lost:** the page reloads after suggesting, so the dialog sends along what is picked on it right now (`carrySelection` plus the fields of the selection form) and `OrderController.suggestItem` saves that first. If a dish is still missing its choice, the dialog doesn't send and the selection form shows the missing choice instead.
- **Checks** (`OrderService.suggestItem`): name trimmed and cut at 100 characters, price between €0 and €9,999.99 (`checkSuggestion`); a dish with the same name (case and spaces ignored) on the menu of the order's day is refused (`findOnMenu`), one only offered on other days may be suggested. Not on cost splits, orders without a list or once the order is ordered, closed or archived. Errors open the dialog again with what was entered.
- **Display:** the card carries "Suggested by Anna" (or "Suggested by you", `.item-suggested-badge`, dashed frame in the theme's accent colour). The phone order adds "Suggested by Anna, check the price" under the line. After suggesting, the page jumps to the new card (`#item-<id>`), which flashes briefly.
- **Taking it off again** (`OrderService.mayRemoveSuggestion`): the order's creator and whoever suggested it, via the bin on the card (`/orders/{id}/suggestions/{itemId}/delete`). While the order is open, their own picks of it in this order go with it (`removeSuggestion`), e.g. after a typo; if anyone else picked it, in this or another order, or the order has been placed with it, it stays. The list's creator deletes suggested dishes like any other item.
- **Keeping it:** the list's creator keeps a suggestion with the ✓ button on the card (`acceptSuggestion`): the badge goes, and from then on only they can delete it on the order page. The hidden list page shows the badge and the ✓ button, too; the edit page shows who suggested an item.
- **Database:** Hibernate adds the column `item.suggested_by_id`; existing items stay `null`, i.e. the list's creator's own.

### Extras and choices

An item can have options (`ItemOption`, entered under "Options" in the item form as rows of name and price). Whether the item has a base price decides what they mean:

| Item | Options are | Per dish | Example |
|------|-------------|----------|---------|
| **with** a base price | extras, price = surcharge | any number (or none) | Mixed salad €7, + chicken €3, + salmon €5 |
| **without** a base price | choices, price = full price | exactly one (required) | Red curry with rice: chicken €11.50, beef €13.50, tofu €10.00 |

- **Order page:** The options are listed with their prices below the item; items with choices show "from €…" (the cheapest option). Once a quantity is set, there is one row of buttons per dish (choices: radio, extras: checkboxes) with a "Comment" button (see *Comments per dish*); each row can be removed on its own with ×. If a dish is missing its choice, the browser blocks saving and marks the row red.
- **Form fields:** `qty_<item>` = number of dishes, `opt_<item>_<n>` = option(s) picked for dish `n` (from 0), `comment_<item>_<n>` = comment on dish `n`. The server (`OrderService.saveSelection` → `linesFor`) checks that items without a base price have exactly one of their own options per dish (otherwise `InvalidSelectionException`, a message on the page, nothing saved), ignores options of other items and merges identical dishes into one line with a quantity. What was picked is put back on reload as JSON in `data-initial` (model `itemUnits`).
- **Phone order:** `OrderService.getOrderLines` adds up identical dishes across all participants ("2× Red curry with rice (Chicken)"), in the order of the categories (see above); every variant has a line of its own with the category and, if needed, "Picked by …".
- **Editing:** An item without a price and without options can't be saved (`OrderService.checkItem`). Once ordered, an item can't switch between "with base price" and "without", since the prices of existing orders would change (field locked; the server refuses it with `InvalidItemException`). Ordered options can be renamed and repriced but not removed (lock instead of ×). As with the base price, price changes also apply to existing orders and therefore have to be confirmed (see *New prices for ordered items*).
- **Database:** Hibernate creates the tables `item_option` and `selection_item_option`; `DatabaseMigration` allows `NULL` in `item.price` (and in `food_order.place_name`, since orders with a restaurant may have no name).
- The menu import doesn't recognise options; add them in the item form after importing.

### Comments per dish

Every dish of a selection can have its own comment for the kitchen (`SelectionItem.comment`), e.g. three kebabs with veal: the first "no onions", the second "no tomatoes", the third without a comment.

- **Order page:** Once a quantity is set, every dish has a row of its own, also for items without options. "Comment" shows the input; a field left empty disappears again when you leave it. Comments are put back on reload (`itemUnits`: per dish `{"o": [option ids], "c": "comment"}`).
- **Saving:** `OrderController.saveSelection` builds a list of `OrderService.Dish` (option ids + comment) per item. `linesFor` merges dishes with the same options **and** the same comment (after `normalizeComment`) into one line; three different wishes make three lines with quantity 1.
- **Display:** The comment is shown with a speech bubble below the dish in "Your Order", "My Summary" and "All Participants". In the phone order it stands out (`.phone-order-comment`: bold, framed in the theme's accent colour) so it isn't missed on the call; the category above it is deliberately faint (`.phone-order-category`). There, `getOrderLines` adds up identical dishes with the same comment across all participants; dishes without a comment come before those with one.
- **Not to be confused with:** notes (see *Notes*) are for the whole order, comments for a single dish.

### New prices for ordered items

When the price of an item or option someone has already ordered changes, the totals of existing orders, the payments and the statistics change with it. So such a change has to be confirmed:

1. **Noticing:** In the form, the base price and ordered options carry their old price in `data-original`. If an amount differs from it (to the cent) on saving, the script in `item-edit.html` holds the submit.
2. **Signing in blood:** A dialog lists the changed prices (old → new) and says how many dishes in how many orders are affected, and how many of those orders are closed (`OrderService.getItemUsage` → `ItemUsage`). "🩸 Sign" only becomes active once your own name is in the signature field (case doesn't matter).
3. **Really sure?** A second dialog asks once more. Only "Yes, I know what I'm doing" sets the hidden field `priceChangeConfirmed=true` and saves. "Save with the old prices" puts the old prices back and saves the rest.
4. **Server:** `OrderService.updateItem` checks with `changesOrderedPrices` (base price or price of an ordered option changed, by `compareTo`) and refuses without confirmation with `InvalidItemException`. Renames, new options and prices of options nobody ordered need no signature.

### Menu import

With "Import Menu" on the order (or the checkbox when creating a new list), the creator reads in a menu:

1. **Choose the source** — upload a PDF or a photo (on a phone straight from the camera) or enter a web address. `WebPageFetcher` loads web pages on the server; only public http(s) addresses, also after redirects (localhost, private and link-local networks are refused), at most 20 MB. If the address leads to a PDF or an image, that is read; PDF links on the page are offered for reading directly.
2. **Recognise** (`MenuImportService`):
   - **With an API key (`ANTHROPIC_API_KEY`)** `ClaudeMenuReader` reads the menu with Claude (default model `claude-opus-5-5`, effort `medium`): PDFs are sent as a document (scanned ones too), photos scaled down as JPEG, web pages as text. The answer is bound to the `ScannedMenu` schema with structured output (name with menu number, description, price, weekdays, the menu's section as category; sizes as separate entries). Sections come with a short name without dates ("Mittagskarte KW 49" → "Mittagskarte"), so next week's menu lands in the same category, and with the note printed on the menu ("Mo–Fr 11:30–14:30"). The request is streamed so long menus can't run into a timeout. If a safety classifier declines the request, the API retries it on the recommended fallback model thanks to `fallbacks: "default"` (beta `server-side-fallback-2026-07-01`); switch off with `yatta.menu-import.fallbacks=false`.
   - **Without an API key** (or if Claude can't be reached) `MenuTextParser` does the work: lines ending in a price ("Pizza ...... 8,50 €"), name and price on separate lines, description lines and weekday headings ("Montag, 30.11.", "Mo - Fr:"). Opening hours don't count as headings, and a single day heading doesn't make a weekly menu. Scanned PDFs and photos need the API key. Only Claude recognises categories.
3. **Check** — every hit appears as an editable row (tick, name, price, description, category, weekdays). Rows without a price and items already in the list are left unticked; extra rows can be added. The category field suggests the list's categories and the recognised sections; "Category for all ticked" + "Set" puts every ticked row into one category (empty = none), e.g. "Lunch menu" for this week's lunch menu. Recognised sections are listed at the top with their note, which can still be changed there.
4. **Add** — only ticked rows with a name and a valid price are created via `OrderService.addItems`; the order then shows how many items were added. A row's category is the list's category of that name (ignoring case) or is created with the section's note (`ItemCategoryService.findOrCreate`); an existing category without a note gets it, an existing note is kept.

### Restaurant menu (book icon)

Every menu list can keep the restaurant's own menu, so everyone can look things up and check that our items and prices match.

- **Book icon** in the order's header (next to "Order") with the number of entries. It opens a dialog with all files and links: PDFs with a PDF icon, pictures with a thumbnail, links with a globe; a click opens them in a new tab.
- **Adding and removing** only by the list's creator (in the same dialog): upload several PDFs/pictures at once (max. 20 MB per file, at most 30 entries per list) or enter a link with an optional title. Without entries, others don't see the icon.
- **Files** (`MenuAttachmentService`): the type is detected from the content, not the name (PDF, JPEG, PNG, GIF, WebP). Files are stored under `uploads/menus/` with a random name and a matching extension, so nothing else is ever served. The same file is recognised by its SHA-256 checksum and kept only once.
- **Links** http/https only (`javascript:` and the like are refused); `https://` is added if missing. The server never opens links; they open in the users' browsers.
- **Menu import:** checkbox "Also keep the file as the menu" or "… the address as a link" (see above).

**Who may do what:** on the order page only the list's creator changes a list's items and menu. Someone who reuses another person's list for their order therefore sees no buttons there to add, edit, import or upload, but can still edit the order itself. On the list's hidden page (see *Managing menu lists*) everyone may change every list; so the rule keeps the order page tidy, it is no protection.

**When:** the list is edited while the order is `OPEN` or `ORDERED` (`canEditList` = the list's creator and an active order). A closed or archived order only shows "Your Order", not the list's items, so it offers no renaming, categories, import, "Add Item" or uploading and removing menu files either. The menu can still be viewed. The list is maintained from an active order that uses it, or on its hidden page.

### Managing menu lists (hidden pages)

A menu list doesn't belong to any one order, yet for a long time it could only be maintained on the order page. Two pages that aren't in the menu take care of that (login required, listed on `/links`). A list's page is linked from the restaurants page `/restaurants`, the overview only through "All Item Lists" on a list's page:

- **Overview `/orders/itemlists`:** all lists by restaurant (by location and name), newest first within a restaurant, with creator, number of items, categories and menu entries, use ("3 orders, last 05 Dec 2026" from `OrderService.getItemListUsage`) and the visibility switch. The name and the pencil open the list. Lists without restaurant come first under "No restaurant yet", each with a restaurant select and "Assign"; a yellow note counts them. The select already shows the restaurant all of the list's orders were at (`RestaurantService.suggestFor(ItemList)`; orders from before restaurants existed count by the place typed in), and nothing if that's unclear.
- **A list's page `/orders/itemlists/{listId}`** (`itemlist-edit.html`): on the left all items of the list, not filtered by weekday, grouped by category as on the order (`MenuSection.group`), with price, description, options, days and buttons to edit and delete. Ordered items carry "ordered" and a lock instead of the bin (`OrderService.getOrderedItemIds`). Above them "Categories", "Import Menu" and "Add Item". The restaurant in the header leads back to the restaurants page, filtered by its location. On the right the name, the restaurant (select with "Save", or "Assign" with the suggestion for a list without one), visibility, "Copy", the restaurant menu and the orders that use the list (the ten newest, linked, with their status; "at another restaurant" for orders moved away from the list's restaurant).
- **Who:** everyone may edit every list here, not only their own. A note at the top reminds that changes apply to every order with this list, closed ones included.
- **Technical:** the forms are the order page's (`fragments/list-editor.html`: `addItemForm`, `categoryPanel`, `menuFiles`) and go to the same controllers, just without an `orderId`. That tells `ItemListAccess` not to check the creator, and `ItemListAccess.back` leads back to the list's page (categories with `#categories`, the menu with `#menu`). Editing an item and the menu import also come back here without an `orderId`.

### Copying a list (new prices)

Orders don't keep their own copy of the items: changing a price changes it for every order with the list, closed ones included (see *New prices for ordered items*). So when a restaurant changes its prices, the new prices go into a copy of the list, and new orders use the copy.

- **Where:** in the order form ("Create new item list" → "Start with: A copy of …"), so whoever starts the next order can take over the new prices, or on the list's hidden page ("Copy").
- **What** (`ItemListCopyService.copy`): the categories (name, note, position), every item with price, description, picture, weekdays, category and options (name, price, position), and the restaurant's menu. Menu files are copied as new files (`MenuAttachmentService.copyAll`), because deleting an entry deletes its file; links are copied as they are; who added an entry and when stays; files gone from the disk are left out. Pictures of items are shared, as deleting an item never deletes its picture. Suggested dishes stay suggestions, unless the one who suggested it is the copy's creator.
- **Who:** whoever copies is the copy's creator and may change it on the order page right away; nothing in the copy is ordered yet, so new prices need no signature. The copy belongs to the old list's restaurant (in the order form: the order's).
- **The old list** stays as it is. By default it is hidden for new orders (`hideCopiedList` / `hideSource`); the orders that use it keep it.

### Moving orders and their lists

A list belongs to one restaurant, and an order's list should be its restaurant's. When an order moves to another restaurant (order edit form, `/restaurants/assign`), `RestaurantService.moveListAlong` checks its list: if every order that uses the list (and has a restaurant) is now at one other restaurant, the list goes there too, e.g. a list made for an order whose restaurant was picked wrongly. A list other orders still use at its restaurant stays, and the order page warns about it ("The item list … stays with …"); the list's page marks the order with "at another restaurant". Lists without restaurant are never assigned automatically.

### Notes

Every user can write one note per order, whether or not they take part and whatever the order's status (closed and archived orders included). The "Public" checkbox decides who sees it: ticked, everyone; otherwise only the author (default). Not even the order's creator sees other people's private notes.

- **Order detail:** a "Notes" card on the right, above "All Participants". The own note comes first ("You", with "Edit"), then the public notes of the others in the order they were first written. Each has a "Public" or "Only you" badge and the time of its last change. Adding and editing use the same collapsible form; clearing the text and saving deletes the note (as does the "Delete" button). After saving, the page jumps to `#notes`.
- **Phone order:** the "Order at …" dialog lists every note the user may see below the item table (their own private one with a lock), so that e.g. "no onions" is not forgotten on the phone.
- **Dashboard:** next to the participant count, a note icon shows how many notes of the order the user may see.

`OrderNoteService` checks visibility on the server (`OrderNote.isVisibleTo`); other people's private notes never reach the template. On saving, the text is trimmed, line breaks are normalised to `\n` and it is cut to 1000 characters.

---

## 8. Payment Handling

Supported payment methods (`PaymentMethod` enum):

| Method | Description                                   |
|--------|-----------------------------------------------|
| CASH   | Cash payment                                  |
| PAYPAL | Payment via the creator's PayPal.me link      |
| WERO   | Payment via the creator's Wero link           |

**Paid status:** A selection is considered paid when `paid == true` (self-marked) **or** `markedPaidByOwner == true` (confirmed by the creator).

**Dashboard display:**
- **For the creator:** Red alert showing number and total amount of outstanding payments
- **For other users:** Grey info box showing open amounts for the order
- **For everyone:** If a payer (`paidByName`) is set, the tile shows "Paid by <name>" below the creator

### Ka-ching! when paying (a joke)

Paying for lunch comes with a little show on the order page:
- **Opening the PayPal or Wero dialog** switches the app to the **Money look** (`?theme=money`, see "Seasonal looks", link-only) as a preview for this tab, in place and without a reload: money-green menu bar with gold coins, gold-coin avatars, coins and banknotes drifting down, a gold frame around the dialog, and the open-amount badge turns gold and pulses. A visitor (winged banknotes, a piggy bank, …) comes 3 seconds later. Closing the dialog without paying keeps the look – as a reminder – until the tab is closed or the payment is confirmed.
- **Confirming the payment** ("✓ Yes, I paid!" in the dialog, or the **Cash** button) plays a short show before the form is sent:
  - *PayPal / Wero:* coins and banknotes burst out of the button and fall back down.
  - *Cash:* the button jumps like a jackpot and a gush of gold coins springs out of it in high arcs, piling up in a heap at the bottom of the screen under the button, each coin landing with a little bounce.
  - Both: "Ka-ching!" rises from the button, a red PAID stamp slams onto the screen (the dialog or the page shakes from the blow) with a random one-liner below it ("Lunch karma +1", "Cash is king.", …), and the open-amount badge in the navbar flips like a coin and vanishes (the next page shows what is left, if anything). Then the form is sent as usual – after 1.7 s, for cash 2.4 s; the payment is stored exactly as before. A second click during the show does nothing.
  - Sending the form ends the Money preview, so the page after the payment shows the usual look again (during a season: the seasonal look).
- With "reduce motion" in the OS there is no show and the form is sent at once; the Money look still switches on, with nothing moving.
- Markup in `order-detail.html`: `data-yy-preview-on-open="money"` on the two pay dialogs (handled in `theme.js` via Bootstrap's `show.bs.modal`), `data-yy-preview-end="money"` and `data-yy-kaching` (`="cash"` on the Cash button) on the three forms that mark one's own share as paid. The show lives in `static/js/kaching.js` and `static/css/kaching.css`, which only the order page loads. The creator's buttons for marking other people as paid have no show.

### Open amounts in the navbar

If a user still owes money, a red badge with the total open amount appears next to their name in the navbar (dashboard, order detail, archive, contacts). That way they are reminded even when a shared link takes them straight to a new order. Clicking the name or the badge leads to the personal overview (`/`), which lists every open order under "Still to pay" with amount and payee and links to the order.

Every participation (`isParticipant`, so cost splits too) counts if it
- belongs to an order with status **CLOSED** (archived orders don't count, since participants can no longer mark them as paid there),
- is neither marked as paid by the user nor confirmed by the creator, and
- doesn't belong to the payee themselves. The payee is the payer (`paidByName`, case-insensitive), or the creator if no payer is set.

Amount per order = own items + tip share or cost share (`OrderService.getOpenDebts`). The "Open payments" and "Amount due" tiles on the overview and the columns of the same name on `/users` use the same calculation. `OpenDebtInterceptor` puts `openDebts` and `openDebtTotal` into the model of every page that contains a `user`. The badge itself is the fragment `fragments/open-debt-badge.html`.

### Payment calculator (dashboard)

The "Calculator" button next to "New Order" opens a dialog that lists payments from orders and adds them up — for example when someone collects money via another person's PayPal and that person passes the amount on in cash. It also opens with the shortcut **Alt+C** (Mac: **⌥C**) on the dashboard and via the link `/orders/dashboard?calculator` (the parameter survives both login steps and is then removed from the address bar). A short note at the top of the dialog explains what it is for. The calculator changes no data and is available to every user.

- **Payments:** every participation (`isParticipant`) that is marked as paid by the participant or confirmed by the creator, in orders of any status. Archived orders are hidden by default (see the *Archive* filter). Amount = own items + tip share or cost share (`getPerPersonCharge`). Grouped by order (newest first) with place, date, creator and — if different — payer; each row shows participant, payment type and amount.
- **Not paid yet** (optional, see the *Unpaid* filter): participations in orders with status CLOSED that are neither marked as paid nor confirmed by the creator — the same rules as `getOpenDebts`, so without the payee themselves. The viewer's own open amounts are left out here, they are listed under *Own debts*; so are amounts others owe the viewer (the viewer is the payee), they are listed under *Owed to me*. Otherwise they would count twice. They show up as rows marked "Not paid yet" and count towards the total like payments.
- **Filters** (multiple choice; nothing selected = no restriction; different filters apply together):
  - *Paid by:* who receives the money (`OrderService.getPayee`: `paidByName`, otherwise the creator; case-insensitive)
  - *Payment type:* PayPal, Wero, Cash (plus "Not specified" for old rows without a payment type)
  - *PayPal link / Wero link:* the orders' links. With at least one link selected, only payments made through a selected link count — PayPal payments through the order's PayPal link, Wero payments through its Wero link. Cash payments drop out then.
  - *Order date:* from/to
  - *Unpaid:* switch "Include amounts not paid yet", off by default. The payment type of an unpaid amount isn't known yet: the *Payment type* filter doesn't apply to it, and the link filters compare with the order's PayPal or Wero link.
  - *Archive:* switch "Include archived orders", off by default. While it is off, the list states how many payments from archived orders are hidden, and filter chips that only come from archived orders are not offered.
- **Unticking:** whole orders (checkbox in the header, half-ticked for a partial selection) or single payments can be left out; the total updates right away. "Select all"/"Select none" apply to the payments currently shown.
- **Own debts** (optional, switch "Add my open debts"): the open amounts from `getOpenDebts` (the same as in the red badge), each can be unticked; with a "Paid by" filter set, only debts to those people. They are added to the total — someone who collected money for another person and passes it on in cash pays their own debts to that person along with it.
- **Owed to me** (optional, switch "Subtract what others owe me"): unpaid participations of others in orders with status CLOSED where the viewer is the payee (`getPayee`), each can be unticked. With a "Paid by" filter set, only amounts owed by the selected people count — here it means the debtor, not the payee. So with "Paid by: Max", the viewer's debts to Max (+) and Max's debts to the viewer (−) end up in the same calculation. The amounts are subtracted from the total; while the switch is on, the debtors are offered as "Paid by" chips, too.
- **Adjustment (±):** a free amount, e.g. cash already handed over (negative), with an optional note (max. 80 characters, e.g. "cash handed over on Friday"). The note is shown in italics next to "Adjustment" in the footer (cut if space is short) and in the shared summary; without an amount it shows nowhere. Like the amount, it only lasts while the page is open.
- **Result:** Payments + Not paid yet + My debts − Owed to me ± Adjustment = Total (red if negative), pinned to the bottom of the dialog. Below it, who pays whom in words, with the amount without a sign: "You pay Nik" (positive total) or "Nik pays you" (negative); at 0 the line is hidden. The name is the one person behind everything ticked (`counterpart`): the payee of the payments (`paidBy`), the payee of the viewer's debts, the debtor under "Owed to me". If that is several people, or the viewer themselves (payments for one's own orders aren't passed on to anybody), the name is left out: "You pay" or "You get". With a "Paid by" filter on one person it is always clear.
- **Share:** the "Share" button in the dialog header (disabled while nothing is ticked and there is no adjustment) switches the dialog to a preview of a short summary for the person being paid; the arrow next to the title goes back to the list. The summary only contains what is ticked: "Orders" (place, date and amount per order; with "With people" also one line per participant with payment type or "not paid yet", with "Orders only" just the number of people), "My debts" (… · to *payee*) and "Owed to me" (… · from *debtor*) when their switches are on, the parts of the total (only if there is more than one, the adjustment always, with its note — wrapped below it if it doesn't fit on the line, at most two lines), the total and, highlighted below it, who pays whom ("Paul pays Nik €49.45", "Nik pays Paul €9.40", without a clear person "Paul pays …"/"Paul gets …", at 0 "Nothing to pay"). It says who it is from (the viewer's name) and the date; filters, links, checkboxes, creators and unticked rows are left out. Actions, each only where the browser supports it: *Share…* (Web Share API with the PNG file, e.g. to a messenger on the phone), *Copy image* (Clipboard API; hidden on touch devices that can share, since the share sheet copies too), *Save image* (download `payment-summary-<date>.png`) and *Copy text* (the same summary as plain text; without the Clipboard API, e.g. over plain HTTP, via a hidden text field). Closing the dialog returns it to the list.

Technical: the dialog is the fragment `fragments/payment-calculator.html`, the logic lives in `static/js/payment-calculator.js`. Every time it opens it loads `GET /orders/payment-calculator/data` (`PaymentCalculatorService`; amounts in cents so the browser adds them up without rounding errors); filtering and adding up happen in the browser. The browser remembers the filters and switches in `localStorage` (`yy-payment-calculator`), unticked payments only while the page is open. On phones the filter block starts collapsed; a badge shows the number of active filters.

The footer and the shared summary both take their figures from `collect()`, so they always show the same total. The summary is drawn in the browser on a canvas (`paintSummary`, 560 CSS pixels wide at twice the resolution, always light whatever look is active, with a cut-out of `logo.png`; very long lists are drawn at a lower resolution so the canvas stays below the size limit of mobile Safari) and kept as a PNG `Blob` before anything is clicked, because Safari only shares directly inside the click. No server, no library. The choice "With people"/"Orders only" is stored in the same `localStorage` entry (`shareDetail`). The viewer's name comes from the attribute `data-user` on the dialog.

### Last transactions (hidden page)

With many open orders it is easy to lose track of who marked something as paid — and a marking doesn't mean the money actually arrived. The page `/orders/last-transactions` (not linked anywhere, only after login) therefore lists every marking as paid and every take-back with its time, so the payee can check them against PayPal, Wero or the cash box. If the money didn't arrive, the link opens the order, where the marking can be taken back ("Unmark paid"). The page itself changes no data and is available to all users.

- **List:** all `PaymentEvent`s of the chosen period, newest first: time, participant → payee, order (linked), amount, payment method and status "Marked paid" or "Taken back" with the person who clicked ("(owner)" = creator). A marking that was taken back later is greyed out with the amount struck through and the note "taken back later".
- **Not listed:** shares of the payee themselves — nobody pays themselves (as in `getOpenDebts`).
- **Filters** (GET parameters, applied as soon as they change): *Period* (7, 30 — default —, 90 days, 12 months, all time), *Paid to* (payee, case-insensitive; the viewer's own name carries "(me)"), *Payment type*. Invalid values are ignored.
- **Totals:** count and sum of the markings in the list that are still in place, overall and per payment method — to compare with the PayPal or Wero history.
- **"Marked as paid earlier":** markings from before the page existed have no time. Paid participations without a single `PaymentEvent` are therefore listed in a section of their own below, as long as their order has status CLOSED. *Paid to* and *Payment type* apply there too, *Period* doesn't.

Technical: the data comes from `TransactionService` (read-only), the page is `last-transactions.html`; the payment method badges come from `fragments/payment-method.html`. On phones the payment method and status move into the neighbouring cells so the table doesn't scroll sideways.

### Leaderboard (hidden page)

Who spent the most, who ate the most broilers? The page `/leaderboard` (not linked anywhere, listed in `links.html`, after login only) ranks everyone by one figure, filtered by time span, location, restaurants and dishes. It changes no data and is open to all users.

- **Default:** no filters, time span = the current year (1 Jan–31 Dec), ranked by "Money spent", most first.
- **Time span:** from/to date fields, plus the buttons *This year*, *Last year*, *Last 30 days* and *All time* (from the very first order). **The end date always counts**; a hint next to the fields says so ("Both days count"), and so does the chip of the time span ("end date included"). Dates in the wrong order are swapped, with a note saying so.
- **Location:** Kassel or Frankfurt (otherwise all).
- **Restaurants:** multiple choice with search; it offers the restaurants of the chosen location with orders in the time span, with their number of orders and location. Restaurants are grouped by name (case-insensitive), orders without a restaurant by the typed-in place.
- **Dishes:** multiple choice with search; dishes with the same name count together across restaurants and item lists, and the list shows the quantity and the restaurants they came from. Above them, two groups "From every restaurant": *All broilers* and *All fries* (see `DishGroup` below). Picking a dish switches the ranking to "Dishes", unless the ranking was picked by hand.
- **Rank by:** *Money spent*, *Dishes* (quantity), *Orders joined*, *Ø per order*, *Tip* (own tip share; not with a dish filter), each *Most first* or *Fewest first*. The table's column headers sort too (a second click turns the order around).
- **When the data really starts:** if the first counted order comes after the start of the time span, a note says so: "With these filters the data only starts in March 2026. The first order that counts is from …". Below the filters it always says from when to when the counted orders run, with the number of orders and people.
- **Display:** a podium for the top 3 (a tie = the same place, counted 1, 1, 3), from four people on also a bar chart of everyone (one colour, value at the end of the bar, its own colour in dark mode), and below it the table with all figures, favourite dish and first/last order. The user's own row is highlighted. Active filters show as chips above the result; the × on a chip removes the filter.
- **Share as a link:** all filters, the time span and the ranking are in the URL. On load the page rewrites the address into one canonical form (`history.replaceState`, e.g. `?from=2026-01-01&to=2026-12-31&location=kassel&group=broiler`); "Copy link" copies it (without the Clipboard API a text field to copy from appears). The parameters are in the route table above and on `/links`.
- **Export:** the "Export" menu downloads exactly the current view: *Excel* (`.xlsx` with the sheets Leaderboard, Orders, Dishes and Filters), and *CSV* and *JSON* each for the leaderboard, the single participations ("Orders") or the single dishes ("Dishes"). Time span, location, filters and ranking are in the file name (`yatta-yam-yam-leaderboard_2026-01-01_2026-12-31_kassel_broilers_by-dishes.csv`) and in the file: in JSON under `filters` and `data`, in Excel on the *Filters* sheet, with the first and last counted order, the link to the view and the counting rule. CSV: UTF-8 with BOM, comma, amounts as `12.50`; cells starting with `=`, `+`, `-` or `@` get a leading `'` (no formulas in Excel).

**What counts** (`LeaderboardService`): as in Wrapped, orders in status CLOSED or ARCHIVED dated within the time span, and per order the participants per `OrderService.isParticipant`.

| Figure | Without a dish filter | With a dish filter |
|--------|-----------------------|--------------------|
| Money spent | own items + `getPerPersonCharge` (tip or cost share), paid or not | only the lines of the chosen dishes, without tip |
| Dishes | sum of the user's item quantities | quantity of the chosen dishes |
| Orders joined | participations | participations with at least one chosen dish |
| Ø per order | money spent ÷ orders joined | the same |
| Tip | sum of the user's tip shares | – |

On a tie, names are listed alphabetically. With a dish filter, people who had none of the dishes are left out.

**Telling broilers and fries apart** (`DishGroup`): there is no "is a broiler" field; the groups recognise dishes by the item's name and the chosen options. Comparison is lower-case, with ä/ö/ü/ß as ae/oe/ue/ss and ½ as 1/2; whatever follows "ohne", "statt", "no", "without" … doesn't count ("Salat ohne Pommes" is no fries dish).

- *Broiler:* "Broiler", "Hendl", "Grillhähnchen", "Brathähnchen", "Grillhuhn" … in the name or an option; an item called just "Hähnchen"; or "Hähnchen"/"Huhn"/"Chicken" together with "½", "halb…", "ganz…", "half" or "whole" (in the name or an option). "Chicken Wings" or "Döner mit Hähnchen" don't count.
- *Fries:* "Pommes", "Fritten", "Frites" or "Fries" in the name or an option ("Currywurst mit Pommes", side "Pommes").

The line's quantity is what counts. If the dishes go by other names, the words belong in `DishGroup`.

Technical: `LeaderboardController` (page and export), `LeaderboardService` (parse the filters and write them as a URL, load the data, rank; read-only), `LeaderboardExport` (CSV, JSON and XLSX without a library: the XLSX is a hand-written Office Open XML zip), `Ranking` (places with ties, also used by Wrapped), `DishGroup`. Page `leaderboard.html`, styles `static/css/leaderboard.css`, script `static/js/leaderboard.js` (canonical address, copy link, search in the pickers). The filters are a plain GET form; the pickers and the export menu are Bootstrap dropdowns.

### User statistics

The overview (`/`, `AppUserService.getStatsForUser`) and the `/users` page (`getAllUserStats`) count an order when `OrderService.isParticipant` is true: on item orders with at least one item, on cost splits every person who joined (they have no items).

- **Orders joined:** number of these participations
- **Total spent** (`/users` only): sum of the paid participations, each own items + `getPerPersonCharge` (tip share or cost share)
- **Open payments / Amount due:** from `getOpenDebts`, so the same figures as the badge in the navbar
- **Thank-yous received** (`/` only, from the first one): how often others said thanks for the user's work (`ThanksService.countReceived`, see [Say thanks](#say-thanks))

### Year-end review "Wrapped"

A year-end review in story format (like Spotify Wrapped): slides to tap through with one year's figures, first for everyone and per location, then for the logged-in user. Completed years are offered and, from mid-December, the running one: Wrapped 2026 is available from 15 December 2026 with the orders up to then ("so far"), and in January with the final figures (`WrappedSeasons.isAvailable`, start `WrappedSeasons.start`). Start and end can be moved per year, see [Days per year](#year-end-review-wrapped) below.

- `GET /wrapped` (`wrapped-years.html`) lists all offered years with orders as cards, newest first, each with orders, paid in total, most popular dish and the user's own orders and spending (`WrappedService.getYearSummaries`). The running year's card says "Orders so far · final figures in January". A click plays that year's story. While there is no year with orders yet, one card announces the next year with its start day ("Coming on 15 December 2026"). The × leads to the dashboard.
- `GET /wrapped?year=2025` (`wrapped.html`) plays that year's story. While the year is not over (from its start, usually 15 December), the first slide says "Orders so far · final figures in January" and the summary "… of 2026 so far". A year before its start, a future, an invalid or a missing year leads back to the overview. The × and the last slide ("All years") lead to the overview as well.

**What counts** (`WrappedService`): orders dated in the chosen year with status CLOSED or ARCHIVED (their amounts are final) and at least one participant according to `OrderService.isParticipant`. Open and ordered orders only count once they are closed; orders without a location only count on the "together" slide.

**Per location (Kassel, Frankfurt) and overall:**

| Figure | Calculation |
|--------|-------------|
| Orders | number of counted orders |
| Dishes | sum of all item quantities (cost splits have no items) |
| Paid in total | item sum + tip of item orders, plus `splitTotal` of cost splits |
| Tip in total | sum of `tipAmount` of item orders |
| Ø tip per order | tip in total ÷ number of item orders (including those without a tip), plus its share of the item value in percent |
| People | number of distinct participants |
| Most popular dishes | top 3 by quantity. Items with the same name (ignoring case) are added up across menu lists, and so are all variants of an item (options, comments). The first place comes with the restaurant the dish came from most often and, for items with options, the variant picked most ("usually with Kalbfleisch", for extras e.g. "Chicken and Salmon"); if the dish was mostly ordered without extras, there is none |
| Favourite place, busiest weekday | by number of orders (restaurant or `orderDate`; orders without a restaurant count by the place typed in) |
| Biggest feast | the order with the most participants |

If at least two locations have orders, one slide compares them directly (orders, dishes, paid in total, Ø tip, people); the highest value gets a crown.

**Personal** (logged-in user):

| Figure | Calculation |
|--------|-------------|
| Spent | per participation own items + `getPerPersonCharge` (tip share or cost share), paid or not |
| Orders, Ø per order, dishes, cost splits | from the user's own participations |
| Top dishes | top 3 by quantity, grouped as above |
| First / last order | date and restaurant |
| Favourite day, hungriest month, favourite place | by number of own orders |
| Biggest order | the user's highest amount on one order |
| Tip share | sum of the user's tip shares |
| Organised | counted orders the user created |
| Advanced the money | counted orders the user is the payee of (`paidByName`, else the creator – as for open payments), with the total amount; shown as a side note on "A little thank you", or on "Behind the scenes" if that slide doesn't show |
| Ranking | place by number of orders among everyone who ordered that year (same number = same place); only shown in the top three or the top half |
| Lunch buddy ("Your lunch buddy") | whoever was in the same counted orders most often, at least twice (on a tie whoever came first), with the restaurant where that happened most; plus the dish both had most (the highest of the two smaller counts, on a tie the one the user had more often), and with how many different people the user ate altogether |
| Thank-you ("A little thank you") | up to three people who advanced the money for the user (payee per `getPayee`, never the user), by count, then by the user's amounts in those orders; below them, set apart, how often the user advanced the money themselves ("Advanced the money"), so it doesn't read as if the user were left out or thanking themselves |
| Thank-yous received | other people's `OrderThanks` for counted orders the user is a recipient of (`ThanksService.isRecipient`); only shown if there are any |

On a tie, the entry that came up first in the year wins. The location where the user ordered most often comes first. Anyone who took part in no order that year gets a short note instead of the personal slides. The slides "Your lunch buddy" and "A little thank you" only show if there is a lunch buddy or someone who advanced the money; the summary names the lunch buddy.

**Hall of fame** (after "Locations compared", one slide per award):

| Award | Value per person |
|-------|------------------|
| 💸 Big spender – "Who spent the most?" | own items + `getPerPersonCharge`, as for "Spent" |
| 🍗 Broiler champion – "Who ate the most broilers?" | quantity of broiler dishes (`DishGroup.BROILER`, see [Leaderboard](#leaderboard-hidden-page)) |
| 🍟 Fries champion – "Who ate the most fries?" | quantity of fries dishes (`DishGroup.FRIES`) |

Each slide shows a podium for everyone ("Everyone") and below it the top 3 per location with orders that year (Kassel, Frankfurt; the user's location first). If nobody there had one, it says "Nobody yet". The same value = the same place, ties sorted by name; at most five names per list. Only people above 0 make the podium; the logged-in user is marked "you". If nobody ate a broiler or fries that year, the slide is left out. Calculated in `WrappedService.buildHallOfFame` from the same participations as the rest of Wrapped.

**Hint from 15 December to 31 January** (or as set on `/wrapped/setup`)**:** During this time, every page with a logged-in user (the overview `/` and all subpages, but not `/wrapped` itself and not the public `/version`) shows a small hint "🎁 Your 2026 Wrapped" at the bottom right, linking straight to the story (`/wrapped?year=2026`): in December the running year's (figures so far), in January the past year's (final figures). For this, `WrappedHintAdvice` (`@ControllerAdvice`) adds `wrappedYear` (`WrappedSeasons.hintYear`: the year whose season today falls in; if two overlap, the newer one) to every model if that year has orders; outside this time or without orders it is `null`. It also adds `wrappedSoFar` (the year is still running). The fragment `fragments/theme.html` then renders the hint as a `<template>` in `<head>`, and `static/js/wrapped-hint.js` places it in `<body>`. The × shrinks it to the gift icon; the browser remembers that in `localStorage` (`yy-wrapped-hint-min`) per year, in December with the suffix `-so-far` (e.g. `2026-so-far`): whoever shrinks it in December sees it full-size again in January with the final figures. Outside this time, `/wrapped` stays reachable but is not linked anywhere.

**Days per year (`/wrapped/setup`):** The hidden page `wrapped-setup.html` shows last year while its hint still runs, the running and the next year, each with where it stands ("Wrapped 2026 opens in 7 days, on Monday, 21 December 2026. …"), and sets per year "Opens on" (from then on the year is on `/wrapped`, for good) and "Hint until" (up to and including then the hint shows). It is stored in `WrappedSeason` (`WrappedSeasonService.save`); "Back to the usual …" deletes the row again. A start between 1 November of the year (against a slip of the month) and 31 March of the next is allowed, and an end from the start up to 31 December of the next year at the latest (`WrappedSeasons.problem`); otherwise a message explains what doesn't fit. The rules themselves are in `WrappedSeasons` (no database, so they can be tested): a year is available from its start on, even if that falls in January; before then it stays hidden even after the year is over. The day goes by the restaurants' clock (`Clock` from `TimeConfig`), so Wrapped opens at midnight in Europe/Berlin, not at midnight of the server. Like everything in the app, the page is open to everyone logged in and applies to everyone right away.

**Preview for testing:** `/wrapped?preview=on` makes the Wrapped rules act, for the user's own browser session, as if the next review had already opened (`WrappedPreview`, `WrappedSeasons.previewDate`): usually 15 December of the running year, or the start set on `/wrapped/setup`; once the running year's (and a late last year's) start has been reached, the real date applies. The running year then shows up in the overview and as a story (with the orders so far, marked "Preview · orders so far"), and the hint appears on every page. The overview shows a preview notice with the day it acts as and "End preview" (`/wrapped?preview=off`); otherwise the preview ends with the session. Other users are not affected. The parameter survives the name entry.

**Release notes:** There the feature is deliberately only mentioned as "A secret statistics feature", without details. v1.17.0 only hints at the hall of fame and the leaderboard ("And the medal goes to …"), without naming the hidden page.

**Rendering:** `wrapped.html` renders each slide as a `<section class="wr-slide">`. `static/js/wrapped.js` turns them into a story: tapping on the right, arrow right, space or swiping left moves on; the left third, arrow left or swiping right goes back. Bars at the top show the progress, the slide number is kept in the URL hash (reloading stays on the slide), and big numbers count up when they appear (not with `prefers-reduced-motion`). Without JavaScript the slides are shown one below the other. Styles: `static/css/wrapped.css`.

---

## 9. Configuration

All settings are in `src/main/resources/application.properties`.

| Property                                 | Value / Description                                    |
|------------------------------------------|--------------------------------------------------------|
| `server.port`                            | `38443`                                                |
| `spring.datasource.url`                  | `jdbc:h2:file:./data/yatta_yam_yam_db` (persistent)   |
| `spring.jpa.hibernate.ddl-auto`          | `update` (schema updated automatically on startup)     |
| `spring.h2.console.enabled`              | `false` (H2 console switched off, see below)           |
| `spring.security.user.name`              | `yatta`                                                |
| `spring.security.user.password`          | From environment variable `YATTA_YAM_YAM_PASSWORD`     |
| `yatta.remember-me.key`                  | From `YATTA_YAM_YAM_REMEMBER_ME_KEY`; empty = built-in key (public, see section 5) |
| `spring.servlet.multipart.max-file-size` | `100MB`                                                |
| `spring.thymeleaf.cache`                 | `false`                                                |
| `yatta.menu-import.api-key`              | From `ANTHROPIC_API_KEY`; empty = menu import with the simple text recognition only |
| `yatta.menu-import.model`                | From `YATTA_MENU_IMPORT_MODEL`, default `claude-opus-5-5` |
| `yatta.menu-import.effort`               | `medium` (how much Claude thinks while reading the menu) |
| `yatta.menu-import.fallbacks`            | `true`: retry declined requests server-side on the recommended fallback model |
| `yatta.menu-import.base-url`             | Optional: other address for the Claude API (e.g. a gateway); empty = default |
| `yatta.time-zone`                        | From `YATTA_TIME_ZONE`, default `Europe/Berlin`: time zone of the restaurants for opening hours ("Open now"), see *Opening hours* |

### Environment Variables

| Variable                   | Required | Description                         |
|----------------------------|----------|-------------------------------------|
| `YATTA_YAM_YAM_PASSWORD`   | Yes      | Shared access password for all users (Spring Security) |
| `YATTA_YAM_YAM_REMEMBER_ME_KEY` | No, but recommended | Secret key that signs the remember-me cookies (e.g. `openssl rand -base64 32`). A new key logs everyone out. Without it a built-in, public key is used |
| `ANTHROPIC_API_KEY`        | No       | API key for the menu import with Claude (scanned PDFs, photos, better recognition). Without it only the simple text recognition |
| `YATTA_MENU_IMPORT_MODEL`  | No       | Another Claude model for the menu import (default `claude-opus-5-5`) |
| `YATTA_TIME_ZONE`          | No       | Time zone of the restaurants (default `Europe/Berlin`). "Open now" goes by the time there, whatever the server's own. An unknown name stops the start with a message |

### File Uploads

Uploaded item and contact images are stored under `uploads/` in the working directory and served via `/uploads/{filename}`. Kept menus (PDFs, pictures) are stored under `uploads/menus/` and served via `/uploads/menus/{uuid}.{ext}`.

Songs for the jukebox are stored under `music/` in the working directory – not under `uploads/`, which is reachable without the password – and only served via `/music/{id}/audio` after both login steps (see [Jukebox](#13-jukebox)). The folder is in `.gitignore`.

### H2 Console

The H2 web console is switched off (`spring.h2.console.enabled=false`); after the password, `/h2-console` shows the 404 page. It was not usable when switched on either: Spring Security rejected submitting its login form ("Connect", `POST /h2-console/login.do`) with 403 for lack of a CSRF token, and its frames would then have failed on `X-Frame-Options: DENY`. Making it work would have given everyone with the shared password full SQL access to the production database – and, through H2 features like `CREATE ALIAS`, the ability to run code on the server.

Instead, open the database file with H2's command-line shell. It is in the H2 JAR that Maven downloads to `~/.m2/repository/com/h2database/h2/<version>/` when building; use the app's version (Spring Boot 4.2.0 brings H2 2.5.252). Credentials: user `sa`, empty password. While the app is running, the file is locked ("Database may be already in use"). So:

- **Read only, without stopping the app:** copy the file and open the copy. It shows the state at copy time; changes to the copy do not reach the app.
  ```bash
  cp data/yatta_yam_yam_db.mv.db /tmp/yym_copy.mv.db
  java -cp h2-2.5.252.jar org.h2.tools.Shell -url jdbc:h2:file:/tmp/yym_copy -user sa -password ""
  ```
- **Change data:** stop the app, open the original file from the app's working directory, then start the app again.
  ```bash
  java -cp h2-2.5.252.jar org.h2.tools.Shell -url jdbc:h2:file:./data/yatta_yam_yam_db -user sa -password ""
  ```

The shell then shows an `sql>` prompt (statements end with `;`, e.g. `SELECT COUNT(*) FROM APP_USER;`, exit with `quit`). With `-sql "SELECT COUNT(*) FROM APP_USER"` it runs a single statement and exits.

---

## 10. Local Setup

### Prerequisites

- Java 17+
- Maven 3.6+

### Run

```bash
# Set environment variable
export YATTA_YAM_YAM_PASSWORD=yourPassword

# Start the app
mvn spring-boot:run
```

Application available at: `http://localhost:38443`

### Build as JAR

```bash
mvn package
java -DYATTA_YAM_YAM_PASSWORD=yourPassword -jar target/yatta-yam-yam-1.17.0.jar
```

### Tests

```bash
mvn test
```

Unit tests for weekdays, categories (grouping, adding, moving, deleting, sorting items, import), who may edit menu lists where, restaurants and their lists, copying a list, price and text recognition, the address check of the web import, and `ClaudeMenuReader` against a local stand-in server (no network, no API key). Plus the little moments: saying thanks (who thanks whom, the dashboard card), milestones, the anniversary, "everyone has paid you back", "The usual?" and the Wrapped slides lunch buddy and thank-you.

---

## 11. Project Structure

```
Yatta-Yam-Yam/
├── pom.xml
├── src/test/java/com/nameapp/              # Unit tests (mvn test)
│   ├── config/DatabaseMigrationCallerTest.java # Callers of earlier orders from their contact name, first start only
│   ├── config/SecurityConfigRememberMeTest.java # Remember-me survives restarts
│   ├── config/TimeConfigTest.java          # The restaurants' time zone, default Europe/Berlin
│   ├── controller/ItemListAccessTest.java  # Who may edit menu lists where, the way back
│   ├── controller/WrappedSetupStatusTest.java # /wrapped/setup: where a year stands ("opens in 7 days …")
│   ├── model/ItemOptionsTest.java          # Prices and names with extras and choices
│   ├── model/WeekdaysTest.java
│   ├── model/OpeningHoursTest.java         # Opening hours: entering, storing, showing, "Open now", past midnight
│   ├── model/MenuSectionTest.java
│   ├── model/ItemListRestaurantTest.java   # Which restaurant a list belongs to, orders moved away from it
│   ├── model/RestaurantLocationTest.java   # Which restaurants fit an order's location
│   ├── service/DishGroupTest.java          # Telling broilers and fries by name, "ohne Pommes", other chicken dishes
│   ├── service/ItemCategoryServiceTest.java
│   ├── service/ItemListCopyServiceTest.java # Copying a list: items, options, categories, menu files; the old one stays
│   ├── service/LeaderboardExportTest.java  # Export: CSV (formulas defused), JSON with filters, XLSX parts, file names
│   ├── service/LeaderboardServiceTest.java # Leaderboard: default filter, link round trip, counting rules, ties, end date included, "starts later"
│   ├── service/MenuAttachmentServiceTest.java
│   ├── service/MomentServiceTest.java      # Milestones, anniversary (also 29 February), "everyone has paid you back"
│   ├── service/OrderServiceCallerTest.java  # Caller: kept on "Mark as Ordered", stays on reopen
│   ├── service/OrderServiceOptionsTest.java # Saving selections and comments, phone order, item and price checks
│   ├── service/OrderServiceSuggestionTest.java # Suggest a dish: checks, who may remove it, one into the order
│   ├── service/RestaurantServiceTest.java  # Restaurants, assigning older orders, the restaurants' lists
│   ├── service/SongAlbumServiceTest.java
│   ├── service/SongServiceTest.java
│   ├── service/ThanksServiceTest.java      # Say thanks: who thanks whom, once per order, the dashboard card
│   ├── service/UsualDishServiceTest.java   # "The usual?": most common dish, options, comment, today's menu, copied lists
│   ├── service/WrappedBuddyTest.java       # Wrapped: lunch buddy, shared dish, who advanced the money, thanks received
│   ├── service/WrappedHallOfFameTest.java  # Wrapped: hall of fame overall and per location, ties, empty awards
│   ├── service/WrappedSeasonServiceTest.java # Wrapped days: save, check, reset; the day in Europe/Berlin
│   ├── service/WrappedSeasonTest.java      # When Wrapped opens and the hint shows, default and moved
│   ├── service/WrappedVariantTest.java     # Wrapped: top dishes with the variant picked most
│   └── service/menuimport/                 # Prices, text parser, address check, Claude request, categories in the import
└── src/main/
    ├── java/com/nameapp/
    │   ├── YattaYamYamApplication.java       # Spring Boot entry point
    │   ├── config/
    │   │   ├── DatabaseMigration.java        # Database migration logic
    │   │   ├── OpenDebtInterceptor.java      # The user's open amounts for the navbar badge
    │   │   ├── SecurityConfig.java           # Spring Security configuration
    │   │   ├── TimeConfig.java               # Clock in the restaurants' time zone (yatta.time-zone) for "Open now"
    │   │   ├── WebConfig.java                # Web configuration (e.g. static resources)
    │   │   ├── WrappedHintAdvice.java        # wrappedYear during the Wrapped season (usually 15 Dec–31 Jan) for the hint
    │   │   └── WrappedPreview.java           # Wrapped preview for testing (?preview=on, per session)
    │   ├── controller/
    │   │   ├── ChatController.java           # Chat of the Symbolics command line (JSON)
    │   │   ├── ContactController.java        # Contact book: list, create, edit, delete
    │   │   ├── ItemCategoryController.java   # Categories of a list: add, change, move, delete, sort items
    │   │   ├── ItemListAccess.java           # Who may change a menu list (order page: creator, hidden page: everyone) and the way back
    │   │   ├── ItemListController.java       # Hidden pages /orders/itemlists: overview by restaurant, visibility, restaurant, copy, edit one list
    │   │   ├── LeaderboardController.java    # Hidden page /leaderboard: leaderboard with filters, export (XLSX, CSV, JSON)
    │   │   ├── LoginController.java          # Cookie login, user flow, /users, /version, /themes, /links
    │   │   ├── MenuAttachmentController.java # Restaurant menu: upload files, links, remove
    │   │   ├── MenuImportController.java     # Menu import: upload/URL, review, add
    │   │   ├── MusicController.java          # Jukebox: hidden page /music, albums, song files, playlist, play count
    │   │   ├── OrderController.java          # Orders, selections, payments, item management
    │   │   ├── RestaurantController.java     # Restaurants: list, create, edit, delete; hidden page /restaurants/assign
    │   │   └── WrappedController.java        # Year-end review /wrapped, days per year /wrapped/setup
    │   ├── model/
    │   │   ├── AppUser.java                  # User entity
    │   │   ├── ChatMessage.java              # A message in the #lunch chat
    │   │   ├── Contact.java                  # Contact (name, location, address, phone numbers, image)
    │   │   ├── FoodOrder.java                # Order entity (incl. status and location enums)
    │   │   ├── Item.java                     # Single menu item
    │   │   ├── ItemCategory.java             # Category of a list ("Lunch menu") with note and position
    │   │   ├── ItemList.java                 # Menu list (collection of items) of a restaurant
    │   │   ├── ItemOption.java               # Extra (with a base price) or choice (without one) of an item
    │   │   ├── MenuAttachment.java           # Kept restaurant menu: PDF, picture or link
    │   │   ├── MenuSection.java              # Items grouped by category (display, not an entity)
    │   │   ├── OpeningHours.java             # A restaurant's opening hours: store, read, "Tue–Fri", "Open now"
    │   │   ├── OrderNote.java                # A user's note on an order (private or public)
    │   │   ├── OrderThanks.java              # "Say thanks": who thanked for an order
    │   │   ├── PaymentEvent.java             # Change of a payment status (for "Last transactions")
    │   │   ├── Restaurant.java               # Restaurant (name, location, contact book entry, opening hours)
    │   │   ├── SelectionItem.java            # Links UserOrderSelection to Item + picked options + comment + quantity
    │   │   ├── Song.java                     # Song for the jukebox (title, date, play count, album)
    │   │   ├── SongAlbum.java                # Album on /music that groups songs
    │   │   ├── UserOrderSelection.java       # User's selection for an order
    │   │   ├── Weekdays.java                 # An item's weekdays: store, read, "Mon–Fri"
    │   │   └── WrappedSeason.java            # A year's Wrapped days other than usual (/wrapped/setup)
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
    │       ├── AppUserService.java           # Create/rename users, statistics
    │       ├── ChatService.java              # Chat: messages, limits, cleanup, who is online
    │       ├── ContactService.java           # Save contacts (incl. image upload), delete
    │       ├── DishGroup.java                # Dish groups "broiler" and "fries": recognises dishes by name and options
    │       ├── ItemCategoryService.java      # Categories: add, rename, order, delete, sort items
    │       ├── ItemListCopyService.java      # Copy a list (e.g. for new prices), the old one stays
    │       ├── LeaderboardExport.java        # Leaderboard as CSV, JSON and XLSX (no library), file names
    │       ├── LeaderboardService.java       # Leaderboard: filters (from and to the URL), count, rank (read-only)
    │       ├── MenuAttachmentService.java    # Check and store menu files, links, duplicates, copy them to another list
    │       ├── MomentService.java            # Milestones, anniversary, "everyone has paid you back"
    │       ├── OrderNoteService.java         # Notes: save, delete, visibility
    │       ├── OrderService.java             # Order logic, cost calculation, payments
    │       ├── PaymentCalculatorService.java # Data for the payment calculator (read-only)
    │       ├── Ranking.java                  # Places with ties (1, 1, 3) for the leaderboard and Wrapped
    │       ├── RestaurantService.java        # Restaurants: save with contact, duplicates, assign older orders, their item lists
    │       ├── SongAlbumService.java         # Albums: create, rename, delete, songs grouped by album
    │       ├── SongService.java              # Songs: check and store files, move into albums, playlist of a link, play count
    │       ├── ThanksService.java            # Say thanks: who thanks whom, the dashboard card, counts
    │       ├── TransactionService.java       # Data for "Last transactions" (read-only)
    │       ├── UsualDishService.java         # "The usual?": the usual dish for an open order
    │       ├── WrappedSeasons.java           # When a year's Wrapped opens and the hint shows (the rules)
    │       ├── WrappedSeasonService.java     # Read and store the Wrapped days, today in Europe/Berlin
    │       ├── WrappedService.java           # Figures for the year-end review, hall of fame
    │       └── menuimport/                   # Menu import
    │           ├── MenuImportService.java    # Flow: source → Claude or text parser → review form → items
    │           ├── MenuSourceLoader.java     # Upload/web page → PDF, photo (scaled down) or page text
    │           ├── WebPageFetcher.java       # Loads web pages, public addresses only
    │           ├── ClaudeMenuReader.java     # Reads the menu with Claude (structured output, streaming)
    │           ├── MenuTextParser.java       # Simple recognition without AI (price lines, weekdays)
    │           ├── MenuPrices.java           # Reads prices: "8,50 €", "9,-", "1.234,50"
    │           ├── ScannedMenu.java          # Recognised menu (also the JSON schema for Claude)
    │           ├── MenuImportForm.java       # Review form (rows with ticks)
    │           ├── MenuSource.java           # The source that was read
    │           └── MenuImportException.java  # Error with a message for the user
    └── resources/
        ├── application.properties
        ├── static/
        │   ├── css/
        │   │   ├── christmas.css             # Christmas look (inert outside the season)
        │   │   ├── dashboard.css
        │   │   ├── easter.css                # Easter look (inert outside the season)
        │   │   ├── garlic.css                # Garlic look (inert outside its two days)
        │   │   ├── gta.css                   # GTA VI homage (link-only, no season)
        │   │   ├── halloween.css             # Halloween look (inert outside the season)
        │   │   ├── jukebox.css               # Jukebox at the bottom right (?music=…)
        │   │   ├── kaching.css               # Ka-ching! show on confirming a payment (order page only)
        │   │   ├── leaderboard.css           # Leaderboard: filters, podium, bars, table
        │   │   ├── mario.css                 # Super Mario homage (MAR10 Day, 10 March)
        │   │   ├── moments.css               # Little moments: thanks button, cards, "The usual?", celebration dialog, confetti
        │   │   ├── money.css                 # Money look (link-only; also switched on by the pay dialogs)
        │   │   ├── muertos.css               # Día de los Muertos look (inert outside the season)
        │   │   ├── pasta.css                 # Pasta look (link-only, no season)
        │   │   ├── pelmeni.css               # Pelmeni look (link-only, no season)
        │   │   ├── pokemon.css               # Pokémon homage (link-only, no season)
        │   │   ├── pizza.css                 # Pizza look (inert outside Pizza week)
        │   │   ├── style.css                 # Base styles + colour tokens (--yy-*) for light/dark
        │   │   ├── symbolics.css             # Easter egg: Symbolics mode (inert unless enabled)
        │   │   ├── triplex.css               # Triple-X look (link-only, no season)
        │   │   ├── visitors.css              # Visitors: stage and animations
        │   │   └── wrapped.css               # Slides of the year-end review
        │   ├── images/
        │   │   ├── favicon.svg
        │   │   └── logo.png
        │   └── js/
        │       ├── christmas.js              # Christmas visitors: Santa and the reindeer
        │       ├── easter.js                 # Easter visitors: the Easter bunny and a chick
        │       ├── file-size.js              # checkFileSize(): warns about images that are too large before uploading
        │       ├── garlic.js                 # Garlic visitors: garlic bulb, bat, vampire
        │       ├── gta.js                    # GTA visitors: car chase, helicopter, speedboat, flamingo, bag of cash
        │       ├── halloween.js              # Halloween visitors: witch, skeleton, ghost, spider, cat
        │       ├── item-options.js           # Options in the item form: add/remove rows, hints, checks
        │       ├── jukebox.js                # Jukebox: playlist from ?music=…, kept for the tab, play count
        │       ├── kaching.js                # Ka-ching! on confirming a payment: coin burst, coin heap for cash, PAID stamp
        │       ├── leaderboard.js            # Leaderboard: canonical address, copy link, search in restaurants and dishes
        │       ├── mario.js                  # Mario visitors: pixel chef, broccoli, bird with pizza, brick block
        │       ├── moments.js                # Little moments: celebrations one after another, closable cards, confetti and hearts
        │       ├── money.js                  # Money visitors: winged banknotes, piggy bank, rolling coin, coin on a line, empty wallet
        │       ├── muertos.js                # Día de los Muertos visitors: monarchs, Catrina, guitar skeleton
        │       ├── music-links.js            # /music: link generator, tick an album, move ticked songs, one song at a time
        │       ├── opening-hours.js          # Opening hours in the restaurant form: time ranges per day, "Same as Mon", checks
        │       ├── pasta.js                  # Pasta visitors: farfalle, meatball, pasta parade
        │       ├── payment-calculator.js     # Payment calculator on the dashboard: filters, unticking, totals, sharing
        │       ├── pelmeni.js                # Pelmeni visitors: spoon surfer, dumpling parade, fork
        │       ├── pokemon.js                # Pokémon visitors: made-up pixel lunch monsters, roast chicken, cartridge
        │       ├── pizza.js                  # Pizza visitors: flying pizza, pizza slice, pizzaiolo
        │       ├── restaurant-select.js      # Restaurant choice in the order form: only the location's, "New restaurant…", duplicate hint, hours on the order date
        │       ├── symbolics.js              # Symbolics mode: a working command line with Tab completion
        │       ├── symbolics-apps.js         # Programs of the command line: GREP, TOP, PS, NEOFETCH, VIM, SL, ...
        │       ├── symbolics-chat.js         # The #lunch chat (CHAT, WALL, WHO) and the kitchen bot (TALK)
        │       ├── symbolics-towel.js        # TELNET and the film "Broiler Bros" (a homage to towel.blinkenlights.nl)
        │       ├── theme-info.js             # (i) button in the menu bar with notes on the current look
        │       ├── theme.js                  # Light/dark from the OS setting, seasonal looks, Symbolics easter egg
        │       ├── triplex.js                # Triple-X visitors: stunt rider, muscle car, jerry can of diesel, ice cube, clapperboard, burger
        │       ├── visitors.js               # Visitors: schedule, motions, call words
        │       ├── wrapped-hint.js           # Wrapped season (usually 15 Dec–31 Jan): hint for the year-end review at the bottom right
        │       └── wrapped.js                # Story navigation of the year-end review
        └── templates/                        # Thymeleaf HTML templates
            ├── index.html                    # Name input
            ├── confirm.html                  # Confirm existing user
            ├── confirm-new.html              # Confirm new account
            ├── welcome.html                  # Welcome screen after login (with list of open payments)
            ├── login.html                    # Spring Security login
            ├── error.html                    # Error page (404, 500, …) instead of the Whitelabel page
            ├── dashboard.html                # Open orders overview
            ├── archive.html                  # Archive
            ├── order-create.html             # Create new order
            ├── order-detail.html             # Order detail & item selection
            ├── order-edit.html               # Edit order
            ├── order-close.html              # Close order
            ├── item-edit.html                # Edit item (incl. description, weekdays, options, signature for new prices)
            ├── menu-import.html              # Menu import: choose source, review result
            ├── contacts.html                 # Contact book (list with location filter)
            ├── contact-edit.html             # Create / edit contact
            ├── restaurants.html              # Restaurants (list with location filter)
            ├── restaurant-edit.html          # Create / edit restaurant (with contact book entry and opening hours)
            ├── restaurant-assign.html        # Hidden page: give older orders their restaurant
            ├── itemlists.html                # Hidden page: all menu lists by restaurant with their use + visibility toggle, assign a restaurant
            ├── itemlist-edit.html            # Hidden page: edit one menu list without an order
            ├── links.html                    # Hidden page: overview of all hidden pages and features
            ├── music.html                    # Hidden page: songs for the jukebox by album and the link generator
            ├── last-transactions.html        # Hidden page: latest markings as paid and take-backs
            ├── leaderboard.html              # Hidden page: leaderboard with podium, bars, table and export
            ├── themes.html                   # Hidden page: all looks with preview links
            ├── users.html                    # User statistics
            ├── version.html                  # Version info
            ├── wrapped.html                  # Year-end review "Wrapped" (story slides of one year)
            ├── wrapped-setup.html            # Wrapped: when it opens per year (hidden page)
            ├── wrapped-years.html            # Wrapped: overview of all years
            └── fragments/
                ├── item-options.html         # Edit an item's options (name + price per row)
                ├── list-editor.html          # "Add Item", categories panel, restaurant menu: order page and list page
                ├── open-debt-badge.html      # Red badge with the open amount next to the name
                ├── payment-calculator.html   # "Payment calculator" dialog on the dashboard
                ├── payment-method.html       # Badge for a payment method (PayPal, Wero, Cash)
                ├── restaurant-select.html    # Restaurant choice (grouped by location, "New restaurant…")
                ├── theme.html                # <head> include: theme scripts and styles, the jukebox, during the Wrapped season the Wrapped hint
                └── weekdays.html             # Mon–Sun weekday buttons for items, "Tue only" badge
```

---

## 12. Colour Scheme (Dark Mode)

The app follows the light/dark setting of the operating system; there is no toggle of its own.

- `static/js/theme.js` is loaded in the `<head>` of every page through the fragment `fragments/theme.html`. Before the first paint it sets `data-bs-theme="light"` or `"dark"` on `<html>` from `prefers-color-scheme`, and it updates the attribute live when the OS setting changes (e.g. automatic dark mode in the evening).
- Bootstrap 5.3 switches its own components with this attribute. Everything the app paints itself (`style.css`, `dashboard.css`, the inline styles of `welcome.html`) uses the `--yy-*` CSS variables defined at the top of `style.css`, with one set of values for light and one for dark.
- The logo (`logo.png`, black line art on an opaque white background) carries the class `app-logo` and is inverted in dark mode.

**Rules for new pages and styles:**
- Include `<th:block th:replace="~{fragments/theme :: head}"></th:block>` as the last element of `<head>`.
- No hard-coded colours: use the `--yy-*` tokens or Bootstrap variables (`--bs-body-bg`, `--bs-border-color`, `--bs-secondary-color`, …).
- Avoid `bg-light` and `text-bg-light`, which stay light in dark mode; use `bg-body-tertiary` and `text-body-emphasis`. Centred single-card pages use `<body class="page-muted">`.
- Exception: the slides of `/wrapped` (`wrapped.css`, variables `--wr-*`) deliberately keep their own vivid colours in light and dark mode (white text on a saturated gradient); only the page around them follows the theme.

### Seasonal looks: holidays and food days

At seven times of the year the app dresses up by itself. `theme.js` checks the browser's local date on every page load and sets `data-yy-theme` on `<html>` (`pizza`, `mario`, `easter`, `garlic`, `halloween`, `muertos`, `christmas`); no server code, no configuration. Every look still follows the OS light/dark setting and has its own light and dark palette.

**Pizza** – the week around Pizza Day (9 February): from 6 up to and including 12 February. Tomato-red menu bar with a red-and-white striped pizzeria awning, basil-green buttons, every avatar turned into a pizza (the initial on the mozzarella), toppings (pepperoni, basil, olives, mushrooms, tomatoes) drifting down behind the content, a red-and-white checked tablecloth with pizza, olive oil, basil and shakers along the bottom edge (44 px of room at the bottom), a 🍕 next to the app name; palettes "trattoria" / "wood-fire night". Styles: `static/css/pizza.css`.

**Super Mario homage** ("Lunch World 1-1") – only on MAR10 Day (10 March, which written the short way reads "MAR10"), from 0:00 to 23:59. A nod to the 8-bit jump-and-run days, as our own pixel art – no characters, enemies, items, logos, music or level graphics from the games (no plumber, mushrooms, turtles, "?" blocks or pipes). A brick-wall menu bar with spinning coins hanging under it, red buttons, every avatar turned into a big pixel coin with the initial, coins and brick debris drifting down, ground blocks with bushes and coins along the bottom edge (48 px of room at the bottom), a 🕹️ next to the app name. Light mode is the overworld (brown bricks, pale sky), dark mode goes underground (blue bricks). The (i) modal carries a homage from a kid of the 8-bit console days; the note in Symbolics mode calls the occasion "MAR10 Day" (`occasion` in `theme-info.js`). When 10 March falls into the Easter weeks (only with Easter Sunday on 22 or 23 March, last in 2008), Mario wins on that day. Styles: `static/css/mario.css`.

**Easter** – from the Monday two weeks before Easter Sunday (the Monday before Palm Sunday), 0:00, up to and including Easter Monday (off again from the Tuesday after, 0:00). Easter Sunday is computed with the Gregorian computus (anonymous Gregorian algorithm); in 2027 the look runs from 15 to 29 March. Sky-blue menu bar with a string of painted Easter eggs that swing gently, pink buttons and avatars, bunny ears on every avatar, blossom petals drifting down behind the content, a meadow with hidden eggs and flowers along the bottom edge (every page gets 40 px of room at the bottom for it), a 🐣 next to the app name; palettes "spring morning" / "spring night". Styles: `static/css/easter.css`.

**Garlic** – only on Garlic Day (19 April) and Garlic Lovers Day (6 October), each from 0:00 to 23:59. Olive-green menu bar with a swinging garlic braid, garlic-purple buttons, every avatar turned into a garlic bulb (the initial in the middle), garlic cloves drifting down behind the content, a garlic patch with a whiff rising from it along the bottom edge (46 px of room at the bottom), a 🧄 next to the app name; palettes "kitchen" / "garden night". Styles: `static/css/garlic.css`. When 19 April falls into the Easter weeks (e.g. 2025, or Good Friday 2030), garlic wins on that one day.

**Halloween** – from 18 October, 0:00, up to and including 31 October (off again from 1 November, 0:00). Night-purple menu bar with a string of flickering pumpkin lanterns, orange buttons, every avatar turned into a skull (eye sockets above the initial, teeth below it – the initial stays readable), autumn leaves drifting down behind the content, a graveyard with tombstones, a fence and pumpkins along the bottom edge (every page gets 44 px of room at the bottom for it), a 🎃 next to the app name; palettes "misty dusk" / "haunted night". Styles: `static/css/halloween.css`.

**Día de los Muertos** (the Mexican Day of the Dead) – in the first week of November (1 to 7 November), right after Halloween (off again from 8 November, 0:00). Rosa-mexicano-to-purple menu bar with a fluttering string of papel picado (cut-paper flags with flowers, diamonds and skulls), pink buttons, every avatar turned into a sugar skull (calavera: flower-ringed eyes, a marigold on the forehead, a stitched smile – the initial stays readable in the middle), cempasúchil (marigold) petals drifting down behind the content, an ofrenda with flickering candles, marigolds and little sugar skulls along the bottom edge (every page gets 50 px of room at the bottom for it), a 🌼 next to the app name; palettes "warm day" / "candle night". Styles: `static/css/muertos.css`.

**Christmas** – from the Monday after Totensonntag, 0:00, up to and including 26 December (off again from 27 December, 0:00). Totensonntag (the Sunday of the Dead) is the last Sunday before the first Sunday of Advent, so always between 20 and 26 November (2026: starts on 23 November). Fir-green menu bar with twinkling fairy lights (along the top edge on pages without a menu bar), red buttons and avatars, Santa hats on every avatar, gently falling snow behind the content, a 🎄 next to the app name; palettes "snowy day" / "winter night". Styles: `static/css/christmas.css`.

**Link-only** – looks without a season, to be shared on purpose on particular days (list `LINK_ONLY` in `theme.js`). Like every preview they last in this browser tab until it is closed, and the date never switches them on. Their (i) modal only shows title, announcement and tip (`when: null`, `previewNote: false` in `theme-info.js`).

**Pelmeni** ("Triple-T (Teig-Taschen-Tag)", `?theme=pelmeni`): Gzhel-blue menu bar with a white lace border, beetroot buttons, every avatar turned into a blue-and-white plate of pelmeni (the initial on a dollop of smetana), pelmeni, dill and peppercorns drifting down behind the content, a pastry board with flour, dough circles, a rolling pin and a bowl of pelmeni along the bottom edge (46 px of room at the bottom), a 🥟 next to the app name; palettes "flour-dusted kitchen" / "Siberian night". Styles: `static/css/pelmeni.css`.

**Pasta** ("Pasta Day", `?theme=pasta`): Amalfi-teal menu bar with tagliatelle drying on a wooden pole, tomato-red buttons, every avatar turned into a plate of spaghetti (the initial on a burrata), farfalle, penne, fusilli, shells, basil and parmesan drifting down, a blue-and-white striped tablecloth with a pot of spaghetti, a colander, a jar of penne, parmesan and a plate along the bottom edge (46 px of room at the bottom), a 🍝 next to the app name; palettes "lemon kitchen" / "trattoria night". Styles: `static/css/pasta.css`.

**GTA VI homage** ("Food Order in Vice City", `?theme=gta`): our own drawings in a Miami neon style, nothing from the game (no Rockstar logos, characters, fonts or artwork). Night-purple-to-neon-pink menu bar with flickering neon tubes along its lower edge, pink buttons, every avatar turned into a striped synthwave sun (the initial on it), dollar bills and palm fronds drifting down, an ocean drive skyline with art-deco hotels, palms and the sea along the bottom edge (52 px of room at the bottom, with a neon rim at night), a 🌴 next to the app name; palettes "sunset" / "neon night". The (i) modal carries a homage from a fan who has been waiting since GTA V (2013). Styles: `static/css/gta.css`.

**Pokémon homage** ("A Wild Lunch Appeared!", `?theme=pokemon`): a nod to the 151 and the Red, Blue and Yellow editions on the Game Boy, as our own pixel art – no Pokémon, no Poké Ball, no logos, sprites, music or slogans from the games. The four greens of the old handheld screen (pixels rendered sharp), a dark green menu bar with red, blue and yellow cartridges hanging from a link cable, buttons in the colour of the A/B buttons, every avatar turned into a little green handheld screen with the initial, pixel hearts, stars, notes and leaves drifting down, pixel tall grass with flowers in the three edition colours along the bottom edge (40 px of room at the bottom), a 🎮 next to the app name; palettes "school bus window" / "under the blanket with a torch". The (i) modal carries a homage from a nineties kid. Styles: `static/css/pokemon.css`.

**Triple-X** ("Triple-X: Extreme Lunch", `?theme=triplex`): a nod to the xXx action films, as our own drawings – nothing from the films (no logo, no stills, no likenesses); the stars only show up as allusions: Vin Diesel as a jerry can of diesel and in "family", Ice Cube as ice cubes everywhere, with a boombox and "today was a good day". A giant XXX (three stencilled X with an ice-blue shadow, nearly as wide as the screen) pulses behind everything like a bass beat: a strong beat, a softer one, then a rest, every 1.8 seconds; only its size and opacity change, and it sits even behind the drift. Gunmetal menu bar running into blaze orange with caution tape ("XXX / EXTREME LUNCH / NO SAFETY NET") along its lower edge, orange buttons, ice-blue links and focus rings, every avatar turned into a gunmetal badge with a stencilled orange X (the initial in white on it), ice cubes, drops of diesel and stencilled X drifting down behind the content, a stunt yard along the bottom edge with a ramp, a stack of tyres, a drum of diesel, a fire barrel, a cooler marked "ICE", a boombox and a concrete barrier tagged "XXX" (52 px of room at the bottom, with an orange rim at night), sunglasses 🕶️ next to the app name; palettes "stunt day" / "night mission". The (i) modal carries a homage full of allusions to both ("straight outta Compton", "a quarter mile at a time", "a full can of diesel", "keep it ice cold", "check your order before you wreck your order", "It's family."). Styles: `static/css/triplex.css`.

**Money** ("Payday", `?theme=money`): money-green menu bar with a fine banknote guilloche, a gold rim and gold coins hanging from a chain, green buttons, every avatar turned into a gold coin (the initial embossed on it), euro coins and banknotes drifting down, stacks of coins, bundles of notes and gold bars along the bottom edge (52 px of room at the bottom), a 💰 next to the app name; the "you still owe" badge in the menu bar turns gold and pulses, dialogs get a gold frame; palettes "fresh banknotes" / "bank vault at night". Besides the link it switches itself on, as a joke, when someone opens the PayPal or Wero dialog on an order, and confirming the payment ends it again (see "Ka-ching! when paying" in section 8); its card on `/themes` says so (`linkWhen` in `theme-info.js`). Styles: `static/css/money.css`.

**Overview `/themes`:** a hidden page (not linked anywhere, login required) lists every look as a card: seasonal looks in the order they come next, with their rule, the current or next window (computed from `theme.js`), the number of visitors and the call word; then the link-only looks, Symbolics and the standard look. Each card has a button that opens the dashboard with `?theme=…` in a new tab, and the link to copy. The cards are built in the browser from `window.yyTheme` (`theme.js`), `window.yyThemeInfo` (`theme-info.js`) and `yyVisitors.castOf()` (`visitors.js`), so a new look shows up there by itself.

- **Preview via link:** append `?theme=pizza`, `?theme=mario`, `?theme=easter`, `?theme=garlic`, `?theme=halloween`, `?theme=muertos` or `?theme=christmas` (and the link-only `?theme=pelmeni`, `?theme=pasta`, `?theme=gta`, `?theme=pokemon`, `?theme=triplex`, `?theme=money`) to any page URL (e.g. `/orders/dashboard?theme=pizza`, or `&theme=pizza`). The parameter survives both login steps and is then removed from the address bar. The preview only applies to this browser tab until it is closed (`sessionStorage`, `yy-theme-preview` = the look's name), so a forgotten preview does not linger past the occasion. `?theme=default` ends it earlier.
- **Info button:** while a special look is on (the Symbolics mode included), an (i) button sits at the start of the right-hand group in the menu bar. It opens a Bootstrap modal with the occasion in a few sentences, when the look is shown, a hint at the visitors with their call word and – for a preview – how it ends. `static/js/theme-info.js` adds the button to every page with a menu bar (form pages whose bar only shows the app name get a group of their own on the right) and shows, hides or updates it as soon as `data-yy-theme` changes. The texts live in `INFO` in the same file; pages without a menu bar (login, name entry, welcome page, release notes) have no button.
- **Note in Symbolics mode:** Symbolics hides the seasonal looks. So that its users notice them anyway, an "Incoming message" window appears at the bottom right of every page (above the command line) while Symbolics is on and the date calls for a seasonal look – naming the occasion, with a "Switch to the standard look" button. It switches Symbolics off in place (no reload, form input is kept; without JavaScript the link goes to `?theme=default`), and the seasonal look shows; typing `symbolics` brings the mode back. "Not now" (×) hides the note for the rest of that occasion (`localStorage`, `yy-season-hint-dismissed` = e.g. `christmas:2026`, with the month for garlic, which comes twice a year); the next occasion brings it back. The Symbolics info modal offers the same way back. Built in `theme-info.js` (using `window.yyTheme` from `theme.js`), styled in `symbolics.css`.
- **Precedence:** preview in this tab › Symbolics mode switched on › the day's look (single food days before multi-week holidays) › normal look. Anyone using Symbolics keeps it during the season; switching it off (typing `symbolics` or `?theme=default`) returns to the day's look. There is no switch to opt out of a look.
- With "reduce motion" enabled in the OS (`prefers-reduced-motion`) nothing falls or drifts, garlands, candles and lights stay still and no visitors come.
- Every rule is scoped to the look's `html[data-yy-theme="…"]`, so the files have no effect otherwise. All images (hats, ears, masks, garlands, falling things, bottom edges) are inline SVGs in CSS variables (no extra requests). Falling things sit behind every card with `z-index: -1`; none of it catches clicks.

### Visitors

During a look a visitor crosses the screen every 1–5 minutes (at random), never the same one twice in a row. The appearance in the "Flies" column comes twice as often as the others (for garlic: the dancing garlic bulb; for GTA: the car chase; for Mario: the jumping chef).

| Look (script) | Flies through the upper half | Along the bottom edge | Lets itself down from the top | Peeks in from an edge and waves | Call word |
|---|---|---|---|---|---|
| Pizza (`pizza.js`) | a pizza spinning like a frisbee | a pizza slice dances; a pizzaiolo tosses dough | a pizza slice on a string of cheese | a pizza slice | `pizza` |
| Super Mario homage (`mario.js`) | a bird with a slice of pizza in its beak | a jumping pixel chef with two coins (twice as often); a grumpy broccoli | a brick block on a chain, a coin bouncing out of it | the pixel chef | `mario` |
| Easter (`easter.js`) | the Easter bunny in an egg-shaped balloon | the Easter bunny hops with a basket; a chick dances | – | the Easter bunny or a chick in its egg | `hoppel` |
| Garlic (`garlic.js`) | a bat in a hurry | a garlic bulb dances | a garlic charm on a string | a vampire ("Ugh, garlic!") or a garlic bulb | `knoblauch` |
| Halloween (`halloween.js`) | a witch on her broomstick with a black cat | a skeleton with a bow tie dances; a ghost floats | a spider | a black cat or a ghost ("Boo!") | `spuk` |
| Día de los Muertos (`muertos.js`) | a swarm of monarch butterflies | a Catrina dances; a skeleton with a marigold crown plays the guitar | – | a skeleton in an embroidered shirt, or the Catrina | `calavera` |
| Christmas (`christmas.js`) | Santa in his sleigh with two reindeer | Santa or a reindeer dances | – | Santa or a reindeer | `hohoho` |
| Pelmeni, link-only (`pelmeni.js`) | a pelmen surfing on a wooden spoon | a parade of gyoza, ravioli and pelmen; a pelmen with dill hair dances | a fork with a speared pelmen | a pelmen with a dollop of smetana | `pelmeni` |
| GTA VI homage, link-only (`gta.js`) | a helicopter with a searchlight | a car chase, sports car and police car (twice as often); a speedboat | a bag of cash on a rope | a flamingo in sunglasses | `vicecity` |
| Pokémon homage, link-only (`pokemon.js`) | a donut with wings | a wild BURGLIN with its textbox "A wild BURGLIN appeared!"; a dancing taco; a hopping, steaming roast chicken ("A wild BROILER appeared!", golden brown as a Super Game Boy would have coloured it) | a cartridge (red, blue or yellow) on a link cable | a rice ball | `pokemon` |
| Triple-X, link-only (`triplex.js`) | a stunt rider in a fur-collared coat on a motorbike, a flame from the exhaust, a backflip now and then | a black muscle car with flames; a dancing jerry can of diesel in sunglasses, with the X pressed into its side ("No colleagues. Only family."); a hopping ice cube in sunglasses and a gold chain ("Today was a good day.") | a triple burger on a winch hook | a clapperboard "LUNCH, TAKE XXX" that claps | `xxx` |
| Money, link-only (`money.js`) | a flock of banknotes with wings (twice as often) | a piggy bank trots by, a coin bobbing over its slot; a big coin rolls by | a coin taped to a fishing line, jerked back up | an empty wallet with a moth and a receipt saying "€0.00" | `kaching` |
| Pasta, link-only (`pasta.js`) | a swarm of farfalle | a meatball with spaghetti hair dances; a parade of penne, fusilli and a shell | a meatball on a strand of spaghetti | a meatball | `pasta` |

- Schedule, motions and call words are handled by `static/js/visitors.js`; the looks' scripts (`static/js/*.js` from the table) only draw the figures and register them with `yyVisitors.add(...)` (all load with `defer`, `visitors.js` first).
- The call word is typed outside a form field; it calls a visitor at once, but only during the matching look.
- The next due time is kept in `sessionStorage` (`yy-visitor-next`), so the rhythm carries on across page loads instead of restarting on every click; if it is already due when a page loads, the visit comes 3 seconds later. If it falls due while the tab is in the background, it comes 3 seconds after the tab is visible again. On the first page of a preview (`?theme=…`) the first visitor appears after 3 seconds, and so it does when a look switches on in place, without a page load (the Money look when a pay dialog opens, a seasonal look when Symbolics is switched off).
- The figures are inline SVGs, ignore clicks (`pointer-events: none`) and are removed afterwards. They move with the Web Animations API; arms, legs, ears and wings with CSS (`.yy-v-*` in `static/css/visitors.css`); the thread of a dropping visitor is `.yy-visitor-drop::before` (colour and width per visitor).

### Easter egg: Symbolics mode

A hidden third look styled after symbolics.com, the first .com domain ever registered: a neon retro terminal with scanlines on black, glowing cyan headings and frames, green monospace text, magenta and yellow accents, window title bars with three dots, and a command line at the bottom (`C:\YATTA-YAM-YAM\ORDERS\DASHBOARD>`) that shows the command a click on the item under the mouse would run – and that actually takes commands.

- **Effects like on symbolics.com:** the main buttons (`.btn-primary`, except the small `.btn-sm` ones inside rows) blink through magenta, cyan, yellow and green and hold still while pointed at; the glow of the windows (cards, order cards, summaries, dialogs) grows stronger and weaker, neighbouring cards out of step; the menu bar and the command line pulse, a warning card in yellow; the debt badge in the menu bar blinks magenta/yellow; big headings and the app name flicker now and then like a neon sign; other buttons flicker on when pointed at. Colours change at most twice a second, and the glow sits on a `::after` layer whose opacity animates (no repainting of the page). With `prefers-reduced-motion` all of it holds still.
- **Command line** (`static/js/symbolics.js`, replacing the display-only line from `theme.js`): click the line or press `/` outside a form field (not while a dialog is open), type a command, press Enter. If the line had the focus when a page was left (a command, a form sent with `RUN`, the browser's back button), it has it again on the next page (`sessionStorage`, `yy-terminal-focus`), so you can keep working with the keyboard. PgUp/PgDn scroll the page without leaving the line (with Shift the output window).
  - `OPEN "<link>"`, `RUN "<button>"`, `SELECT "<option>"` (checkbox/radio), `EDIT "<field>"` (jumps into the field) – the names are exactly what the line shows on hover (`aria-label`, `title`, the field's label or the caption before it, placeholder, text; cut with "…" after 40 characters). Case doesn't matter, quotes are optional. Only visible, enabled elements outside `aria-hidden` count.
  - **Tab** completes the first word (commands) or the name; without a command the whole input is looked up among all names (`pizza` + Tab → `OPEN "OPEN 27 Nov 2026 Pizza Palace Created b…"`). A single match is written out, several are listed above the line and completed as far as they agree; pressing Tab again cycles through them (Shift+Tab backwards), and so do ↑/↓ while the list shows; Enter runs the entry picked (a picked command that still needs a name just stays in the line). Clicking an entry puts it into the line. On an empty line Tab moves to the next element as usual.
  - **Enter** runs an exact match, or the only name that starts with the input or has a word starting with it. Otherwise a message says so: `LINK NOT FOUND: "CLOSED 99"` (with "did you mean" suggestions if a name contains the input), or, for several matches, the list to pick from. A bare name without a command only runs on an exact match.
  - More commands: `OPEN #12` or just `#12` (opens order 12 after a background request has checked that it exists), `DIR [OPEN|RUN|SELECT|EDIT|<name>]` (a DOS-style listing), `LS -LA` (the same the Unix way: links as symlinks with their target, buttons as executables, fields as files), `CD "<link>"`, `CD ..`/`BACK`, `FORWARD`, `HOME`, `CLS`, `WHOAMI`, `DATE`, `ECHO`, `EXIT` (switches Symbolics off via `window.yyTheme.useStandard()`). Anything else: `BAD COMMAND OR FILE NAME`; an error in a command's code: `SEGMENTATION FAULT (CORE DUMPED)`.
  - **Help:** `HELP`, `--help`, `-h` and `/?` list the commands; `<command> --help` shows the short help (usage, purpose, other names), `MAN <command>` the manual page in the classic layout – also for commands `HELP` doesn't list. The commands live in a registry (`define()` with usage, purpose, manual text, a row for `HELP`, argument completion, `hidden` for the surprises); Tab completes every command that isn't hidden, your aliases and, for `MAN`, `THEME` and `DIR`, the argument as well.
  - **Shell comforts:** `|` sends one command's output to the next (`HISTORY | GREP OPEN`, `LS -LA | GREP LRWX`, `FORTUNE | COWSAY | LOLCAT`; commands that load data first are waited for). `HISTORY` (`-C` clears), `!!`, `!N`, `!-N`, `!text`; Ctrl+R searches the history backwards (`(REVERSE-I-SEARCH)`), Ctrl+L clears, Ctrl+C cancels the input or a running program (without selected text; with a selection it copies as usual). `ALIAS LL='LS -LA'`, `ALIAS`, `UNALIAS <name>`/`-A`; aliases stay in the browser (`localStorage`, `yy-terminal-aliases`).
  - **Programs** (`static/js/symbolics-apps.js`, through `window.yySymbolics.define()`; nothing new is needed from the server – what they show comes from the page or from pages of the app fetched in the background):
    - Listed in `HELP`: `GREP <text>` (alias `FIND`; highlights every match with the CSS Custom Highlight API without touching the DOM, Enter on an empty line jumps on, `GREP` alone clears; after `|` it filters lines), `ORDER <place>` (opens "New Order" with that restaurant picked, or "New restaurant…" with the name filled in), `PS` and `TOP`/`HTOP` (the dashboard's orders as processes: PID = order number, %CPU = participants; `TOP` full screen, refreshed every 5 s, Up/Down select, Enter opens, K "kills", Q quits), `OWE` (what you still have to pay, from the list on the start page), `CALC <sum>` (alias `BC`; + - * / % ^ and brackets without `eval`, comma as decimal point; alone it opens the payment calculator), `THEME [LIST|<look>]` (previews a look via `?theme=`), `NEOFETCH` (system information with an ASCII logo).
    - Hidden, for admins: `VIM`/`VI` (a full-screen editor with normal, insert and command mode; the only ways out are `:q!`, `:wq`, `ZZ`, `ZQ` – or a button on phones; wanderers get hints up to the Stack Overflow quote; `NANO`/`EMACS` open Vim too, with a jab), `SL` (a steam train crosses the screen, Ctrl+C has no effect), `CMATRIX` (matrix rain with "WAKE UP, …"), `REBOOT` (a BIOS boot screen, then the page reloads), `SHUTDOWN` (shuts down to "It's now safe to turn off your computer."), `UPTIME`, `PING <host>` (round trips in minutes, Ctrl+C stops), `KILL`, `RM`, `MAKE` (`make love` → "NOT WAR?", `make coffee` → 418), `SSH`, `FORTUNE`, `COWSAY`, `LOLCAT`, `JUKEBOX` (see [Jukebox](#easter-egg-type-jukebox)), plus `XYZZY` and `HELLO`.
    - Hidden, in a file of its own (`static/js/symbolics-towel.js`): `TELNET <host> [<port>]`. `telnet towel.blinkenlights.nl` or `telnet towel.broiler.de` (any case, any port, always available) prints the connection lines (`TRYING …`, `CONNECTED TO …`, `ESCAPE CHARACTER IS '^]'.`) and then plays the film "Broiler Bros" full screen: a homage to Simon Jansen's Star Wars ASCIImation that many know from `telnet towel.blinkenlights.nl`, with a story of its own and nothing taken from the original (no frames, logo, characters or music). In German: a blue opening line, the title, a crawl slanting off into the stars ("Episode V – Die Rückkehr der Broiler Bros", the Friday broiler ritual), then ASCII scenes in chapters – the order on the order page, Nik's call to the Rosmarin Grill, the walk to the Edeka, the vendor who miscounts, Paul's broiler call, the feast with music – and as the finale fries falling from the sky and piling up on the floor (canvas), with drumsticks dancing in a conga line; last the credits with a link to asciimation.co.nz. Space, Enter, Right or a tap skip to the next scene (the hint about this at the bottom then goes at once); Esc, Q, Ctrl+C or Ctrl+] (the `^]` button on phones) close the connection. Left alone, the film runs for a little over two minutes and ends with `CONNECTION CLOSED BY FOREIGN HOST.` With `prefers-reduced-motion` it is all on one page to scroll. Other hosts get jokes like `SSH` (`telnet kitchen`, `telnet localhost`, other "towel" hosts: "DON'T PANIC."). Styles: the "TELNET" section of `symbolics.css`; so the film also fits a screen turned upright, the title follows both width and height (`min(13vw, 20vh)`) and the perspective of the crawl the height.
    - Screensaver: after 10 minutes without input (tab visible, no dialog open, not with `prefers-reduced-motion`) the matrix rain comes; any key, mouse or touch movement ends it.
    - Full-screen programs are a layer above everything inside the command line, get the keys (the page and the `symbolics` call word don't) and hand the focus back to the line when they close.
  - **Chat** (`static/js/symbolics-chat.js`, server: `ChatController`/`ChatService`, see the routes): `CHAT` opens the `#lunch` channel for everyone who is logged in, full screen in IRC style – timestamps, coloured nicknames (every name its own colour), `/me <action>`, `/who`, `/clear`, `/join #kitchen`, `/help`, `/quit` or Esc; Tab completes names, Up/Down recall your own lines; who comes and goes shows as a `-!-` line, so does a change of date. Mentions of your name are highlighted in yellow. `WALL <text>` writes to `#lunch` without opening the chat (also `FORTUNE | WALL`), `WHO` lists who has the command line open right now.
    - The browser only asks for new messages in Symbolics mode: every 3 s with the chat open, every 20 s otherwise (60 s in a hidden tab), and right away when you come back to the tab. New messages blink at the right end of the command line instead of "System status: online" ("2 new messages · type chat", or "Message for you" for a mention); a click there opens the chat. The newest message you have seen is kept per browser in `localStorage` (`yy-chat-seen`), other tabs follow; the very first time nothing old counts as new.
    - Lines go out one after the other; when the server answers 429, the browser waits `retryAfter` and sends them then (nothing gets lost, the order stays). Everything is shown as text, never as HTML.
  - **Kitchen bot:** `TALK` (or `TALK KITCHEN`, `ELIZA`, `/join #kitchen`) opens `#kitchen` in the same window – a little ELIZA-style bot that runs only in the browser (nobody reads along, nothing goes to the server). It answers in German or English, whichever you write, knows the open orders (via the dashboard request of `symbolics-apps.js`) and the time, has opinions about pizza, pineapple, salad and coffee, tells jokes and mirrors sentences like "I am tired"; "bye" ends the talk.
  - **SUDO** never works, but always entertains: `sudo make me a sandwich` → "OKAY." and sandwiches rise; `sudo rm …` → a fake meltdown with a deletion log, a glitch effect and a kernel panic ("OUT OF LUNCH"), then the all-clear; anything else asks for the password (invisible like with sudo, Esc cancels) and after three tries reports "… IS NOT IN THE SUDOERS FILE. THIS INCIDENT WILL BE REPORTED." with a red alert, a shaking page, the status "INTRUDER ALERT" and a random follow-up line. Passwords never go into the history.
  - Output window "Dynamic Lunch Listener" above the line (`role="log"`, `aria-live`), closed by Esc, a click elsewhere or after a command that did something; without the list, ↑/↓ recall earlier commands (`sessionStorage`, `yy-terminal-history`, 50 entries, survives page changes in the tab). Its own block cursor (the real caret is hidden); on phones 16 px text so the page doesn't zoom, and a shortened prompt (`C:\…\DASHBOARD>`).
  - Switching the mode on (not loading a page in it) powers the screen up like an old CRT.

- **On/off:** type `symbolics` anywhere outside a form field, or tap the version badge on `/version` 7 times in a row (works on phones, too).
- **Via link:** append `?theme=symbolics` to any page URL (e.g. `/orders/12?theme=symbolics`, or `&theme=symbolics` if the URL already has parameters); `?theme=default` switches back (and also ends a seasonal preview). The parameter survives both login steps. Once the choice is stored, `theme.js` removes the parameter from the address bar, so reloading or copying the URL does not switch it again.
- The choice is stored per browser in `localStorage` (`yy-theme` = `symbolics`); other open tabs follow. If storage is blocked, the mode lasts for the current page only.
- Styles: `static/css/symbolics.css`. Every rule is scoped to `html[data-yy-theme="symbolics"]`, so the file has no effect otherwise. In this mode `data-bs-theme` is always `dark`, regardless of the OS setting.
- The [jukebox](#13-jukebox) appears as the terminal program `JUKEBOX.EXE`.
- Only hinted at in the release notes (from 1.13.0), without giving away how to switch it on.

---

## 13. Jukebox

A hidden music corner: songs are uploaded on the hidden page `/music`, and a link with `?music=3,7,12` pops up a small jukebox at the bottom right of any page of the app that plays exactly those songs. Like all hidden features it is listed on `/links`. The release notes (from 1.15.0) only hint at it ("Something's spinning in the corner …": a 1950s diner, A1, "think inside the box"), without naming it or saying how to find it.

### The hidden page `/music`

`music.html`, `MusicController`, `SongService`. Not linked anywhere; without the name cookie it sends visitors to the name entry and back again.

- **Upload:** one or more files at once, with one date for all of them (default today) and one album for all of them (default "Unsorted"). MP3, M4A/AAC, OGG/Opus, WAV, FLAC and WebM are allowed, up to 50 MB per file. The type is recognised from the file's first bytes, not from its name or what the browser says; anything else is refused with a message. The title comes from the file name (without extension, `_` → space). The same file twice (same SHA-256) is kept once – the page says it was already there.
- **List:** the songs grouped by album: every album by name (case ignored), empty ones too, then **Unsorted** with the songs without an album (left out when empty, unless there are no albums at all; every song from before albums existed starts there). A row of buttons above them jumps to an album (with its number of songs). Within a group the songs are listed newest date first, each with title, date, format and size, how often it was played in the jukebox (tooltip: when last), who added it, a player and a **Download** button (the file is named after the title; characters file systems dislike are replaced). Playing a song on the page pauses the others and the jukebox.
- **Albums** (`SongAlbum`, `SongAlbumService`): anyone can create one with **New album**; names are unique (case and spaces ignored), and "Unsorted" can't be used. Only the creator can **rename** or **delete** an album; deleting it keeps its songs, they go back to "Unsorted". Each album and "Unsorted" has **Tick all** (ticks its songs for the jukebox link) and **Upload here** (chooses it in the upload form and scrolls there; without JavaScript the link `/music?album=3#upload` does the same).
- **Sorting:** anyone can sort any song, since it changes nothing else: with **Move** on the song (a menu with the other albums and "Unsorted"), straight away on upload (the **Album** field applies to all songs of the upload; a file that is already there stays where it is), or for several songs at once: tick them and use **Move the ticked songs to** under the link generator. After moving, the page jumps to the song or the album.
- **Edit / delete:** only the person who uploaded a song can change its title and date or delete it (together with its file).
- **Link generator:** tick songs in the list; they appear on the right in the order ticked, where ↑/↓ change the order and × removes one ("All"/"None" for everything). Choose the page the link opens on: dashboard, welcome page, archive, contacts, this page, or another page of the app (a pasted link keeps its own parameters and `#anchor`; links to other sites are refused). The link (e.g. `…/orders/dashboard?music=3,1,2`) can be copied or opened in a new tab. At most 50 songs per link.

### The jukebox (`?music=…`)

`static/js/jukebox.js` and `static/css/jukebox.css`, included on every page through `fragments/theme.html`.

- `?music=3,7,12` on any page URL (`&music=…` if it already has parameters) opens the jukebox with these songs in this order. It loads the titles from `GET /music/playlist`; unknown ids are left out, and without any known song nothing opens.
- **Nothing plays by itself** when a link is opened – in an office a song should only start after a click. The play button pulses until then.
- Playlist, current song, position and whether it was playing or minimised stay for the rest of the tab (`sessionStorage`, `yy-jukebox`): on the next page the jukebox is there again and a playing song goes on where it was (if the browser allows sound without a click there; otherwise the play button pulses). Once stored, the parameter is removed from the address bar, so a reload or a copied URL does not open it again.
- **×** or `?music=off` closes it for the tab, **−** shrinks it to a pill with a small record and the title (a click opens it again).
- Controls: play/pause, previous (back to the start of the song unless it has just begun), next, seek bar, the song list, mute and volume. The volume is kept per browser (`localStorage`, `yy-jukebox-volume`); on touch screens there is only mute, the device's buttons do the rest. After the last song it goes back to the first and stops; a song that can't be played is skipped while playing. Media keys and the lock screen work through the Media Session API.
- Songs need both login steps: before that (and on `/login`) the jukebox waits for the next page.
- Position: fixed at the bottom right, below dialogs (`z-index` 1035). While the Wrapped hint shows (usually 15 December to 31 January), it sits above it; in Symbolics mode above the command line, and it pushes the season hint up (`--yy-jukebox-space`, set from its height via `ResizeObserver`). Not printed.

### The look

- **Standard (light, dark, seasonal looks):** a 1950s jukebox – an arched wooden cabinet with a rim of bubble lights that run through the colours while a song plays, a glass dome with a record that turns and a tonearm that swings onto it, a cream title strip with the selection code (A1…A9, B1…, like the buttons of a real jukebox), chrome buttons with a red play button, title strips for the song list, and a speaker grille holding mute and volume. The record label takes the look's accent colour (`--yy-accent`, e.g. red at Christmas, orange at Halloween). On low screens (a phone held sideways) the dome is left out. With `prefers-reduced-motion` lights, record and tonearm hold still.
- **Symbolics mode:** the terminal program `JUKEBOX.EXE` – a window with the three dots in its title bar, a spectrum analyzer with 16 bars (green → cyan → magenta) instead of the record, the song list as a DOS listing (`▶` before the current song), neon square buttons and sliders; the pill shows a small equaliser. All rules are in `static/css/symbolics.css`.

### Easter egg: type `jukebox`

Typing `jukebox` anywhere outside a form field (like `symbolics`) opens the jukebox with the **first song** – the one with the oldest date, on the same date the one added first – and plays it right away (typing is a deliberate act, unlike opening a link; if the browser still refuses, the play button pulses). Every further `jukebox` adds a **random song that isn't in it yet** at the end of the list; it lights up, and a minimised jukebox opens. When every song is in (or 50 songs), the jukebox shakes briefly and says so in place of "Song 2 of 5". Songs added this way stay for the tab like a link's playlist, and they count like any other play.

- Server: `GET /music/pick?have=3,1` (`SongService.pick`): without `have` the first song, otherwise a random one of the rest; 204 when none is left.
- Browser: `jukebox.js` listens for the word and exposes `window.yyJukebox.wish()`, which the hidden Symbolics command `JUKEBOX` uses (`symbolics-apps.js`; it answers `JUKEBOX.EXE STARTED. NOW PLAYING A1 "…"`, `INSERTED A2 "…"` or `EVERY SONG IS IN THE JUKEBOX ALREADY.`).

### Play count

A play counts once per song start after 30 seconds of listening, or after 90% of a shorter song. Only time actually listened counts – time is added up from the player's progress in small steps, so seeking ahead does not count. Then the jukebox sends `POST /music/{id}/played` (with the CSRF token in a header, `keepalive`), and the server raises `playCount` by one in a single update and sets `lastPlayedAt` (`SongRepository.countPlay`). Plays on the hidden page itself do not count. A song that goes on after a page change keeps its listened time, so it is not counted twice.

### Files

Songs are stored as `<uuid>.<ext>` under `music/` in the working directory (see [File Uploads](#file-uploads)), the original name only lives on as the title. `/music/{id}/audio` and `/music/{id}/download` deliver them with the type found at upload, range requests (206) for seeking, an ETag (SHA-256) and `Cache-Control: private, max-age=30 days`; a file name pointing outside the folder is never served.

---

## 14. Little moments

Small surprises meant to feel good: rare, earned, and never comparing anyone with others or showing anyone up. Milestones and anniversaries mention no amounts. Every moment can be tried out through a link (see [Trying them out](#trying-them-out)).

### Say thanks

`ThanksService`. Anyone who ate along (`OrderService.isParticipant`) can click "🙏 Say thanks to …" once under "My Summary" from the moment the order is placed (status ORDERED, CLOSED or ARCHIVED; `POST /orders/{id}/thanks`). The thanks go to the creator, whoever phoned the order through (`FoodOrder.caller`, see *Mark as ordered*) and whoever advanced the money (`OrderService.getPayee`), each only once ("Say thanks to Otto, Paula and Nik"); never to oneself. Whoever did everything themselves doesn't see the button. Right after marking oneself as paid, the button lights up for a moment ("Paid and done. Make their day:"). On a click a few hearts float up, then the form goes off; afterwards it says "You said thanks to …". Under "All Participants" a 🙏 shows next to the names of those who said thanks.

The people thanked find a card "A little thank you" on the dashboard: per order, who said thanks ("Paula, Lea and 3 others say thank you for Pizzeria Roma"), newest first. "💛 Aww, thanks!" closes it (`POST /orders/thanks/seen` sets `AppUser.thanksSeenAt`); later thanks bring it back. If it isn't closed, thanks drop off after 14 days (`ThanksService.CARD_DAYS`). The overview (`/`) counts all thanks received ("Thank-yous received"), Wrapped those of the year.

### The usual?

`UsualDishService`. When someone opens an open item order (not a cost split) they haven't picked anything in yet, a card above the menu offers the dish they had most often from this restaurant (for orders from before restaurants existed: from this list), exactly as they had it, with options and comment. A dish counts once per order; on a tie the one ordered more recently wins. If they had every dish only once, the card asks "Same as last time?" instead of "The usual?".

Only what is on the menu on the order's weekday is offered: the same item, else one with the same name (e.g. after the list was copied for new prices), with every option it had (by id or name); for a required choice exactly one. If the most common dish no longer fits, the next one is offered. "Yes, please" sets quantity, options and comment in the selection form and saves it the normal way (`/orders/{id}/select`, with all checks). The × closes the card for this order (remembered in the browser: `localStorage` `yy-card-usual-<id>`).

### Milestones

`MomentService.celebrateMilestone`. When someone joins an order (first dish saved, a suggested dish put into their own order, or a cost split joined), the server counts how many orders they now take part in (`isParticipant`, any status). If that is the 1st, 10th, 25th, 50th, 100th, 150th, 200th, 250th, 300th, 400th, 500th, 750th or 1000th (after that every 250th) and it hasn't been celebrated yet (`AppUser.milestoneCelebrated`), the order page shows a celebration with confetti: "Your 10th order!", when, with what and where it all started, the favourite dish (if had more than once) and how many different restaurants it has been so far. The first order is just a welcome ("Welcome to the table"). Changing a selection triggers nothing, and taking everything out and putting it back doesn't celebrate again.

### Anniversary

`MomentService.anniversary`. A year (two, three …) after the day someone joined Yatta-Yam-Yam (`AppUser.registeredAt`; for users from before that column: the date of their first order), the dashboard shows a card "One year of Yatta-Yam-Yam!" with confetti and the story so far on the day itself and the six days after it: orders, restaurants, favourite dish, and what it all started with. Someone who joined on 29 February celebrates on the 28th in other years. Someone who has never ordered gets no card. The × closes it for this anniversary (`localStorage` `yy-card-anniversary-<userId>-<date>+<years>`).

### Everyone has paid you back

`MomentService.paidBack`. Once an order is closed (CLOSED) and every participant except the payee has paid (marked by themselves or by the creator), the payee and the creator get a celebration on the order page: "Everyone has paid you back!" (for a creator who didn't advance the money: "Everyone has paid Nik back!") with the amount and the number of people; the creator can archive the order right there. Only if the latest payment (`PaymentEvent` `PAID` or `PAID_BY_OWNER`, `PaymentEventRepository.findLatestAt`) is at most 14 days old, so old orders don't suddenly celebrate, and only once per browser (`localStorage` `yy-moment-paid-back-<id>`).

### Trying them out

On `/links` under "Little moments": `/orders/dashboard?moment=anniversary` shows the anniversary card today (at least one year), `/orders/{id}?moment=milestone` the milestone celebration with the current order count, and `/orders/{id}?moment=paid-back` "everyone has paid you back" with that order's figures, even if not everyone has paid yet. Nothing of it is saved or remembered in the browser, so the real moment still comes.

### Technical notes

`static/js/moments.js` and `static/css/moments.css`, included on the order page and the dashboard:

- **Celebrations** (`[data-yy-moment]`) show one after another once the page has loaded, as a dialog with confetti; the focus stays in the dialog, and Esc, a click outside or the button closes it. `data-yy-moment-once="<key>"` shows a celebration only once per browser (`localStorage` `yy-moment-<key>`).
- **Cards** (`[data-yy-card="<key>"]`) are rendered hidden and only shown if they haven't been closed in this browser (`localStorage` `yy-card-<key>`); `always` always shows them (preview).
- **Hearts** float up from the thanks button (`form[data-yy-thanks]` waits 900 ms) and once after sending (`[data-yy-hearts]`); `[data-yy-confetti]` bursts confetti from a card.
- Confetti and hearts use the Web Animations API in layers that never catch clicks. With `prefers-reduced-motion` nothing flies; cards and dialogs still show.

**Release notes:** "Say thanks" and "The usual?" are described openly; milestones, the anniversary, "everyone has paid you back" and the new Wrapped slides are only hinted at.
