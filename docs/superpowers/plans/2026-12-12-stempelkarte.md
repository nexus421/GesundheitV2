# Stempelkarte Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Doppelnieser-Joker durch die Stempelkarte ersetzen (Regelwerk 3.0).

**Architecture:** Stempel werden aus gültigen Doppelniesern des Jahres berechnet (reine Funktion `StampCard`), Einlösungen
liegen in der neuen Tabelle `stamp_redemption`. `Scoring` addiert eingelöste Karten ohne Faktor. Kartengröße kommt aus
`--stempelkarte` über `App.stampCard` und wird als `{stempelkarte}` in den Regelwerkstext eingesetzt.

**Tech Stack:** Kotlin, Ktor, Exposed, SQLite, kotlinx.html, htmx.

**Spec:** `docs/superpowers/specs/2026-12-12-stempelkarte-design.md`

## Global Constraints

- Alles Deutsch, Amtsdeutsch, keine Gedankenstriche und Semikolons in Fließtext.
- Schema nur über neue Migrationsdatei `V002__stempelkarte.sql`.
- Jede Aktion: `require(app, Stage.PLAYER)` und `form(s)`. Kein Inline-JS, keine `style`-Attribute.
- Standard-Kartengröße 5, erlaubt 1 bis 99.

## Review Focus

- Einlösen ohne eigenen gültigen Nieser (unbezeugt, gestrichen, verfallen): muss abgelehnt werden. Test in Task 2.
- Zwei Karten am selben Tag einlösen: muss gehen. Test in Task 2.
- Stempel aus dem Vorjahr: zählen nicht. Test in Task 2.
- Doppelnieser gestrichen nach Einlösung: `available` nie negativ. Test in Task 1.
- Bestehende Datenbank mit Fassung 2.x und Ehrenregel §14: 3.0 übernimmt §14. Test in Task 3.

---

### Task 1: Domain

**Files:** `domain/Rules.kt`, `domain/Scoring.kt`, Test `DomainTest.kt`

- `Regelwerk20` heißt `Regelwerk30`, ohne `DOPPEL_JOKER_PRO_TAG`, mit `STEMPELKARTE_STANDARD = 5`.
- `SneezeFact(double: Boolean, status, witnessed)`, `DayInput.redeemed: Int = 0`, `DayScore.bonus: Int`.
- `raw` = Anzahl gültiger Nieser, `bonus = if (raw > 0) redeemed else 0`, `points = counted * factor + bonus + sabotage`.
- `data class StampCard(stamps: Int, size: Int, redeemed: Int)` mit `full`, `progress`, `available` (nie negativ).
- Tests: Doppelnieser zählt 1, Bonus ohne Faktor und ohne Taschentuch, Bonus nur mit raw > 0, StampCard-Rechnung.

### Task 2: Migration und Service

**Files:** `db/migration/V002__stempelkarte.sql`, `db/Db.kt` (FILES), `db/Tables.kt`, `service/SneezeService.kt`, Test `ServiceTest.kt`

- Tabelle `stamp_redemption(id, user_id, day, created_at)`, Index auf `day`.
- `SneezeService.stampCard(userId, year): StampCard` (in Transaktion), `redeem(user)`:
  Fehler, wenn ausgeschlossen, ohne Arbeitsort, ohne eigenen gültigen Nieser heute oder ohne volle Karte.
- `report` ohne Joker-Logik, `ReportOutcome.Booked` ohne `jokerDowngraded`. `dayInputs` liefert `redeemed`.
- `Tile` bekommt `card: StampCard` und `redeemedToday: Int` statt `jokerLeft`.
- Tests: 5 Doppelnieser = 1 Karte, Einlösen gibt +1, Ablehnungen, zwei Karten an einem Tag, Vorjahr zählt nicht.

### Task 3: Regelwerk 3.0, Startparameter

**Files:** `regelwerk/3.0.md` (neu, 2.0.md entfällt), `service/RuleBook.kt`, `Main.kt`, `App.kt`, `build.gradle.kts`, Tests

- `--stempelkarte <zahl>` (1 bis 99), `App(dataDir, clock, stampCard = 5)`.
- `RuleBook.seed()`: leer → 3.0. Keine Fassung mit major ≥ 3 → 3.0 anlegen, Absätze ab `## §14` übernehmen.
- `{stempelkarte}` wird beim Lesen ersetzt, `appendHonorRule` arbeitet mit dem Rohtext.
- Tests: Parameter, Upgrade mit Ehrenregel, Platzhalter ersetzt.

### Task 4: Oberfläche und Amtsblatt

**Files:** `web/TodayRoutes.kt`, `app.css`, `service/DayClosing.kt`, `service/HallService.kt`, Test `WebTest.kt`

- Schild: „Karte 3/5“ statt Joker, „+1 Karte“ bei Einlösung heute.
- Eigene Stempelkarte unter den Schildern, Knopf „Karte einlösen“ mit `data-bestaetigen`, `POST /stempelkarte/einloesen`.
- Schlagzeile „Stempelkarte eingelöst: {Name} sichert sich den Tagessieg“. Summen zählen Nieser statt Gewichte.
- Test: Route einlösen mit CSRF.

### Task 5: Doku und Prüfung

- SPEC, REGELWERK.md, README, docs/bedienung.md, docs/entwicklung.md, docs/betrieb.md (Parameter).
- `./gradlew build`, Browserprüfung Handy und Desktop, Screenshot `heute.jpg` neu.
