# Gesundheit! Die offizielle Nieserverwaltung

[![Build](https://github.com/nexus421/GesundheitV2/actions/workflows/build.yml/badge.svg)](https://github.com/nexus421/GesundheitV2/actions/workflows/build.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![JDK](https://img.shields.io/badge/JDK-25-ED8B00?logo=openjdk&logoColor=white)
![Ktor](https://img.shields.io/badge/Ktor-3.6-087CFA?logo=ktor&logoColor=white)
![License](https://img.shields.io/badge/Lizenz-MIT-blue)

Eine augenzwinkernde Behörde für das Büro: Kollegen zählen, wer am meisten niest. Melden mit einem Tap, Zeugen
bestätigen, um Mitternacht wird der „Nieser des Tages“ gekürt. Alles klingt hochoffiziell (Aktenzeichen, Stempel,
Paragraphen), der Inhalt ist albern, das [Regelwerk](gesundheit-uebergabe/REGELWERK.md) wird trotzdem ernst genommen.
Ein einziges Kotlin-JAR, eine SQLite-Datei, nichts vorab zu konfigurieren.

![Heute am Desktop](docs/images/desktop.jpg)

| Heute | Zeuge bestätigt | Verbucht |
|---|---|---|
| ![Heute](docs/images/heute.jpg) | ![Zeugen-Dialog](docs/images/zeuge.jpg) | ![Verbucht](docs/images/verbucht.jpg) |
| **Akten** | **Ruhmeshalle** | **Gesundheits-Ausweis** |
| ![Akten](docs/images/akten.jpg) | ![Ruhmeshalle](docs/images/ruhmeshalle.jpg) | ![Gesundheits-Ausweis](docs/images/ausweis.jpg) |

## Funktionen

- Ein Tap pro Nieser, lange drücken für den Doppelnieser (zählt einfach, gibt einen Stempel, volle Stempelkarten bringen einen Nieser extra), 30 Sekunden zum Rückgängigmachen, eigene unbestätigte Nieser lassen sich zurückziehen
- Zeugen nach Arbeitsort: selbes Büro sofort, Nachbarbüro oder Video mit einer Aussage, eigene Nieser wartet auf ein
  „Gesundheit!“ der anderen
- Standorte und Büros, Home-Office, Arbeitsort mit einem Tap umschalten
- Punkte nach §6: Freitag, der 13. dreifach, Geburtstag doppelt, Taschentuch-Status halbiert
- Akten mit Abstimmungen: Einspruch, Taschentuch-Status, Anzeige wegen Sabotage oder Betrug (mit Ausschluss), wer
  noch nicht abgestimmt hat, ist für alle sichtbar, Urteile mit Stempel
- Tagesabschluss nach Mitternacht (bei offenen Anträgen spätestens 12 Uhr) mit Krone für den „Nieser des Tages“,
  Abzeichen „Nieser der Woche“ und „Nieser des Monats“
- Amtsblatt mit einer Ausgabe pro Tag, Ruhmeshalle mit Jahreswertung und Kuriositäten
- Nieser des Jahres, sobald er rechnerisch feststeht, mit Urkunde zum Drucken und als SVG oder PNG
- Neue Regeln per Antrag: einstimmig, die Ja-Stimme ist die Unterschrift, angehängt als eigener Paragraph ab §14
- Pflicht-Vereidigung beim ersten Login: Antrag, Regelwerk als Karten, zwei Kontrollfragen (wer falsch liegt, bekommt einen Vermerk auf den Ausweis), Unterschrift, Schwur-Knopf
- Gesundheits-Ausweis im Scheckkartenformat mit Vorder- und Rückseite, zum Drucken oder als PNG, Nasen-Avatare oder eigenes Foto
- Personalverzeichnis und Akte jeder Person mit Dienstgrad (vom Niesanwärter zum Ministerialniesdirigenten, die
  Amtsleitung ist Schnupfkanzler), Statistik und Ausweis
- Bescheide zu jedem Urteil, Beförderungen und Dienstjubiläen im Amtsblatt
- Live-Aktualisierung bei allen offenen Geräten (Server-Sent Events), installierbar als App
- Verwaltung für die Amtsleitung: Accounts, Standorte, Büros, Gruppe, ohne Sonderrechte beim Spielen
- Grundschutz: Argon2id, Login-Bremse, CSRF- und Origin-Prüfung, strenge Content Security Policy

## Stand

Die Ausbaustufen 1 bis 3 der [Spezifikation](gesundheit-uebergabe/SPEC.md) sind fertig. Offen ist nur Stufe 4
(Push-Nachrichten), die die Spezifikation bewusst auf später legt.

## Schnellstart

Braucht Java 25 ([Amazon Corretto](https://corretto.aws)). `nieserverwaltung.jar` aus dem
[neuesten Release](https://github.com/nexus421/GesundheitV2/releases) nehmen oder mit `./gradlew build` selbst bauen.

```bash
java -jar nieserverwaltung.jar
```

Beim ersten Start steht das Initialpasswort für `admin` einmalig im Log. Dann `http://localhost:8080` öffnen,
anmelden, Passwort ändern, die Behörde einrichten und sich vereidigen. Die Accounts der anderen legt die Amtsleitung
unter Dienstausweis, Verwaltung an.

Port, Bind-Adresse und Datenverzeichnis sind optional (`--port`, `--host`, `--data-dir`), ebenso die Größe der Stempelkarte (`--stempelkarte`, Standard 5). Als Dienst mit systemd
und hinter einem Reverse-Proxy siehe [Betrieb](docs/betrieb.md).

## Dokumentation

- [Bedienung](docs/bedienung.md): Melden, Zeugen, Punkte, Anträge, Ruhmeshalle, Vereidigung, Verwaltung
- [Betrieb](docs/betrieb.md): Start-Argumente, systemd, Reverse-Proxy, Backup, Update
- [Sicherheit](docs/sicherheit.md): was die App schützt und was der Betreiber tun sollte
- [Entwicklung](docs/entwicklung.md): Bauen, Tests, Release, Abhängigkeiten, Projektaufbau, Endpunkte
- [Lizenzen](docs/lizenzen.md): eingebundene Fremdkomponenten
- [Regelwerk 3.0](gesundheit-uebergabe/REGELWERK.md) und [Spezifikation](gesundheit-uebergabe/SPEC.md)

## Warum

Es gab schon eine Android-App für das Spiel, ihr Code ist verloren. Diese Web-Version ersetzt sie: auf jedem Handy
und Rechner, ohne Installation, mit einer Liste für alle (§6.3). Sie folgt KISS: ein Tap pro Nieser, Vertrauen vor
Kontrolle (§1), das Regelwerk ist Daten.

Die Nieserverwaltung ist mit KI geschrieben. Code, Tests und Dokumentation sind mit Claude von Anthropic entstanden,
von mir angeleitet, getestet und geprüft.

## Lizenz

[MIT](LICENSE), Copyright (c) 2026 Marvin Kickner. Eingebundene Fremdkomponenten (htmx, die Schriften Barlow und
Comic Neue und die Bibliotheken im JAR) behalten ihre eigenen Lizenzen, siehe [Lizenzen](docs/lizenzen.md).
