<p align="center">
  <img src="src/main/resources/static/images/logo.png" alt="Yatta-Yam-Yam logo" width="220"/>
</p>

# Yatta-Yam-Yam

An internal web app for ordering food together. Everyone picks their dishes from a shared menu list, the person who started the order phones the combined order through to the restaurant, and afterwards the app keeps track of who has paid.

---

## Features

- **Group orders** from reusable menu lists, with options and extras per dish and a comment for the kitchen
- **Suggest a dish**: anyone who orders along can put a dish the list is missing on it; the list's creator keeps or deletes it, the order's creator can take it off again
- **Weekday menus**: an order only shows what the restaurant serves on its day (Monday schnitzel, Tuesday pizza …)
- **Menu import** from a PDF, a photo or a website, with a review step before anything is saved (uses Claude if an API key is set, otherwise simple text recognition)
- **Restaurant menu at hand**: keep the original menu (PDFs, photos, links) with a menu list to check items and prices
- **Restaurants** to pick from instead of typing the place, linked to the contact book for address and phone numbers; an order can also get a name ("Christmas order")
- **Opening hours** per restaurant, lunch and dinner included: whether it's open right now, its hours on the order date, and a warning when an order falls on a day it's closed
- **Menu lists per restaurant**: a new order offers the chosen restaurant's lists only; when prices change, start the next list as a copy of the old one, and the old orders keep their prices
- **Phone-order view** for calling the restaurant, plus a contact book with addresses and phone numbers
- **Cost split** orders: one person buys everything and the total is split evenly
- **Payments**: tip split per person, who advanced the money, payment via cash, PayPal or Wero, and a badge for what you still owe
- **Locations** (Kassel and Frankfurt), statistics per person and a year-end review ("Wrapped")
- **Little moments**: say thanks to whoever organised the order, phoned it through or advanced the money, take "the usual" in one click, and a few celebrations that come when they're earned
- **Dark mode** and seasonal looks around the holidays

…and a few hidden extras. They are described in the technical docs, if you don't mind spoilers.

## How it works

1. **Sign in in two steps.** A shared password unlocks the app (each browser is remembered for a year). Then you enter your name; there are no personal passwords.
2. **Start an order.** Pick the restaurant's menu list, the date and optionally a location.
3. **Everyone adds their dishes** while the order is open.
4. **The creator places the order** by phone and marks it as ordered, then closes it with the tip or the total paid.
5. **Everyone pays** and marks it in the app; the creator can confirm. Once everything is settled, the creator archives the order.

## Tech stack

| Layer       | Technology                                          |
|-------------|-----------------------------------------------------|
| Backend     | Spring Boot 4.2, Spring MVC, Spring Security        |
| Persistence | Spring Data JPA / Hibernate, H2 (file-based)        |
| Frontend    | Thymeleaf, Bootstrap 5.3                            |
| Menu import | Anthropic Java SDK (Claude), Apache PDFBox, jsoup   |
| Build       | Maven, Java 17                                      |

## Running locally

### Prerequisites

- Java 17+
- Maven 3.6+

### Environment variables

| Variable                        | Required        | Purpose                                                                 |
|---------------------------------|-----------------|-------------------------------------------------------------------------|
| `YATTA_YAM_YAM_PASSWORD`        | Yes             | Shared access password. The app does not start without it.              |
| `YATTA_YAM_YAM_REMEMBER_ME_KEY` | Recommended     | Secret that signs the remember-me cookies, e.g. from `openssl rand -base64 32`. Without it a public built-in key is used. Changing it logs everyone out. |
| `ANTHROPIC_API_KEY`             | No              | Enables the menu import with Claude (scanned PDFs, photos, better results). |
| `YATTA_MENU_IMPORT_MODEL`       | No              | Claude model for the menu import (default: `claude-opus-5-5`).          |
| `YATTA_TIME_ZONE`               | No              | Time zone of the restaurants, for "Open now" (default: `Europe/Berlin`), whatever the server's own. |

### Start

```bash
export YATTA_YAM_YAM_PASSWORD=yourPassword
```

```bash
mvn spring-boot:run
```

Then open [http://localhost:38443](http://localhost:38443).

### Build and run the JAR

```bash
mvn package
```

```bash
java -jar target/yatta-yam-yam-*.jar
```

### Tests

```bash
mvn test
```

The tests need neither network access nor an API key.

## Data

Everything the app stores lives in its working directory:

| Path        | Contents                                                        |
|-------------|-----------------------------------------------------------------|
| `data/`     | The H2 database (`yatta_yam_yam_db.mv.db`); the schema is updated on startup |
| `uploads/`  | Item and contact images, uploaded restaurant menus              |
| `music/`    | Uploaded audio files                                            |

Back up these folders to keep your data. The H2 web console is switched off; to look into the database, use the H2 shell as described under [H2 Console](TECHNICAL_DOCS_EN.md#h2-console) in the technical docs.

## Project structure

```
src/main/java/com/nameapp/
├── config/        # Security, database migration, interceptors
├── controller/    # Routes: login, orders, menu lists, contacts, …
├── model/         # JPA entities
├── repository/    # Spring Data repositories
└── service/       # Business logic
    └── menuimport/  # Reading menus from PDFs, photos and websites

src/main/resources/
├── application.properties
├── templates/     # Thymeleaf pages and fragments
└── static/        # CSS, JavaScript, images
```

The Java package is still called `com.nameapp`, after the name-login prototype the app grew out of.

## Documentation

- [TECHNICAL_DOCS.md](TECHNICAL_DOCS.md) (German) and [TECHNICAL_DOCS_EN.md](TECHNICAL_DOCS_EN.md) (English): data model, routes, order lifecycle, payments, configuration and themes in detail
- Release notes: in the app under `/version`

## License

[MIT](LICENSE)
