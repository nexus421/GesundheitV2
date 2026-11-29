# CLAUDE.md

Hinweise für Claude Code (claude.ai/code) in diesem Repository. In diesem Projekt ist alles Deutsch: Code-Kommentare,
KDoc, Oberfläche, README und Doku.

## Projektstand

Die Offizielle Nieserverwaltung, eine Web-App für ein Büro-Spiel (Kotlin, Ktor CIO, kotlinx.html, htmx, SQLite).
Grundlage sind [gesundheit-uebergabe/SPEC.md](gesundheit-uebergabe/SPEC.md) (verbindliche Umsetzung) und
[gesundheit-uebergabe/REGELWERK.md](gesundheit-uebergabe/REGELWERK.md) (Spielregeln, Abschrift des Claude Doc).
Die Ausbaustufen 1 bis 3 sind umgesetzt, Stufe 4 (Push) ist bewusst offen. [README.md](README.md) ist die kurze Projektseite, Details stehen in [docs/](docs).

## Befehle

```bash
./gradlew build
```

```bash
./gradlew devRun
```

`devRun` startet auf `http://localhost:8085`, Daten in `dev-data/`. `.claude/launch.json` hat ihn als
`nieserverwaltung`. Nicht das JAR für die Vorschau starten: ein neuer Build tauscht es unter dem laufenden Server aus.

JUnit überspringt Testmethoden, die nicht `Unit` liefern.

## Werkzeuge und Abhängigkeiten

- Corretto 25, Kotlin 2.4.21, Gradle 9.9.3, Ktor 3.6.2 (CIO), Exposed 1.6.1, Shadow 9.6.1. Versionen in
  `gradle/libs.versions.toml`, immer die neueste stabile, nur aus Maven Central und dem Gradle Plugin Portal.
- `gradle/verification-metadata.xml` hält alle Prüfsummen. Nach jeder Versionsänderung neu schreiben, und zwar mit
  leerem Gradle-Cache (Befehl in docs/entwicklung.md, „Abhängigkeiten aktualisieren“), dann den Diff prüfen. Mit
  gefülltem Cache fehlen Einträge, die erst die CI bemerkt.
- Kein Docker, kein npm, kein CDN. htmx, Barlow und Comic Neue liegen eingecheckt unter `static/vendor` (siehe `VENDOR.md`).
- Neue Bibliotheken in `src/main/resources/licenses/DRITTANBIETER.txt` und `docs/lizenzen.md` eintragen.
- `BuildConfig` (Version) wird bei jedem Build unter `build/` erzeugt, nie einchecken.

## Aufbau

Pakete `domain` (reine Logik ohne Datenbank: Punkte, Zeugen, Abstimmungen), `security`, `db`, `service`, `web`, siehe docs/entwicklung.md. Die
Punkteberechnung (`domain/Scoring.kt`) bleibt eine reine Funktion mit Tests für jede Regel.

Sicherheitsregeln, beim Erweitern einhalten:

- Jede Seite und Aktion beginnt mit `require(app, Stage.…)`. Ändernde Anfragen lesen ihr Formular über `form(s)` oder
  prüfen `csrfHeader(s)`. Die Origin-Prüfung läuft global.
- Kein Inline-JavaScript, keine `style`-Attribute, kein `unsafe {}` in kotlinx.html, kein `innerHTML` in JavaScript (CSP
  in `web/Server.kt`). Eigenes JavaScript nur in `static/app.js`, sparsam.
- Hinweise nach einer Weiterleitung über `Flash`, nie als Text in der URL.
- Uploads nur über `service/Images.kt` (prüfen und neu kodieren).
- Nie Passwörter, Tokens oder Geburtstage loggen.
- Schema nur über neue Migrationsdateien ändern.

## Stil

Kotlin-Standardstil, KDoc für öffentliche Funktionen mit Bezug auf die SPEC oder den Paragraphen. Oberfläche im
trockenen Amtsdeutsch (SPEC 1, Anhang B). Keine Gedankenstriche und keine Semikolons in Fließtext (README, Doku,
Oberfläche). Neue Seiten im Browser bei Handy- und Desktop-Breite prüfen. docs/ im selben Schritt wie den Code
aktualisieren. Screenshots in docs/images bei 390x844 aus der Dev-Instanz.
