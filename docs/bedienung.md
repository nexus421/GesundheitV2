# Bedienung

## Erster Login und Vereidigung

Wer einen Account bekommt, meldet sich mit Benutzername und Startpasswort an und legt sofort ein eigenes Passwort
fest. Danach folgt die Vereidigung, ohne sie ist keine andere Seite erreichbar:

1. Antrag auf Zulassung: Anzeigename, Avatar (Nase oder Foto), Arbeitsort, freiwillig der Geburtstag ohne Jahr.
2. Das Regelwerk als Karten. Bei §1 geht es erst nach zwei Sekunden weiter.
3. Zwei Kontrollfragen zum Regelwerk. Weiter geht es erst mit der richtigen Antwort. Wer dabei einmal falsch liegt,
   bekommt dauerhaft den Stempel „NIMMT ES NICHT SO GENAU“ auf den Dienstausweis.
4. Unterschrift im Feld, dann den Schwur-Knopf drei Sekunden gedrückt halten.

Wer abbricht, beginnt beim nächsten Login von vorn. Am Ende steht der Dienstausweis mit Ausweisnummer.

Die erste Person ist die Amtsleitung (`admin`). Sie richtet vor ihrer Vereidigung die Behörde ein: Gruppenname,
Zeitzone, erster Standort und erstes Büro.

## Heute

Eine Kachel pro Mitstreiter, sortiert nach heutigen Punkten.

- Tippen meldet einen Nieser dieser Person, auch den eigenen.
- Lange drücken (600 ms) meldet einen Doppel- oder Mehrfachnieser (§3.4.1). Er zählt als ein Nieser und gibt einen Stempel, sobald
  er bezeugt ist. Jede Kachel zeigt den Stand der Stempelkarte, etwa „Karte 3/5“.
- Nach dem Melden erscheint die Meldung mit dem Namen in großer Schrift und dem Aktenzeichen. 30 Sekunden lang kann
  die meldende Person den Nieser rückgängig machen. So fällt ein Fehltipp sofort auf.
- Wer sich selbst meldet, sieht oben „Ihr Nieser wartet auf einen Zeugen“ mit dem Knopf „Zurückziehen“. Solange
  niemand „Gesundheit!“ gedrückt hat, lässt sich der Nieser bis Mitternacht zurückziehen. Er zählt dann nicht, bleibt
  aber als „zurückgezogen“ im Protokoll stehen. Ist er bezeugt, geht eine Korrektur nur noch per Einspruch.
- Jede Kachel zeigt unter dem Namen den Dienstgrad (siehe Personal und Akten).
- Unter den Kacheln steht die eigene Stempelkarte. Ist eine Karte voll, erscheint „Karte einlösen“. Das gibt einen
  zusätzlichen Nieser für heute, ohne Faktor und ohne Taschentuch (§3.4.2). Es geht nur mit Arbeitsort und mit
  mindestens einem eigenen gültigen Nieser am selben Tag. Mehrere Karten an einem Tag sind erlaubt. Die Kachel zeigt
  danach für alle „+1 Karte“.
- Stempel und Karten verfallen am Jahresende. Die Zahl der Stempel pro Karte stellt der Betrieb ein (Standard 5).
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
„Gesundheit!“. Bestätigen geht bis Mitternacht, danach verfällt er. Die Karte zeigt den Arbeitsort beim Melden. Nach
ihm richtet sich die Zeugenfrage, auch wenn die Person inzwischen den Ort gewechselt hat.

Die App prüft weder die 3-Sekunden-Regel noch die Arbeitszeit (§3.4, §3.5). Dafür gibt es §1 und den Einspruch.

## Punkte und Tagesabschluss

Punkte = gültige Nieser (Doppelnieser zählt einfach), bei Taschentuch-Status halbiert, dann mal Faktor: dreifach an
einem Freitag, dem 13., doppelt am eigenen Geburtstag, beides zusammen sechsfach. Dazu kommen eingelöste
Stempelkarten (+1 je Karte) und Punkte aus Sabotage-Anzeigen (+1 oder −1), beides ohne Faktor. Tagsüber ist der Stand vorläufig, unbestätigte Nieser zählen nicht.

