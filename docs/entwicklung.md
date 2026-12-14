# Entwicklung

JDK 25 (Amazon Corretto, die Toolchain ist darauf festgelegt und lädt nichts automatisch nach). Immer den
Gradle-Wrapper benutzen.

## Bauen und testen

```bash
./gradlew build
```

Kompiliert, führt alle Tests aus und baut `build/libs/nieserverwaltung.jar` (`./gradlew shadowJar` allein überspringt
die Tests). Die CI macht dasselbe bei jedem Push und startet das JAR danach einmal
([.github/smoke-test.sh](../.github/smoke-test.sh)).

JUnit überspringt Testmethoden still, die nicht `Unit` liefern. Deshalb `fun x() = testApplication { ... }` nur mit
Ausdrücken, die `Unit` ergeben.

## Lokal starten

```bash
./gradlew devRun
```

Startet auf `http://localhost:8085`, Daten in `dev-data/` (nicht im Repository). Das Initialpasswort steht beim
ersten Start im Log. `.claude/launch.json` hat denselben Start als `nieserverwaltung` für die Browser-Vorschau.
`devRun` läuft aus den kompilierten Klassen, ein neues JAR stört ihn also nicht.

## Release

1. `version` in `build.gradle.kts` setzen, committen und pushen.
2. Auf GitHub ein Release mit dem Tag `v<version>` veröffentlichen.

[release.yml](../.github/workflows/release.yml) prüft, dass Tag und Version passen, führt alle Tests aus, prüft die
Service-Dateien und die Version im JAR, startet es einmal und hängt `nieserverwaltung.jar` und
`nieserverwaltung.jar.sha256` an das Release.

