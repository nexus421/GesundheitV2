# Bedienung

## Erster Login und Vereidigung

Wer einen Account bekommt, meldet sich mit Benutzername und Startpasswort an und legt sofort ein eigenes Passwort
fest. Danach folgt die Vereidigung, ohne sie ist keine andere Seite erreichbar:

1. Antrag auf Zulassung: Anzeigename, Avatar (Nase oder Foto), Arbeitsort, freiwillig der Geburtstag ohne Jahr.
2. Das Regelwerk als Karten. Bei §1 geht es erst nach zwei Sekunden weiter.
3. Die Kontrollfrage.
4. Unterschrift im Feld, dann den Schwur-Knopf drei Sekunden gedrückt halten.

Wer abbricht, beginnt beim nächsten Login von vorn. Am Ende steht der Dienstausweis mit Ausweisnummer.

Die erste Person ist die Amtsleitung (`admin`). Sie richtet vor ihrer Vereidigung die Behörde ein: Gruppenname,
Zeitzone, erster Standort und erstes Büro.

## Heute

Eine Kachel pro Mitstreiter, sortiert nach heutigen Punkten.

- Tippen meldet einen Nieser dieser Person, auch den eigenen.
- Lange drücken (600 ms) meldet einen Doppelnieser. Pro Person und Tag gibt es einen Joker (§3.4.1). Ist er
  verbraucht, ist „2×“ grau und es wird ein einfacher Nieser verbucht.
- Nach dem Melden erscheint die Meldung mit Aktenzeichen. Zehn Sekunden lang kann die meldende Person ihn rückgängig
  machen, ein verbrauchter Joker kommt dabei zurück.
- Oben rechts wird der Arbeitsort umgeschaltet: ein Büro oder Home-Office.

Die Seite aktualisiert sich bei allen offenen Geräten von selbst.

## Zeugen

Jeder Nieser braucht einen Zeugen (§3.3, §12). Wer für jemand anderen meldet, ist automatisch Zeuge. Die App fragt
je nach Arbeitsorten nach der passenden Aussage:

| Niesende Person | Zeuge                           | Rückfrage                                                                  |
|-----------------|---------------------------------|----------------------------------------------------------------------------|
| Büro X          | Büro X                          | keine, wird sofort verbucht                                                |
| Büro X          | anderes Büro am selben Standort | „Aus dem Nachbarbüro gehört“ oder „Im Call dabei oder Beweisvideo gesehen“ |
| Büro X          | anderer Standort                | „Im Call dabei oder Beweisvideo gesehen“                                   |
| Home-Office     | beliebig                        | „Im Call dabei oder Beweisvideo gesehen“                                   |
| Büro X          | Home-Office                     | „Im Call dabei oder Beweisvideo gesehen“                                   |

Wer sich selbst meldet, wartet auf einen Zeugen: der Nieser steht bei allen anderen oben mit dem Knopf
„Gesundheit!“. Bestätigen geht bis Mitternacht, danach verfällt er.

Die App prüft weder die 3-Sekunden-Regel noch die Arbeitszeit (§3.4, §3.5). Dafür gibt es §1 und den Einspruch.

## Punkte und Tagesabschluss

Punkte = gültige Nieser (Doppelnieser zählt zwei), bei Taschentuch-Status halbiert, dann mal Faktor (Freitag, der

13. dreifach, Geburtstag doppelt, beides sechsfach). Tagsüber ist der Stand vorläufig, unbestätigte Nieser zählen
    nicht.

Nach Mitternacht wird der Tag abgeschlossen, sobald keine Anträge zu ihm mehr offen sind, spätestens um 12 Uhr. Wer
die meisten Punkte hat (mehr als null), wird „Nieser des Tages“ und trägt bis zum nächsten Abschluss die Krone.

Jedes kleine „§“ in der App springt zur zugehörigen Regel.

## Dienstausweis

Über den Avatar oben rechts: Ausweis, Anzeigename, Avatar, Passwort, „Überall abmelden“ und Abmelden. Den Geburtstag
ändert nur die Amtsleitung.

## Verwaltung (Amtsleitung)

Über Dienstausweis, Verwaltung:

- Accounts anlegen (ohne Startpasswort wird eines erzeugt und einmal angezeigt), sperren, entsperren, löschen,
  Passwort zurücksetzen, Geburtstag setzen, Admin-Rolle geben oder nehmen. Mindestens ein aktiver Admin bleibt immer.
- Gelöschte Accounts werden anonymisiert, ihre Nieser und Siege bleiben als „Ehemalige(r) Mitstreiter(in) #n“.
- Standorte und Büros anlegen und umbenennen. Löschen geht nur, wenn niemand dort arbeitet und keine Nieser darauf
  verweisen.
- Gruppenname und Zeitzone.

Beim Spielen hat die Amtsleitung keine Sonderrechte.

[Zurück zur README](../README.md)
