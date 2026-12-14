# Sicherheit

Die Nieserverwaltung ist ein Spaßprojekt, der Grundschutz ist trotzdem vollständig (SPEC 10.5). Was sie schützt:

## Anmeldung und Sitzungen

- Passwörter mit Argon2id (Bouncy Castle, 19 MiB, 2 Durchläufe), im PHC-Format, mit Neuberechnung bei schwächeren
  Werten. Mindestlänge 8.
- Login-Bremse: 5 Fehlversuche je Benutzername in 15 Minuten sperren diesen Namen 15 Minuten. Je IP gilt eine Grenze
  von 30, damit eine Person nicht das ganze Büro hinter einer gemeinsamen IP aussperrt. Unbekannte Namen kosten
  dieselbe Rechenzeit wie bekannte.
- Session-Token mit 256 Bit, in der Datenbank nur als SHA-256-Hash. Cookie `HttpOnly`, `SameSite=Lax`, `Secure`
  hinter HTTPS. Passwortwechsel, Reset, Sperren und Löschen beenden die Sitzungen der Person.
- Das Initialpasswort steht nur einmal im Log, gespeichert wird nur sein Hash.

## Anfragen

- Jede ändernde Anfrage braucht einen passenden `Origin` (sonst `Referer`) und das CSRF-Token der Sitzung.
- Rechte werden auf dem Server geprüft: Rolle, Status, Vereidigung, Fristen, nur die meldende Person darf rückgängig
  machen, nur die selbst meldende Person darf eine unbestätigte Selbstmeldung zurückziehen. Zurückziehen und Bezeugen
  prüfen den Zustand in derselben Schreibtransaktion, ein gleichzeitiges „Gesundheit!“ kann also nicht verloren gehen.
- Content Security Policy ohne Inline-Skripte und Inline-Styles, dazu `X-Content-Type-Options`, `X-Frame-Options`
  und `Referrer-Policy: same-origin`.
- Alle Texte werden von kotlinx.html escaped. SVG-Platzhalter und alle Texte im Gesundheits-Ausweis werden XML-escaped.
- Der Ausweis als SVG hat eine eigene CSP (`default-src 'none'`, nur eingebettete Styles, Schriften und Bilder als
  `data:`). Avatar und Unterschrift werden nur für eingeloggte, vereidigte Personen eingebettet, wie bei
  `/avatar` und `/unterschrift`.

## Uploads und Daten

- Avatare nur JPEG oder PNG, an den ersten Bytes erkannt, höchstens 5 MB und 4000x4000 Pixel, Maße werden vor dem
  Dekodieren geprüft. Gespeichert wird ein neu kodiertes 256x256-JPEG ohne Metadaten. Unterschriften werden ebenso
  geprüft und neu kodiert.
- Geburtstag nur Tag und Monat, er steht weder in der Akte noch auf dem Ausweis. Gelöschte Accounts werden
  anonymisiert, Fotos und Unterschriften gelöscht, sie haben keine Akte mehr.
- Logs enthalten keine Passwörter, Tokens oder Geburtstage.

## Was der Betreiber tun sollte

- Nur hinter HTTPS betreiben und `--host 127.0.0.1` setzen, wenn ein Proxy davor sitzt. Ohne Proxy kann jeder die
  `X-Forwarded-*`-Header selbst setzen und so die IP-Grenze der Login-Bremse umgehen.
- Das Initialpasswort sofort ändern.
- Datenverzeichnis nur für den Dienst lesbar halten (die mitgelieferte systemd-Unit erledigt das).
- Regelmäßig Backups machen und Updates einspielen.

Sicherheitslücken bitte nicht als öffentliches Issue melden, sondern über die Sicherheitsmeldung des Repositorys
(Security, Report a vulnerability).

[Zurück zur README](../README.md)
