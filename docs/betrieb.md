# Betrieb

## Start

```bash
java -jar nieserverwaltung.jar [--port 8080] [--host 0.0.0.0] [--data-dir ./data] [--stempelkarte 5]
```

| Argument            | Standard  | Bedeutung                                                                |
|---------------------|-----------|--------------------------------------------------------------------------|
| `--port <zahl>`     | `8080`    | Port                                                                     |
| `--host <adresse>`  | `0.0.0.0` | Bind-Adresse, hinter einem Reverse-Proxy `127.0.0.1`                     |
| `--data-dir <pfad>` | `./data`  | Datenverzeichnis mit `nieserverwaltung.db` und `avatare/`, wird angelegt |
| `--stempelkarte <zahl>` | `5` | Stempel pro Stempelkarte (§3.4.1), 1 bis 99. Gilt sofort, auch für laufende Karten, und steht so im Regelwerk |
| `--version`         |           | Version ausgeben                                                         |
| `--help`            |           | Hilfe                                                                    |

Es gibt keine Konfigurationsdatei und keine Umgebungsvariablen. Alles Weitere stellt die Amtsleitung in der
Oberfläche ein. Ungültige Argumente beenden das Programm mit Exit-Code 2.

Beim ersten Start mit leerem Datenverzeichnis steht das Initialpasswort für `admin` einmalig im Log:

```
=== NIESERVERWALTUNG: Initialpasswort für 'admin': … (bitte sofort ändern) ===
```

`GET /healthz` antwortet ohne Anmeldung mit `ok`, für Monitoring und Proxy.

## systemd

Die Unit [deploy/nieserverwaltung.service](../deploy/nieserverwaltung.service) läuft mit einem dynamischen Benutzer
und eigenem, nur für ihn lesbarem Datenverzeichnis `/var/lib/nieserverwaltung`.

```bash
sudo install -D -m 0644 nieserverwaltung.jar /opt/nieserverwaltung/nieserverwaltung.jar
```

```bash
sudo install -m 0644 deploy/nieserverwaltung.service /etc/systemd/system/
```

```bash
sudo systemctl daemon-reload && sudo systemctl enable --now nieserverwaltung
```

```bash
journalctl -u nieserverwaltung | grep Initialpasswort
```

Die Unit erwartet Java unter `/usr/bin/java`, sonst `ExecStart` anpassen.

## Reverse-Proxy und HTTPS

HTTPS übernimmt ein vorgeschalteter Proxy (Caddy, nginx, Zoraxy). Er muss `X-Forwarded-Proto` und `X-Forwarded-Host`
setzen, dann bekommt das Session-Cookie das `Secure`-Flag und die Origin-Prüfung passt. Die Live-Aktualisierung läuft
über Server-Sent Events auf `/ereignisse`, dafür im Proxy das Puffern abschalten. Beispiel nginx:

```nginx
location / {
    proxy_pass http://127.0.0.1:8080;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_set_header X-Forwarded-Host $host;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_buffering off;
    proxy_read_timeout 1h;
}
```

Caddy braucht nur `reverse_proxy 127.0.0.1:8080`, die Header setzt es selbst.

## Backup

Die Datenbank im laufenden Betrieb konsistent sichern, dazu den Ordner `avatare/`:

```bash
sqlite3 /var/lib/nieserverwaltung/nieserverwaltung.db ".backup '/backup/niesen-$(date +%F).db'"
```

Zurückspielen: Dienst stoppen, Datei als `nieserverwaltung.db` ins Datenverzeichnis legen, Dienst starten.

## Update

Neues JAR aus dem Release laden, gegen `nieserverwaltung.jar.sha256` prüfen, austauschen, Dienst neu starten.
Datenbank-Migrationen laufen beim Start von selbst. Vorher ein Backup machen.

```bash
sha256sum -c nieserverwaltung.jar.sha256
```

[Zurück zur README](../README.md)