Nach Mitternacht wird der Tag abgeschlossen, sobald keine Anträge zu ihm mehr offen sind, spätestens um 12 Uhr. Wer
die meisten Punkte hat (mehr als null), wird „Nieser des Tages“ und trägt bis zum nächsten Abschluss die Krone. Jeder
fünfte Tagessieg im Jahr bringt das Abzeichen „Nieser der Woche“, jede vierte Woche „Nieser des Monats“ (§8.2).

## Akten: Anträge und Abstimmungen

Unter Akten stehen offene Anträge, das Protokoll des Tages und die Urteile. Offene Anträge erscheinen auch oben auf
Heute.

- Oben stehen als Karten nur die Anträge, die auf die eigene Stimme warten, mit Frist, Fortschritt und den Knöpfen Ja
  und Nein.
- Darunter folgen unter „Läuft noch“ die übrigen offenen Anträge als Zeilen. Ein Tipp klappt die Einzelheiten auf.
- Neue Anträge stellt man über den Knopf „Antrag stellen“ neben der Überschrift. Ein Einspruch gegen einen Nieser
  steht im Protokoll beim jeweiligen Nieser.
- Urteile stehen als kurze Zeilen mit Stempel. Aufgeklappt zeigen sie alle Stimmen und den Link „Bescheid ansehen“.
- Der Bescheid ist das Urteil als Schriftstück: Aktenzeichen, Datum, Adressat, Tenor, Rechtsfolge, Gründe mit dem
  Stimmergebnis und eine Rechtsbehelfsbelehrung. Er lässt sich wie die Urkunde drucken. Das Amtsblatt verlinkt ihn
  ebenfalls.

| Antrag | Wer stellt | Entscheidung | Folge |
|---|---|---|---|
| Einspruch gegen einen Nieser (§4.3) | alle, im Protokoll beim Nieser | Mehrheit, Gleichstand: der Nieser zählt | Nieser gestrichen, ein Doppelnieser verliert seinen Stempel |
| Taschentuch-Status (§4.4) | alle, auch für sich selbst | Mehrheit, Gleichstand: abgelehnt | nur jeder zweite Nieser zählt, für den ganzen Tag |
| Anzeige Nies-Sabotage (§5.1) | nur die geschädigte Person | Mehrheit, Gleichstand: abgelehnt | Geschädigte +1, Beschuldigte −1 |
| Anzeige Betrug (§5.2) | alle | alle Stimmberechtigten Ja | Ausschluss für 1 bis 30 Tage |
| Neue Regel (§9) | alle | alle Stimmberechtigten Ja, 14 Tage | neuer Paragraph ab §14, neue Fassung |

- Stimmberechtigt sind alle aktiven Mitstreiter außer der betroffenen Person, festgehalten beim Stellen des Antrags.
  Es braucht mindestens zwei Stimmen.
- Jeder sieht, wer noch nicht abgestimmt hat. Wie jemand gestimmt hat, steht erst im Urteil.
- Anträge zu einem Tag laufen bis 12 Uhr am Folgetag, sie enden früher, sobald das Ergebnis feststeht.
- Die Ja-Stimme zu einer neuen Regel ist die Unterschrift unter die neue Fassung: den Knopf drei Sekunden halten.
- Bei einem knappen Urteil schlägt die App vor, daraus eine Regel zu machen.
- Wer ausgeschlossen ist, kann nicht gemeldet werden, darf aber weiter melden, bezeugen und abstimmen.

## Amtsblatt, Ruhmeshalle, Nieser des Jahres

Mit jedem Tagesabschluss erscheint eine Ausgabe des Amtsblatts: Schlagzeile, Nieser des Tages, Top 3, Urteile mit
Link zum Bescheid, neue Abzeichen, Beförderungen, Dienstjubiläen, Neuzugänge und neue Fassungen.

Die Ruhmeshalle zeigt die Jahresrangliste (Tagessiege, dann Punkte), die Abzeichen, Kuriositäten wie die häufigste
Nies-Stunde oder den Zeugen des Jahres und die Vorjahre.

Der Nieser des Jahres steht fest, sobald niemand ihn mehr einholen kann, spätestens am 31.12. (bei Gleichstand alle
Gleichplatzierten). Dann gibt es die Urkunde: zum Drucken (A4 quer), als SVG und als PNG, mit Dienstsiegel und ohne
Unterschrift gültig.

## Neue Fassung des Regelwerks

