# Gesundheit! Die offizielle Nieserverwaltung

Web-App zum amtlichen Erfassen von Niesern nach dem Regelwerk Gesundheit 2.0.
Spezifikation und Regelwerk: [`gesundheit-uebergabe/SPEC.md`](gesundheit-uebergabe/SPEC.md), [`gesundheit-uebergabe/REGELWERK.md`](gesundheit-uebergabe/REGELWERK.md).

Stand: **Ausbaustufe 1** (minimal spielbar). Akten, Amtsblatt und Ruhmeshalle sind als „noch nicht besetzte Referate“ sichtbar.

## Voraussetzungen

- Linux, **Amazon Corretto 25** (offizielle Quelle: https://corretto.aws bzw. https://github.com/corretto/corretto-25).
- Sonst nichts. Gradle kommt über den Wrapper (mit Prüfsumme).

## Bauen und testen

```bash
./gradlew build
```

Ergebnis: `build/libs/nieserverwaltung.jar` (ein einziges JAR). Alle Abhängigkeiten kommen nur aus Maven Central bzw. dem Gradle Plugin Portal und werden gegen `gradle/verification-metadata.xml` (SHA-256) geprüft.

Nach einem Versions-Update die Prüfsummen neu schreiben und den Diff ansehen:

```bash
./gradlew --write-verification-metadata sha256 build
```

## Starten

```bash
java -jar build/libs/nieserverwaltung.jar
```

Optionale Argumente (sonst keine Konfiguration):

| Argument | Standard | Bedeutung |
| --- | --- | --- |
| `--port <zahl>` | `8080` | Port |
| `--host <adresse>` | `0.0.0.0` | Bind-Adresse; hinter einem Reverse-Proxy `127.0.0.1` |
| `--data-dir <pfad>` | `./data` | Datenverzeichnis (SQLite-Datei und Avatare), wird angelegt |

Beim ersten Start steht das Initialpasswort für `admin` **einmalig** im Log:

```
=== NIESERVERWALTUNG: Initialpasswort für 'admin': … (bitte sofort ändern) ===
```

Danach: anmelden, Passwort ändern, Einrichtung (Gruppe, Zeitzone, Standort, Büro), Vereidigung, dann in der Verwaltung (Dienstausweis → Verwaltung) die Accounts der anderen anlegen.

## Betrieb als systemd-Dienst

```ini
# /etc/systemd/system/nieserverwaltung.service
[Unit]
Description=Offizielle Nieserverwaltung
After=network.target

[Service]
User=niesen
Group=niesen
WorkingDirectory=/opt/nieserverwaltung
ExecStart=/usr/lib/jvm/java-25-amazon-corretto/bin/java -jar /opt/nieserverwaltung/nieserverwaltung.jar --host 127.0.0.1 --port 8080 --data-dir /var/lib/nieserverwaltung
Restart=on-failure
NoNewPrivileges=true
ProtectSystem=strict
ReadWritePaths=/var/lib/nieserverwaltung
PrivateTmp=true

[Install]
WantedBy=multi-user.target
```

```bash
sudo useradd --system --home /var/lib/nieserverwaltung niesen
sudo install -d -o niesen -g niesen -m 700 /var/lib/nieserverwaltung
sudo systemctl enable --now nieserverwaltung
journalctl -u nieserverwaltung   # dort steht beim ersten Start das Initialpasswort
```

HTTPS übernimmt ein vorgeschalteter Reverse-Proxy (z. B. Caddy oder nginx). Er muss `X-Forwarded-Proto` und `X-Forwarded-Host` setzen; dann bekommt das Session-Cookie automatisch das `Secure`-Flag. Für Live-Updates (Server-Sent Events auf `/ereignisse`) im Proxy das Puffern abschalten (nginx: `proxy_buffering off;`).

## Backup

Das Datenverzeichnis sichern. Die Datenbank im laufenden Betrieb konsistent kopieren:

```bash
sqlite3 /var/lib/nieserverwaltung/nieserverwaltung.db ".backup '/backup/niesen-$(date +%F).db'"
```

Dazu den Ordner `avatare/`. Datenverzeichnis und Datenbank sind nur für den Dienst-Benutzer lesbar (`700`/`600`) zu halten.

## Entwicklung

- Code: `src/main/kotlin/nieserverwaltung` (`domain` = reine Spiellogik, `service` = Datenbank-Logik, `web` = Ktor-Routen und HTML).
- Schema: `src/main/resources/db/migration`, neue Dateien `V002__….sql` usw. in `Migrator.FILES` hinten anhängen; eingespielte Dateien nie ändern.
- Fremddateien (htmx, Comic Neue): `src/main/resources/static/vendor/VENDOR.md`.
- Lokal starten: `java -jar build/libs/nieserverwaltung.jar --port 8085 --data-dir dev-data`.

Der Quellcode darf jederzeit von jedem Mitspieler eingesehen werden (§11.1.1).