Die Actions sind auf Commit-Hashes festgelegt. Einmal pro Woche öffnet [Dependabot](../.github/dependabot.yml) einen
Pull Request mit allen neuen Versionen. Auf Hashes festgelegte Actions bekommen keine Dependabot-Warnungen, diese Pull
Requests sind der einzige Weg, wie ihre Korrekturen ankommen. `gradle/actions/setup-gradle` cacht über eine nicht
quelloffene Komponente unter den [Gradle Terms of Use](https://gradle.com/legal/terms-of-use/),
`cache-provider: basic` würde das vermeiden. Pushes auf `master` melden den Abhängigkeitsgraphen an GitHub, damit
Dependabot vor bekannten Lücken in Bibliotheken warnt.

## Abhängigkeiten aktualisieren

Alle direkten Versionen stehen in [gradle/libs.versions.toml](../gradle/libs.versions.toml). Abhängigkeiten kommen
nur aus Maven Central, Plugins nur aus dem Gradle Plugin Portal (`settings.gradle.kts`). Jede Datei, auch transitive,
ist mit SHA-256 in [gradle/verification-metadata.xml](../gradle/verification-metadata.xml) festgehalten. Eine
abweichende Prüfsumme bricht den Build ab. Quellen- und Javadoc-JARs sowie die Gradle-Quellen (`gradle-<version>-src.zip`)
sind ausgenommen, die lädt nur die IDE beim Sync.

Nach einer Versionsänderung die Prüfsummen neu schreiben und den Diff ansehen. Das geht mit einem leeren Gradle-Cache
wie auf dem CI-Runner. Ein gefüllter Cache überspringt Metadaten (etwa BOMs), die die CI dann doch lädt und ohne
Prüfsumme ablehnt. Das Init-Skript nimmt das Plugin für den Abhängigkeitsgraphen mit (siehe unten):

```bash
GRADLE_USER_HOME=$(mktemp -d) ./gradlew --no-configuration-cache --no-daemon --write-verification-metadata sha256 -I gradle/abhaengigkeitsgraph.init.gradle build
```

Immer die neueste stabile Version nehmen, keine Alpha, Beta, RC oder Milestone (SPEC 10). Ein Gradle-Update braucht
die Prüfsumme von `https://services.gradle.org/distributions/gradle-<version>-bin.zip.sha256`, den Befehl zweimal
ausführen:

```bash
./gradlew wrapper --gradle-version <version> --gradle-distribution-sha256-sum <prüfsumme>
```

Die Prüfung gilt auch für das Plugin, mit dem die CI auf `master` den Abhängigkeitsgraphen an GitHub meldet. Bringt
ein Dependabot-Update von `gradle/actions` eine neue Plugin-Version, bricht erst der Build auf `master` ab (Pull
Requests erzeugen keinen Graphen). Dann die Version aus dem Log in
[abhaengigkeitsgraph.init.gradle](../gradle/abhaengigkeitsgraph.init.gradle) eintragen und die Prüfsummen wie
oben neu schreiben.

Nach Änderungen an Abhängigkeiten oder der Shadow-Konfiguration die zusammengeführten Service-Dateien prüfen (die CI
tut das auch):

```bash
unzip -p build/libs/nieserverwaltung.jar META-INF/services/java.sql.Driver
```

Muss `org.sqlite.JDBC` ausgeben. Neue Bibliotheken auch in
[DRITTANBIETER.txt](../src/main/resources/licenses/DRITTANBIETER.txt) und [Lizenzen](lizenzen.md) eintragen.

htmx und Comic Neue liegen unter `src/main/resources/static/vendor`, Herkunft und SHA-256 in
[VENDOR.md](../src/main/resources/static/vendor/VENDOR.md).

## Datenbank

SQLite mit Exposed. Das Schema steht in nummerierten Dateien unter `src/main/resources/db/migration`. Eine Änderung
ist immer eine neue Datei `V00n__....sql`, hinten in `Migrator.FILES` eingetragen. Eingespielte Dateien nie ändern,
ihre Prüfsumme steht in `schema_version` und der Start bricht bei einer Abweichung ab.

Einen CHECK-Constraint kann SQLite nicht ändern. Dann wird die Tabelle umgebaut wie in `V004__zurueckgezogen.sql`:
neue Tabelle, Daten kopieren, alte löschen, umbenennen, Indizes neu anlegen. Der Migrator arbeitet auf einer eigenen
Verbindung ohne `PRAGMA foreign_keys`, deshalb klappt das auch bei Tabellen, auf die andere verweisen. Der Test
`V004 baut die Nieser-Tabelle um` prüft Daten, AUTOINCREMENT-Stand, Index und Fremdschlüssel.

## Projektaufbau

| Paket / Datei         | Inhalt                                                                          |
|-----------------------|---------------------------------------------------------------------------------|
| `Main.kt`             | Start-Argumente, Erststart, Server                                              |
| `App.kt`              | Verdrahtung, Gruppe, Modell `User`, Zähler, Live-Ereignisse                     |
| `domain`              | Reine Spiellogik: feste Werte (`Regelwerk30`), Kalender, Punkte, Zeugen-Tabelle, Abstimmungen, Dienstgrade |
| `security`            | Argon2id, Tokens, Login-Bremse                                                  |
| `db`                  | Verbindung, Migrator, Tabellen                                                  |
| `service`             | Accounts, Orte, Nieser, Tagesabschluss, Regelwerk, Bilder, Personal (Akten)     |
| `web`                 | Plugins und Sicherheit, Layout, die Routen jeder Seite, Ausweis-SVG (`IdCard`)  |
| `resources/static`    | `app.css`, `app.js`, Icons, Manifest, eingebundene Fremddateien                 |
| `resources/regelwerk` | Regelwerk 3.0 als Markdown, beim Start in die Datenbank übernommen              |
| `resources/licenses`  | Lizenztexte der Fremdkomponenten                                                |

Die Spezifikation ist [gesundheit-uebergabe/SPEC.md](../gesundheit-uebergabe/SPEC.md), das verbindliche Regelwerk
[gesundheit-uebergabe/REGELWERK.md](../gesundheit-uebergabe/REGELWERK.md).

## Endpunkte

Alles außer `/anmelden`, `/healthz`, `/static/*`, `/schild/*`, `/nase/*` und `/dienstsiegel.svg` braucht eine
Sitzung. Jede ändernde Anfrage braucht `Origin` und CSRF-Token.

| Methode   | Pfad                                                                                            | Zweck                                          |
|-----------|-------------------------------------------------------------------------------------------------|------------------------------------------------|
| GET       | `/healthz`                                                                                      | Lebenszeichen, liefert `ok`                    |
| GET, POST | `/anmelden`                                                                                     | Login                                          |
| POST      | `/abmelden`                                                                                     | Sitzung beenden                                |
| GET, POST | `/passwort-aendern`                                                                             | Pflicht-Passwortwechsel                        |
| GET, POST | `/einrichtung`                                                                                  | Einrichtungsassistent der Amtsleitung          |
| GET, POST | `/vereidigung`                                                                                  | Vereidigung, POST als Multipart                |
| GET       | `/heute`, `/heute/inhalt`                                                                       | Heute-Seite, nachladbarer Inhalt               |
| POST      | `/nieser/{userId}`                                                                              | Nieser melden (`gewicht`, `art`)               |
| POST      | `/nieser/{id}/rueckgaengig`, `/nieser/{id}/gesundheit`                                          | Rückgängig, bezeugen                           |
| POST      | `/nieser/{id}/zurueckziehen`                                                                    | Eigene unbestätigte Selbstmeldung zurückziehen |
| POST      | `/stempelkarte/einloesen`                                                                       | Volle Stempelkarte für heute einlösen          |
| POST      | `/arbeitsort`                                                                                   | Arbeitsort umschalten                          |
| GET       | `/ereignisse`                                                                                   | Server-Sent Events für die Live-Aktualisierung |
| GET       | `/regelwerk?fassung=`                                                                           | Regelwerk, Fassungen, Unterschriftenliste      |
| GET       | `/ausweis`                                                                                      | Dienstausweis und Profil                       |
| POST      | `/ausweis/name`, `/ausweis/avatar`, `/ausweis/passwort`, `/ausweis/ueberall-abmelden`           | Profilaktionen                                 |
| GET       | `/verwaltung`                                                                                   | Verwaltung (nur Amtsleitung)                   |
| POST      | `/verwaltung/konto...`, `/verwaltung/standort...`, `/verwaltung/buero...`, `/verwaltung/gruppe` | Verwaltungsaktionen                            |
| GET       | `/akten`, `/akten/offen`, `/akten/urteile`                                                      | Akten, nachladbare Teile                       |
| GET       | `/bescheid/{id}`                                                                                | Bescheid zu einem entschiedenen Antrag         |
| GET       | `/personal`, `/akte/{id}`, `/akte/{id}/druck`                                                   | Personalverzeichnis, Akte, Druckseite Ausweis  |
| GET       | `/akte/{id}/ausweis-vorne.svg`, `/akte/{id}/ausweis-rueck.svg`                                  | Ausweis als SVG (`?download=1`), mit ETag      |
| POST      | `/akten/antrag`, `/akten/{id}/stimme`                                                           | Antrag stellen (`art`), abstimmen (`ja`)       |
| GET       | `/ruhmeshalle?jahr=`, `/amtsblatt`                                                              | Jahreswertung, Tagesausgaben                   |
| GET       | `/urkunde/{jahr}`, `/urkunde/{jahr}.svg`                                                        | Urkunde, Jahresschild (`?download=1`)          |
| GET, POST | `/neue-fassung`                                                                                 | Unterschrift unter eine neue Hauptfassung      |
| GET       | `/avatar/{id}`, `/unterschrift/{id}`                                                            | Foto und Unterschrift (mit Sitzung)            |
| GET       | `/schild/{tag,woche,monat,jahr,amt}.svg`, `/nase/{n}.svg`, `/dienstsiegel.svg`                  | Grafiken                                       |

## Prüfstand

Geprüft:

- Alle automatischen Tests: Punkteberechnung, Kalender, Zeugen-Tabelle, Abstimmungslogik (Mehrheit, Gleichstand,
  Einstimmigkeit, Fristen, frühe Entscheidung), alle Antragsarten mit ihren Folgen, Regelanträge und Fassungen, neue
  Hauptfassung, Tagesabschluss mit 12-Uhr-Frist, Abzeichen, Nieser des Jahres (vorzeitig und am 31.12.), Amtsblatt,
  Ruhmeshalle, Passwörter, Start-Argumente, Migrator, Melden, Stempelkarte, Rückgängig, Bezeugen, Login-Bremse, Sitzungen,
  Verwaltung, Bilder, Sicherheits-Header, Origin- und CSRF-Prüfung, Zurückziehen, Dienstgrade und Dienstjahre,
  Personalakte, Ausweis-SVG (gültiges XML, Escaping, CSP, ETag), maschinenlesbare Zone, Bescheide, Migration V004.
- Das Update von 0.2.0: das Fat-JAR auf einer Kopie der Dev-Datenbank von 0.2.0 gestartet. Migration V004 läuft,
  alle Zeilen bleiben gleich, `integrity_check` und `foreign_key_check` sind sauber, alle Seiten antworten.
- Der ganze Ablauf im Browser mit vier Personen an zwei Standorten und im Home-Office, am Handy und am Desktop:
  Vereidigung, Melden, Bezeugen, Einspruch, Taschentuch, Regelantrag mit Schwur-Knopf, Urteile, Regelwerk 2.1,
  Ruhmeshalle, Amtsblatt, Urkunde mit PNG-Export.
- Das Fat-JAR mit leerem Datenverzeichnis (Rauchtest).

Noch offen:

- Betrieb hinter einem echten Reverse-Proxy mit HTTPS.
- Der Tagesabschluss im Echtbetrieb über Mitternacht (bisher nur mit verstellter Uhr in Tests).

[Zurück zur README](../README.md)