Ändern sich bestehende Paragraphen (eine neue Hauptfassung, kommt mit einem Update), unterschreibt jede Person beim
nächsten Login neu: Regelwerk lesen, unterschreiben, Schwur-Knopf halten.

Jedes kleine „§“ in der App springt zur zugehörigen Regel.

## Dienstausweis und Gesundheits-Ausweis

Über den Avatar oben rechts: der eigene Gesundheits-Ausweis, Laufbahn, Personalien und Statistik, darunter Anzeigename,
Avatar, Passwort, „Überall abmelden“ und Abmelden. Den Geburtstag ändert nur die Amtsleitung.

Der Gesundheits-Ausweis sieht aus wie ein Personalausweis im Scheckkartenformat, ist aber sofort als Spaß zu erkennen
(Ortsschild-Gelb, eigenes Dienstsiegel, „Kein amtliches Dokument“).

- Vorderseite: Lichtbild (Foto oder Nase), Anzeigename, Ehrentitel der Amtsleitung, Dienstgrad, Vereidigungsdatum,
  „Gültig bis: Nächste Hauptfassung“, Nasenform, Augenfarbe, Fassung, die echte Unterschrift aus der Vereidigung.
- Rückseite: Arbeitsort, besondere Kennzeichen aus der Statistik, Auszeichnungen, Vermerke als Stempel und eine
  maschinenlesbare Zone mit echten Prüfziffern.
- „Drucken“ öffnet eine Seite mit beiden Seiten in Originalgröße (85,6 × 54 mm) für A4 quer. Im Druckdialog die
  tatsächliche Größe wählen, ausschneiden, in der Mitte falten.
- „Vorderseite als PNG“ und „Rückseite als PNG“ speichern die Seiten als Bild.
- Wer eine neue Hauptfassung noch nicht unterschrieben hat, trägt den Stempel „ABGELAUFEN“. Gesperrte Accounts tragen
  „RUHEND“.

## Personal und Akten

Das Personalverzeichnis liegt in der Ruhmeshalle (Knopf „Personalverzeichnis“) und auf dem eigenen Dienstausweis.
Jeder Name in Ruhmeshalle, Amtsblatt, Protokoll, Bescheid und Unterschriftenliste führt zur Akte der Person.

Die Akte zeigt den Gesundheits-Ausweis der Person mit Druck und PNG, die Laufbahn mit Fortschritt zum nächsten
Dienstgrad, die Personalien und eine kleine Statistik: Tagessiege, Abzeichen, Doppelnieser, Bestätigungen als Zeuge,
Lieblingsstunde, Einsprüche und zurückgezogene Nieser. Der Geburtstag steht nirgends.

Der Dienstgrad richtet sich nach allen gültigen Niesern seit der Vereidigung und beginnt zum Jahreswechsel nicht neu:

| Gültige Nieser | Dienstgrad |
|---|---|
| 0 | Niesanwärter |
| 1 | Nieser auf Probe |
| 10 | Niesassistent |
| 25 | Niessekretär |
| 50 | Oberniessekretär |
| 100 | Niesinspektor |
| 200 | Oberniesrat |
| 400 | Regierungsniesdirektor |
| 750 | Ministerialniesdirigent |

Die Amtsleitung führt zusätzlich den Ehrentitel „Schnupfkanzler“. Beförderungen meldet das Amtsblatt am Tag danach,
ebenso jedes volle Dienstjahr seit der Vereidigung. Ab dem ersten Jahr steht „n JAHRE IM DIENST“ auf dem Ausweis.

## Verwaltung (Amtsleitung)

Über Dienstausweis, Verwaltung:

- Accounts anlegen (ohne Startpasswort wird eines erzeugt und einmal angezeigt), sperren, entsperren, löschen,
  Passwort zurücksetzen, Geburtstag setzen, Admin-Rolle geben oder nehmen, den Vermerk „Nimmt es nicht so genau“
  löschen. Mindestens ein aktiver Admin bleibt immer.
- Gelöschte Accounts werden anonymisiert, ihre Nieser und Siege bleiben als „Ehemalige(r) Mitstreiter(in) #n“.
- Standorte und Büros anlegen und umbenennen. Löschen geht nur, wenn niemand dort arbeitet und keine Nieser darauf
  verweisen.
- Gruppenname und Zeitzone.

Beim Spielen hat die Amtsleitung keine Sonderrechte.

[Zurück zur README](../README.md)
