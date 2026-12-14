# Gesundheit! Die offizielle Nieserverwaltung (Web-Version)

Umsetzungs-Spezifikation · Stand 29.11.2026 (4. Runde) · Auftraggeber: Marvin Kickner · Ausbaustufen 1 bis 3 umgesetzt

Dieses Dokument ist die vollständige Grundlage für die Umsetzung. Es ist für eine KI oder einen Entwickler geschrieben, die ohne Rückfragen bauen sollen.

- **Verbindlich** ist alles, was hier steht. Das Spielregelwerk steht in `REGELWERK.md` (Version 3.0). Wo diese Spec eine Regel technisch auslegt, gilt die Auslegung hier. Neue Spielregeln stehen nur im Regelwerk, nicht hier.
- **(Annahme)** markiert Details, die hier festgelegt wurden, weil Regelwerk und Gespräch sie offen ließen.
- Alle früher offenen Punkte sind entschieden (Abschnitt 12).
- Sprache der Oberfläche: nur Deutsch.

Paketinhalt: `SPEC.md` (dieses Dokument), `REGELWERK.md`, `assets/` (Schild-Vorlage, Dienstsiegel, Schilder-Bilder, Seiten der alten Druckvorlage), `original/` (Original-PDFs).

---

## 1. Idee und Ton

Die App ist eine augenzwinkernde Behörde: die **Offizielle Nieserverwaltung**. Kollegen zählen, wer am meisten niest. Alles klingt hochoffiziell (Formulare, Stempel, Aktenzeichen, Paragraphen), der Inhalt ist albern. Das Regelwerk wird trotzdem ernst genommen: Regeln sind Regeln.

Grundsätze (Motto KISS):

1. **Ein Tap pro Nieser.** Melden muss schneller gehen als „Gesundheit“ sagen.
2. **Vertrauen vor Kontrolle (§1).** Die App zählt und protokolliert, sie überwacht nicht. Was sie nicht prüfen kann (3-Sekunden-Regel, Arbeitszeit, Staubwischen), regelt die Ehre; Streit wird per Abstimmung gelöst.
3. **Das Regelwerk ist Daten.** Jede Automatik zeigt ein kleines §-Zeichen, das zur Regel springt.
4. **Nichts vorab konfigurieren.** JAR starten (Port und Datenverzeichnis optional als Argumente), alles andere passiert in der Oberfläche.

Ton: trockener Amtsdeutsch-Humor. Stempel-Animationen („VERBUCHT“, „VEREIDIGT“, „STATTGEGEBEN“, „ABGELEHNT“), kleine zufällige Amtssprüche. Beispiele für Sprüche stehen in Anhang B; die Liste darf erweitert werden.

Hintergrund: Es gab eine Android-App (2021, offline, „Nieser des Tages“, Jahressieger, Statistik, Regelwerk in der App). Der Code ist verloren. Diese Web-Version ersetzt sie vollständig. Keine Datenübernahme.

---

## 2. Begriffe

| Begriff | Bedeutung |
| --- | --- |
| Installation | Ein laufender Server mit einer Datenbank. **Eine Installation = eine Gruppe.** |
| Gruppe | Die Spielgemeinschaft (Firma/Team). |
| Standort | Ein Ort oder Gebäude der Gruppe (z. B. „Hamburg“), vom Admin angelegt. Hat ein oder mehrere Büros. |
| Büro | Ein Raum an einem Standort (z. B. „Büro 2.14“), vom Admin angelegt. |
| Arbeitsort | Pro Person: ein Büro oder „Home-Office“. Die App merkt sich den letzten Wert. |
| Mitstreiter | Ein Account, der vereidigt ist (Regelwerk unterschrieben). Nur Mitstreiter spielen. |
| Amtsleitung | Rolle Admin. Spielt ganz normal mit, hat zusätzlich Verwaltungsrechte. |
| Nieser-Tag | Kalendertag 00:00 bis 24:00 in der Zeitzone der Gruppe (Standard `Europe/Berlin`), §7. |
| Tagesabschluss | Auswertung eines Nieser-Tages, sobald alle Anträge dazu entschieden sind, spätestens um 12:00 des Folgetages (§7, §13.5). |
| Nieser | Ein gemeldetes Niesen einer Person. Ein Doppelnieser ist ein markierter Nieser, er zählt einfach und gibt einen Stempel. |
| Stempelkarte | Sammelt die Stempel aus gültigen Doppelniesern eines Jahres. Eine volle Karte wird gegen einen zusätzlichen Nieser eingelöst (§3.4, Abschnitt 5.6). |
| Zeuge | Die zweite Person, die den Nieser bestätigt (§3.3, §12). |
| Antrag | Alles, worüber abgestimmt wird: Einspruch, Taschentuch-Status, Anzeige Sabotage, Anzeige Betrug, Regelantrag. |
| Feste Werte | Die Zahlen des Regelwerks, die die App automatisch anwendet (Abschnitt 6.4). Nicht per Antrag änderbar. |
| Ehrenregel | Eine per Regelantrag beschlossene neue Regel (ab §14). Die App prüft sie nicht; sie wird über §1 und Einsprüche durchgesetzt (§11.5). |
| Hauptfassung / Unterfassung | Regelwerks-Version `3.0` bzw. `2.1` (Abschnitt 6.3). |
| Amtsblatt | Automatische Tageszusammenfassung, erscheint mit dem Tagesabschluss. |
| Dienstgrad | Stufe der Laufbahn nach allen gültigen Niesern seit der Vereidigung (Abschnitt 5.11). Die Amtsleitung führt zusätzlich den Ehrentitel „Schnupfkanzler“. |
| Gesundheits-Ausweis | Der Dienstausweis als Karte im Scheckkartenformat, zum Drucken und als Bild (Abschnitt 7.1). |
| Akte | Personalakte einer Person: Ausweis, Laufbahn, Personalien, Statistik. Für alle Mitstreiter sichtbar. |
| Bescheid | Ein entschiedener Antrag als druckbares Schriftstück. |

---

## 3. Einrichtung und Accounts

### 3.1 Erster Start (Zero-Config)

1. Server startet. Existiert keine Datenbank, wird sie angelegt (SQLite-Datei im Datenverzeichnis, 10.3).
2. Der Server legt den Account `admin` mit Rolle Admin an, erzeugt ein zufälliges Initialpasswort (16 Zeichen, alphanumerisch, aus `SecureRandom`) und schreibt es **einmalig** gut sichtbar ins Log (stdout), z. B.:
   `=== NIESERVERWALTUNG: Initialpasswort für 'admin': Xy7... (bitte sofort ändern) ===`
   Gespeichert wird nur der Argon2id-Hash (10.4).
3. Erster Login als `admin`: Pflicht-Passwortwechsel. Danach Einrichtungsassistent: Gruppenname, Zeitzone (Vorauswahl `Europe/Berlin`), mindestens ein Standort mit mindestens einem Büro. Der Admin darf seinen Benutzernamen dabei ändern.
4. Danach durchläuft der Admin selbst die Vereidigung (Abschnitt 4) und ist damit der erste Mitstreiter.
5. Danach legt er im Verwaltungsbereich die Accounts der anderen an.

Optionale Start-Argumente, sonst nichts: `--port` (Standard 8080), `--host`, `--data-dir` (Standard `./data`), `--stempelkarte` (Standard 5), siehe 10.3. Kein Mailversand, keine externen Dienste.

Gibt es nur einen Standort, zeigt die Oberfläche Standorte nirgends an (nur im Verwaltungsbereich).

### 3.2 Accounts und Login

- Login mit Benutzername + Passwort. Passwörter mit Argon2id gehasht (10.4), Mindestlänge 8.
- Der Admin legt Accounts an: Benutzername + Startpasswort. Beim ersten Login: Pflicht-Passwortwechsel, dann Pflicht-Vereidigung.
- Session-Cookie, Laufzeit 180 Tage, damit man auf dem Handy eingeloggt bleibt. Details in 10.5.
- Spieler können selbst nur ändern: Passwort, Anzeigename, Avatar, Arbeitsort. **Nicht** den Geburtstag.

### 3.3 Admin-Rechte (Amtsleitung)

Nur Admins können:

- Accounts erstellen, sperren, entsperren, löschen.
- Passwort zurücksetzen (neues Startpasswort setzen, Nutzer muss es beim nächsten Login ändern).
- Geburtstag eines Nutzers setzen, ändern oder entfernen.
- Standorte und Büros anlegen, umbenennen, löschen (löschen nur, wenn niemand dort als Arbeitsort eingetragen ist und keine Nieser darauf verweisen; ein Standort nur ohne Büros; sonst nur umbenennen).
- Gruppenname und Zeitzone ändern. Die Zeitzone wirkt nur auf neue Nieser; bereits gespeicherte Tag-Zuordnungen bleiben (Annahme).
- Anderen die Admin-Rolle geben oder nehmen. Mehrere Admins sind möglich; es muss immer mindestens ein aktiver Admin bleiben (die App verweigert das Sperren, Löschen oder Herabstufen des letzten).

Beim Spielen hat die Amtsleitung **keine** Sonderrechte: Ihre Nieser und Stimmen zählen wie alle anderen. Admins können keine Nieser, Punkte oder Abstimmungen bearbeiten.

**Gesperrter Account:** kann sich nicht einloggen (alle Sessions werden beendet), erscheint nicht mehr auf dem Heute-Screen, ist nicht stimmberechtigt und zählt bei Einstimmigkeit nicht mit. Bisherige Nieser, Siege und Abzeichen bleiben sichtbar. Laufende Anträge, in denen die Person betroffen ist, laufen normal weiter.

**Gelöschter Account:** wird anonymisiert („Ehemalige(r) Mitstreiter(in) #n“, Avatar neutral; Login-Daten, Sessions, Geburtstag, Avatar-Foto und Unterschriftsbilder gelöscht). Seine Nieser, Siege und Abzeichen bleiben anonym in Statistik und Ruhmeshalle, damit vergangene Tagessiege anderer stimmen.

---

## 4. Vereidigung (Onboarding)

Pflicht beim ersten Login, nach dem Passwortwechsel. Vorher ist keine andere Seite erreichbar (jede Anfrage leitet dorthin um). Wird sie abgebrochen (Tab geschlossen, Logout), **startet sie beim nächsten Login komplett von vorn**. Zwischenstände werden nicht gespeichert, gespeichert wird alles erst im letzten Schritt.

Schritte:

1. **„Antrag auf Zulassung zum Niesbetrieb“.** Felder:
   - Anzeigename (Pflicht, 2 bis 30 Zeichen, eindeutig in der Gruppe).
   - Avatar: Foto hochladen (JPEG/PNG, max. 5 MB, Server skaliert auf 256x256 und speichert als JPEG, siehe 10.5) oder einer von 10 gezeichneten Nasen-Avataren (SVG, beim Bau zu erstellen).
   - Arbeitsort: Auswahl aus den Büros (bei mehreren Standorten mit Standort im Namen, z. B. „Büro 2.14 (Hamburg)“) oder „Home-Office“ (Pflicht).
   - Geburtstag (freiwillig, nur Tag und Monat, kein Jahr). Hinweistext: „Für den Geburtstagsbonus (§6.4). Keine Angabe = kein Bonus. Ändern kann es später nur die Amtsleitung.“
   - Darunter ein winziges, absurd langes Kleingedrucktes als Gag (Anhang B).
2. **Das Regelwerk.** Die Paragraphen der aktuellen Fassung (inkl. Ehrenregeln) als Karten zum Durchwischen (oder Weiter-Knopf). Wer schneller als 1 Sekunde pro Karte weiterklickt, bekommt den Stempel „GELESEN?! NA GUT.“ (nur Gag, kein Zwang). Die Karte §1 lässt sich erst nach 2 Sekunden weiterklicken.
3. **Die Kontrollfragen.** Zwei zufällige Fragen aus einem Pool von vier (`domain/Quiz.kt`, Anhang B), je drei Antworten in zufälliger Reihenfolge. Weiter geht es erst, wenn beide richtig beantwortet sind. Eine falsche Antwort wird durchgestrichen und gesperrt, dazu „Falsch. Lesen Sie §… nochmal.“ Wer mindestens einmal falsch lag, bekommt dauerhaft den Stempel „NIMMT ES NICHT SO GENAU“ auf dem Dienstausweis (`app_user.careless`). Nur die Amtsleitung kann ihn in der Verwaltung löschen. Die Prüfung läuft im Browser, das Formular meldet den Vermerk mit (§1 genügt). Die Fragen kommen nur bei der ersten Vereidigung, nicht bei einer neuen Hauptfassung.
4. **Die Unterschrift.** Unterschriftsfeld (Canvas, Finger oder Maus), darf nicht leer sein. Danach Knopf „Ich schwöre beim Spirit of the Game“, der **3 Sekunden gedrückt gehalten** werden muss (Fortschrittsring). Loslassen vorher: „Das war ein Doppelnieser. Nochmal.“
5. **Der Dienstausweis.** Stempel „VEREIDIGT“-Animation, Anzeige der Vorderseite des Gesundheits-Ausweises (7.1): Avatar, Anzeigename, Ausweisnummer (fortlaufend, z. B. `NV-0007`), Datum, Regelwerks-Version. Eintrag im Amtsblatt: „Neuzugang vereidigt: Name“.

Gespeichert wird: Profil, Unterschrift (PNG der Canvas-Zeichnung) mit Zeitstempel und Regelwerks-Version. Die Unterschriftenliste im Regelwerk-Screen wird daraus erzeugt.

**Neue Hauptfassung:** Erscheint mit einem App-Update eine neue Hauptfassung (6.3), durchläuft jeder Mitstreiter beim nächsten Login eine verkürzte Vereidigung: Liste der geänderten Paragraphen, Unterschrift, Schwur-Knopf. Bis dahin ist keine andere Seite erreichbar.

---

## 5. Spielmechanik

### 5.1 Arbeitsort

- Jede Person hat einen Arbeitsort: Büro-ID oder `HOME_OFFICE`. Gesetzt bei der Vereidigung, änderbar jederzeit mit einem Tap oben auf dem Heute-Screen. Kein Ein- oder Ausstempeln.
- Beim Melden eines Niesers werden die aktuellen Arbeitsorte der niesenden und der meldenden Person in den Nieser kopiert (Snapshot), ebenso beim Bestätigen der Arbeitsort des Zeugen.

### 5.2 Nieser melden

- Heute-Screen zeigt eine Kachel pro aktivem Mitstreiter (Avatar, Name, Büro-Kürzel, heutiger Punktestand, Symbole: Krone, Stempelkarte, Taschentuch, Katze, Geburtstagstorte, Ausschluss-Siegel).
- **Tap auf eine Kachel** = Nieser dieser Person melden. **Jeder darf für jeden melden**, auch für sich selbst.
- **Langes Drücken (≥ 600 ms)** = Doppel- oder Mehrfachnieser melden (§3.4.1), ein Stempel unabhängig von der Anzahl. Er zählt als ein Nieser und gibt, sobald er gültig ist, einen Stempel. Kein Tageslimit. Die Kachel zeigt den Stand der Stempelkarte („Karte 3/5“).
- Rückmeldung: Stempel „VERBUCHT“ auf der Kachel, Toast mit Aktenzeichen (`JJJJ/laufende Nummer`, z. B. `2026/0815`) und zufälligem Amtsspruch.
- **Rückgängig:** 30 Sekunden lang zeigt der Toast „Rückgängig“, dazu groß den Namen der gemeldeten Person, damit ein Fehltipp sofort auffällt. Nur die meldende Person kann das. Der Nieser wird dann endgültig gelöscht (ein Doppelnieser mit seinem Stempel). Danach ist eine Korrektur nur per Einspruch möglich. Einen Bestätigungsdialog vor dem Melden gibt es bewusst nicht (Anhang A, 14.12.2026).
- Nieser können nur für den laufenden Tag gemeldet werden, Zeitstempel = jetzt. Kein Nachtragen für vergangene Tage (§11.3).
- Gesperrte oder nicht vereidigte Personen können weder melden noch gemeldet werden. Für ausgeschlossene Personen (§5.2) ist ihre Kachel gesperrt (Siegel „AUSGESCHLOSSEN“); sie selbst dürfen weiter für andere melden, bezeugen und abstimmen.
- Die App prüft weder die 3-Sekunden-Regel (§3.4) noch die Arbeitszeit (§3.5): Ein Tap ist ein Nieser. Wer zu oft oder in der Pause tippt, riskiert Einspruch. Beim allerersten Melden erscheint einmalig der Hinweis „Gezählt wird nur während der Arbeitszeit. Pausen zählen nicht (§3.5).“

### 5.3 Zeugen (§3.3, §12)

Jeder Nieser hat höchstens einen Zeugen. Eine Bestätigung reicht.

Die Zeugen-Art ergibt sich aus den Arbeitsorten der niesenden Person und des Zeugen:

| Arbeitsort niesend | Arbeitsort Zeuge | Zeugen-Art | Text |
| --- | --- | --- | --- |
| Büro X | Büro X | `SAME_OFFICE` | (keiner nötig) |
| Büro X | anderes Büro am selben Standort | `NEIGHBOR` oder `VIDEO` | Auswahl: „Aus dem Nachbarbüro gehört“ / „Im Call dabei oder Beweisvideo gesehen“ |
| Büro X | Büro an einem anderen Standort | `VIDEO` | „Im Call dabei oder Beweisvideo gesehen“ |
| Home-Office | beliebig | `VIDEO` | „Im Call dabei oder Beweisvideo gesehen“ |
| Büro X | Home-Office | `VIDEO` | „Im Call dabei oder Beweisvideo gesehen“ |

In den Fällen mit Text öffnet der Tap ein kleines Bestätigungs-Popup (ein Tap auf die passende Aussage, dann verbucht).

**Fall A, jemand anderes meldet:** Die meldende Person ist automatisch Zeuge, mit der Aussage aus der Tabelle.

**Fall B, die niesende Person meldet selbst:** Der Nieser ist „unbestätigt“. Er erscheint bei allen anderen ganz oben auf dem Heute-Screen mit großem Knopf „Gesundheit!“. Wer drückt, wählt die passende Aussage und ist damit Zeuge. Wer selbst niest, kann sich nicht bestätigen. Bestätigen geht bis Mitternacht.

Die App prüft die Aussagen nicht technisch. Videos laufen außerhalb der App (Team-Chat o. ä.). Die App speichert keine Videos.

**Wer allein im Büro sitzt**, hat niemanden mit `SAME_OFFICE`; das ergibt sich automatisch aus der Tabelle (dann Nachbarbüro oder Video).

**Unbestätigte Nieser:** Ein Nieser ohne Zeugen bis Mitternacht zählt **nicht** (§3.3, §12). Er bleibt im Protokoll als „verfallen, ohne Zeugen“ sichtbar.

**Zurückziehen:** Eine Selbstmeldung (Fall B) kann die meldende Person jederzeit bis Mitternacht zurückziehen, solange niemand sie bezeugt hat. Knopf „Zurückziehen“ in der eigenen Wartebox auf Heute, mit Rückfrage. Der Nieser bekommt den Status `WITHDRAWN`, zählt nicht, gibt keinen Stempel und bleibt im Protokoll als „zurückgezogen“ stehen. Prüfung und Änderung laufen in einer Schreibtransaktion, ein gleichzeitiges „Gesundheit!“ gewinnt entweder ganz oder gar nicht. Ein bezeugter Nieser lässt sich nicht zurückziehen, dann bleibt nur der Einspruch.

### 5.4 Taschentuch-Status (§4.4)

- Antrag „Taschentuch-Status“ für eine Person und den heutigen Tag, stellen darf jeder Mitstreiter (auch für sich selbst).
- Abstimmung nach Abschnitt 6. Bei Annahme gilt der Status für den ganzen Tag rückwirkend; am nächsten Tag muss er neu beantragt werden.
- Pro Person und Tag ist nur ein offener Antrag möglich. Wurde er abgelehnt, darf am selben Tag ein neuer gestellt werden.
- Wirkung siehe Punkteberechnung.

### 5.5 Sondertage (§6.4)

- **Freitag, der 13.:** Faktor 3 für alle.
- **Geburtstag:** Faktor 2 für die Person, deren Geburtstag (Tag + Monat) heute ist. Geburtstag am 29.02. wird in Nicht-Schaltjahren am 28.02. gefeiert. Ohne hinterlegten Geburtstag kein Bonus.
- Beides am selben Tag: Faktoren werden multipliziert (3 × 2 = 6).
- Auf der Kachel: schwarze Katze am Freitag, dem 13., Torte am Geburtstag. Oben auf dem Heute-Screen ein Hinweisbanner mit §-Link.

### 5.6 Punkteberechnung (verbindlich)

Für Person P am Tag D:

```
gültig(n)   = n gehört zu P und D
              und n wurde nicht rückgängig gemacht
              und n wurde nicht per Einspruch gestrichen
              und n hat einen Zeugen
              und P war an D nicht ausgeschlossen (§5.2)
roh         = Anzahl gültiger Nieser (Doppelnieser zählen einfach)
gezählt     = taschentuch(P,D) ? floor(roh / TASCHENTUCH_TEILER) : roh      // Teiler 2: 7 Nieser -> 3
faktor      = (freitag13(D) ? FREITAG13_FAKTOR : 1) * (geburtstag(P,D) ? GEBURTSTAG_FAKTOR : 1)
sabotage    = (+1 je angenommener Anzeige mit P als Geschädigtem an D)
              (-1 je angenommener Anzeige mit P als Täter an D)
karten      = roh > 0 ? Anzahl der an D eingelösten Stempelkarten von P : 0
tagespunkte = gezählt * faktor + karten + sabotage
```

**Stempelkarte (§3.4):**

```
stempel     = gültige Doppelnieser von P im Kalenderjahr von D (ohne Tage mit Ausschluss)
volle       = floor(stempel / STEMPELKARTE)      // STEMPELKARTE aus --stempelkarte, Standard 5
fortschritt = stempel mod STEMPELKARTE
verfügbar   = max(0, volle - eingelöste Karten von P im Kalenderjahr)
```

- Nichts davon wird gespeichert außer der Einlösung (`stamp_redemption`). Eine Änderung von `--stempelkarte` gilt sofort, auch für die laufende Karte.
- Einlösen (Knopf „Karte einlösen“ unter den Kacheln, mit Rückfrage) geht nur für heute, mit gesetztem Arbeitsort, ohne Ausschluss, mit mindestens einem eigenen gültigen Nieser heute und mit `verfügbar ≥ 1`. Mehrere Karten am selben Tag sind erlaubt.
- Eine eingelöste Karte bleibt eingelöst. Wird danach ein Stempel gestrichen, muss er nachgeholt werden. Ist am Tagesende kein eigener Nieser mehr gültig, zählt die Einlösung an diesem Tag nicht.
- Stempel und Karten zählen je Kalenderjahr und verfallen damit am Jahresende.

- Sabotage-Punkte werden **nicht** mit Faktoren multipliziert und **nicht** halbiert (§6.4).
- Sabotage-Punkte zählen auch an Tagen, an denen P ausgeschlossen ist.
- Tagespunkte können negativ sein.
- Der Punktestand jedes Mitstreiters ist jederzeit sichtbar (§6.2). Tagsüber zeigt die App den vorläufigen Stand (unbestätigte Nieser grau, nicht mitgezählt).
- Die Berechnung ist eine **reine Funktion** aus den gespeicherten Daten und den festen Werten (6.4). Sie muss jederzeit für jeden Tag reproduzierbar sein. Pflicht: Unit-Tests für alle Regeln dieses Abschnitts.

### 5.7 Tagesabschluss (§7, §8.1, §13.5)

- Der Nieser-Tag endet um 24:00 Uhr Gruppenzeit. Danach sind keine Meldungen, Bestätigungen oder neuen Anträge für diesen Tag mehr möglich; unbestätigte Nieser verfallen.
- Offene Anträge zu Tag D laufen bis 12:00 des Folgetages weiter (§13.5). Bis dahin zeigt der Heute-Screen oben zusätzlich „Gestern (vorläufig)“ mit diesen Anträgen.
- **Abschluss von Tag D:** sobald nach Mitternacht kein Antrag zu D mehr offen ist, spätestens um 12:00 von D+1. Ohne offene Anträge also direkt um Mitternacht. Auslöser: Scheduler im Server (minütlich prüfen), plus Nachholen beim Serverstart.
  1. Alle noch offenen Anträge zu D schließen und auswerten (Abschnitt 6).
  2. Tagespunkte aller Mitstreiter berechnen und als `day_result` festschreiben.
  3. **Nieser des Tages:** alle mit der höchsten Punktzahl, sofern diese > 0 ist. Bei 0 oder weniger gibt es keinen Sieger.
  4. Abzeichen vergeben (5.8), Jahressieger prüfen (5.9).
  5. Amtsblatt erzeugen (5.10).
- Der Abschluss ist idempotent (Tabelle `day_closure`).
- Die Krone „Nieser des Tages“ hängt an der Kachel der Sieger vom letzten abgeschlossenen Tag bis zum nächsten Abschluss.

### 5.8 Abzeichen (§8.2)

- Zählung pro Kalenderjahr, Neustart am 1. Januar (§11.4). Angefangene Zähler verfallen (Annahme).
- Bei jedem 5. Tagessieg im Jahr: Abzeichen „Nieser der Woche“.
- Bei jedem 4. „Nieser der Woche“ im Jahr: Abzeichen „Nieser des Monats“.
- Tagessiege bleiben dabei erhalten (nichts wird eingetauscht).

### 5.9 Nieser des Jahres (§8.3)

- Sieger = meiste Tagessiege im Kalenderjahr. Bei Gleichstand am Jahresende: alle Gleichplatzierten (Annahme, analog §8.1).
- **Vorzeitig garantiert**, sobald nach einem Tagesabschluss `siegeErster − siegeZweiter > nochNichtAbgeschlosseneTageImJahr`. Dann schaltet die App die Verleihung frei.
- Verleihung: großes Gesundheits-Schild „Nieser des Jahres“ mit Name, als **Urkunde** zum Ausdrucken (A4 quer, druckoptimiertes CSS) und das Schild als SVG/PNG-Download.
- Die Urkunde trägt **keine Unterschriften**, sondern wie ein Behördenbescheid: Aktenzeichen, Ausstellungsdatum, das Dienstsiegel (`assets/dienstsiegel.svg`) und den Satz „Diese Urkunde wurde maschinell erstellt und ist ohne Unterschrift gültig.“
- Die Ruhmeshalle zeigt alle Vorjahre dauerhaft.

### 5.10 Amtsblatt

Erscheint mit jedem Tagesabschluss. Inhalt aus Vorlagen erzeugt (keine KI, keine externen Dienste):

- Schlagzeile, zusammengesetzt aus Textbausteinen mit Platzhaltern (Anhang B), z. B. „Pollenalarm in {Büro}: {Name} niest sich zum {n}. Tagessieg“.
- Nieser des Tages, Gesamtzahl gültiger Nieser, Top 3.
- Urteile des Tages (Anträge mit Ergebnis).
- Neue Abzeichen, Neuzugänge, neue Regelwerks-Fassung.
- Beförderungen des Tages (5.11): „Name trägt jetzt den Dienstgrad …“.
- Dienstjubiläen: jedes volle Jahr seit der Vereidigung (29.02. in Nicht-Schaltjahren am 28.02.).
- Bei jedem Urteil ein Link zum Bescheid.
- An Tagen ohne Nieser: „Ruhe im Amt. Keine besonderen Vorkommnisse.“

### 5.11 Dienstgrade

Jede Person hat einen Dienstgrad nach der Zahl ihrer gültigen Nieser seit der Vereidigung (bezeugt, nicht gestrichen, nicht an einem Ausschlusstag). Die Zählung beginnt zum Jahreswechsel nicht neu. Streicht ein Einspruch nachträglich Nieser, kann der Dienstgrad auch wieder sinken. Reine Funktion in `domain/Ranks.kt`.

| Ab gültigen Niesern | Dienstgrad |
| --- | --- |
| 0 | Niesanwärter |
| 1 | Nieser auf Probe |
| 10 | Niesassistent |
| 25 | Niessekretär |
| 50 | Oberniessekretär |
| 100 | Niesinspektor |
| 200 | Oberniesrat |
| 400 | Regierungsniesdirektor |
| 750 | Ministerialniesdirigent |

Die Amtsleitung führt zusätzlich zum Dienstgrad den Ehrentitel **„Schnupfkanzler“**. Er bringt beim Spielen keine Sonderrechte. Der Dienstgrad steht auf der Kachel, auf dem Ausweis, in der Akte, im Personalverzeichnis und in der Rangliste der Ruhmeshalle.

---

## 6. Abstimmungen (§13)

### 6.1 Antragsarten

| Art | Regel | Wer stellt | Betroffen (stimmt nicht mit) | Stellen bis | Entscheidung | Folge bei Annahme |
| --- | --- | --- | --- | --- | --- | --- |
| Einspruch gegen einen Nieser | §4.3, §13.3 | jeder Mitstreiter | niesende Person | 24:00 von Tag D | einfache Mehrheit der abgegebenen Stimmen; **Gleichstand = Nieser zählt** | Nieser gestrichen (ein Doppelnieser mit seinem Stempel) |
| Taschentuch-Status | §4.4, §13.3 | jeder Mitstreiter | die Person | 24:00 von Tag D | einfache Mehrheit; Gleichstand = abgelehnt | Status für Tag D aktiv |
| Anzeige Nies-Sabotage | §5.1, §13.3 | **nur die geschädigte Person** | beschuldigte Person | 24:00 von Tag D | einfache Mehrheit; Gleichstand = abgelehnt | geschädigte Person +1, beschuldigte −1 an Tag D |
| Anzeige Betrug | §5.2, §13.4 | jeder Mitstreiter | beschuldigte Person | 24:00 von Tag D | **einstimmig: alle Stimmberechtigten Ja**; ein Nein = sofort abgelehnt | Ausschluss für die im Antrag genannten Tage (1 bis 30, ab Tag D) |
| Regelantrag (Ehrenregel) | §9, §11.5, §13.4 | jeder Mitstreiter | niemand | jederzeit | **einstimmig: alle Stimmberechtigten Ja**; ein Nein = sofort abgelehnt | neue Unterfassung (6.3) |

Abstimmungsfrist: Anträge zu Tag D bis 12:00 von D+1, Regelanträge 14 Tage (§13.5).

### 6.2 Ablauf (gilt für alle Arten)

- Antrag stellen: Einspruch beim Nieser im Protokoll der Akten, alle anderen Anträge im Bereich „Antrag stellen“ der Akten (Person auswählen). Die Schilder auf Heute bleiben allein fürs Melden. Pflichtfeld: kurze Begründung (max. 280 Zeichen). Jeder Antrag bekommt ein Aktenzeichen.
- **Stimmberechtigt:** alle aktiven, vereidigten Mitstreiter außer der betroffenen Person. Die Liste wird beim Erstellen des Antrags festgehalten (Snapshot). Wer danach dazukommt, ist nicht stimmberechtigt. Wer danach gesperrt oder gelöscht wird, fällt aus der Liste (auch bei Einstimmigkeit).
- Hat ein Antrag weniger als 2 Stimmberechtigte, lässt die App ihn gar nicht erst stellen (§13.2) und erklärt, warum.
- Die antragstellende Person ist stimmberechtigt (sofern nicht betroffen). Bei der Sabotage-Anzeige stimmt also die geschädigte Person mit.
- Stimmen: Ja oder Nein, nachträglich nicht änderbar. Ausgeschlossene Personen (§5.2) dürfen weiter abstimmen.
- **Transparenz:** Solange ein Antrag offen ist, sieht jeder, wer schon abgestimmt hat und **wer noch nicht** (Namen mit Avatar, „ausstehend“). Wie jemand gestimmt hat, ist erst nach dem Urteil sichtbar; dann steht im Urteil jede Stimme mit Namen (Annahme: Akten sind öffentlich).
- **Mindestens 2 abgegebene Stimmen** (§13.2). Werden es bis zum Ende nicht 2, ist der Antrag abgelehnt (beim Einspruch heißt das: der Nieser zählt).
- **Einstimmig** (Betrug, Regelantrag) heißt: Alle Stimmberechtigten haben Ja gestimmt. Fehlt bei Fristende auch nur eine Stimme, ist der Antrag abgelehnt.
- **Ende:** sobald alle Stimmberechtigten abgestimmt haben oder das Ergebnis rechnerisch feststeht, spätestens zur Frist (6.1).
- Offene Anträge stehen oben auf dem Heute-Screen und im Screen „Akten“. Ergebnis als Urteil mit Stempel „STATTGEGEBEN“ oder „ABGELEHNT“, sichtbar in den Akten und im Amtsblatt.
- Nach einem knappen Urteil (Differenz ≤ 1 Stimme) zeigt die App „Daraus eine Regel machen?“ mit Link zum Regelantrag (§4.3).

### 6.3 Regelanträge und Fassungen (§9, §11.5)

Per Antrag gibt es **nur neue Ehrenregeln**: einen neuen Paragraphen mit Überschrift und Text, angehängt als nächste Nummer ab §14. Bestehende Paragraphen (§1 bis §13 und frühere Ehrenregeln) und die festen Werte lassen sich per Antrag nicht ändern. Der Versuch, über einen Antrag einen bestehenden Paragraphen zu ändern, ist in der Oberfläche gar nicht möglich; wer im Antragstext „§1“ oder „§9“ ändern will, sieht trotzdem den Ablehnungsbescheid aus Anhang B (Gag, Erkennung per einfacher Textsuche).

Beim Abstimmen zeigt die App den neuen Paragraphen. Die Ja-Stimme erfordert den 3-Sekunden-Schwur-Knopf und **gilt als Unterschrift** unter die neue Fassung (§9). Wird der Antrag angenommen, haben damit alle Stimmberechtigten unterschrieben; die neue Fassung gilt ab der Annahme. Später Hinzukommende unterschreiben bei der Vereidigung die dann aktuelle Fassung.

Mehrere Regelanträge dürfen gleichzeitig offen sein.

**Versionsnummern:**

- **Unterfassung** (`2.1`, `2.2`, … `2.9`, `2.10`, `2.11` …): jede angenommene Ehrenregel erhöht die Zahl hinter dem Punkt um 1. Sie zählt einfach weiter, nach `2.9` kommt `2.10`, nicht `3.0`.
- **Hauptfassung** (`3.0`, `4.0` …): nur, wenn sich bestehende Paragraphen oder feste Werte ändern. Das geht nur außerhalb der App: einstimmiger Beschluss (§9), dann ein App-Update, das die neue Fassung per Datenbank-Migration einspielt (Ehrenregeln werden übernommen). Alle unterschreiben sie beim nächsten Login (Abschnitt 4, „Neue Hauptfassung“).

### 6.4 Feste Werte (Fassung 3.0)

Konstanten im Code (Objekt `Regelwerk30` in `domain/Rules.kt`), nicht per Antrag änderbar. Einzige Ausnahme ist die Stempelkarte: Sie wird mit `--stempelkarte` eingestellt und als `{stempelkarte}` in den Regelwerkstext eingesetzt. Im Regelwerk stehen dieselben Zahlen im Text.

| Konstante | Bedeutung | Wert |
| --- | --- | --- |
| `STEMPELKARTE_STANDARD` | Stempel pro Karte (§3.4.1), solange `--stempelkarte` nichts anderes sagt | 5 |
| `TASCHENTUCH_TEILER` | bei Taschentuch-Status zählt jeder n-te Nieser (§4.4) | 2 |
| `FREITAG13_FAKTOR` | Faktor an Freitag, dem 13. (§6.4) | 3 |
| `GEBURTSTAG_FAKTOR` | Faktor am eigenen Geburtstag (§6.4) | 2 |
| `WOCHE_SCHWELLE` | Tagessiege pro „Nieser der Woche“ (§8.2) | 5 |
| `MONAT_SCHWELLE` | Wochen-Abzeichen pro „Nieser des Monats“ (§8.2) | 4 |
| `MIN_STIMMEN` | Mindestzahl abgegebener Stimmen (§13.2) | 2 |
| `TAGESANTRAG_FRIST` | Abstimmungsende für Anträge zu Tag D (§13.5) | 12:00 von D+1 |
| `REGELANTRAG_FRIST_TAGE` | Laufzeit eines Regelantrags (§13.5) | 14 |

---

## 7. Gesundheits-Schilder (Grafik)

Die Auszeichnungen sehen aus wie die gedruckten Schilder aus `original/NieserChallange.pdf` (2018): ein **gelbes deutsches Ortsschild**.

- Gelb `#FFCF39`, schwarzer Rand (ca. 2,3 % der Breite), stark abgerundete Ecken, schwarzer Querbalken knapp über der Mitte.
- Oben groß „Gesundheit“ (serifenlose Grotesk, wie Arial).
- Unten der Titel in Comic-Schrift: „Nieser des Tages“, „Nieser der Woche“, „Nieser des Monats“, „Nieser des Jahres“ (beim Jahr ist „Jahres“ fett und kursiv). Freie Schrift: **Comic Neue** (OFL), lokal mitliefern, kein CDN.
- Beim Jahresschild steht der Name klein unter „Gesundheit“, unten in der Fußzeile das Jahr.
- Seitenverhältnis 1280 : 832.

Dateien in `assets/`:

| Datei | Zweck |
| --- | --- |
| `schild-vorlage.svg` | **Zu verwendende Vorlage** mit Platzhaltern (`{{TITEL_PRAEFIX}}`, `{{TITEL_WORT}}`, `{{TITEL_WORT_GEWICHT}}`, `{{TITEL_WORT_STIL}}`, `{{NAME_ZEILE}}`, `{{FUSSZEILE}}`, `{{SCHRIFT_STYLE}}`). Server ersetzt die Platzhalter; Texte XML-escaped, `{{SCHRIFT_STYLE}}` nicht (kommt nur vom Server). |
| `dienstsiegel.svg` | Rundes Dienstsiegel „Offizielle Nieserverwaltung“ für Urkunde, Stempel-Animationen und Dienstausweis. |
| `schild-tag.png`, `schild-woche.png`, `schild-monat.png`, `schild-jahr.png` | Original-Rastergrafiken aus der PDF (1280x832, transparent) nur als Referenz für das Aussehen. |
| `original-pdf-seiten/seite-1..4.png` | Die vier Seiten der alten Druckvorlage zum Ausschneiden (Woche, Monat, Monat+Tag, Jahr). |

Technik:

- In der App wird das SVG inline eingebettet; die Schrift kommt per `@font-face` aus dem App-CSS im JAR, `{{SCHRIFT_STYLE}}` bleibt leer (die CSP in 10.5 verbietet Inline-Styles).
- Beim **SVG-Download** setzt der Server für `{{SCHRIFT_STYLE}}` ein `<style>`-Element mit `@font-face` für Comic Neue als Base64-`data:`-URL ein, damit die Datei überall gleich aussieht (OFL erlaubt das Einbetten).
- Der **PNG-Download** entsteht im Browser: das Download-SVG in ein `<img>` laden, auf ein Canvas (1280x832) zeichnen, `toBlob('image/png')`. Kein Rasterizer auf dem Server.

Verwendung in der App:

- Klein (ca. 64 px breit): „Nieser des Tages“ als Krone auf der Kachel (5.7).
- Mittel: „Woche“ und „Monat“ als Abzeichen-Sammlung auf dem Dienstausweis und in der Ruhmeshalle (mit Anzahl, z. B. „x3“).
- Groß: „Nieser des Jahres“ als Urkunde (5.9).
- Logo und PWA-Icon: Schild mit „Gesundheit“ oben und „Nieserverwaltung“ unten. Favicon (16/32 px): nur das gelbe Schild mit großem „G“, weil Text dort unlesbar ist.

### 7.1 Gesundheits-Ausweis

Der Dienstausweis als Karte im Format ID-1 (85,6 × 54 mm), Vorder- und Rückseite. Er soll sofort als Ausweis erkennbar sein und ebenso sofort als Spaß: Ortsschild-Gelb, das eigene Dienstsiegel, das gelbe „G“-Schild und „NV“ statt eines Landeskürzels, senkrecht am Rand „Kein amtliches Dokument · Gesundheit!“. Kein Bundesadler, keine Hoheitszeichen.

- **Vorderseite:** Kopfband „Gesundheits-Ausweis“ mit mehrsprachiger Unterzeile, rote Ausweisnummer, Lichtbild (Foto oder Nase), Siegel und Hologramm-Fleck, Felder mit zweisprachiger Beschriftung: Anzeigename, Ehrentitel (nur Amtsleitung), Dienstgrad, Vereidigt am, Gültig bis („Nächste Hauptfassung“), Nasenform, Augenfarbe („tränend“), Fassung, darunter die Unterschrift aus der Vereidigung. Stempel „ABGELAUFEN“, solange die aktuelle Hauptfassung nicht unterschrieben ist, „RUHEND“ bei gesperrten Accounts.
- **Rückseite:** Band „Nur gültig in Verbindung mit einem Taschentuch“, Arbeitsort, besondere Kennzeichen aus der Statistik (Lieblings-Niesstunde, Doppelnieser, Zeuge), Auszeichnungen als kleine Schilder, Vermerke als Stempel (Amtsleitung, Dienstjahre, „Nimmt es nicht so genau“, „Zieht gern zurück“ ab drei zurückgezogenen Niesern), maschinenlesbare Zone mit drei Zeilen zu 30 Zeichen und echten Prüfziffern (7, 3, 1).
- **Technik:** Der Server erzeugt beide Seiten als eigenständige SVGs (`web/IdCard.kt`) mit eingebetteten Schriften (Barlow, Barlow Condensed, Comic Neue), Siegel, Avatar und Unterschrift als `data:`-URL. Eigene CSP, ETag für 304-Antworten. Der PNG-Download entsteht wie beim Schild im Browser über ein Canvas in doppelter Größe (1712 × 1080). Die Druckseite stellt beide Seiten in Originalgröße nebeneinander auf A4 quer, zum Ausschneiden und Falten.
- Den Ausweis jeder Person dürfen alle eingeloggten, vereidigten Mitstreiter sehen, drucken und laden. Der Geburtstag steht nicht darauf.

---

## 8. Screens

Mobile first (Handy hochkant), funktioniert auch am Desktop. Auf dem Handy unten eine Tab-Leiste mit fünf Einträgen, am Desktop (ab 900 px) liegt dieselbe Navigation in der gelben Kopfleiste. Oben rechts: Arbeitsort-Umschalter und Profil. Am Desktop zeigen Heute, Akten, Ruhmeshalle und Regelwerk zwei Spalten (Inhalt und Seitenleiste).

**Design „Ortsschild“** (Entwurf B, ausgewählt am 29.11.2026): dunkler Asphalt-Hintergrund (`#232323`), gelbe Schilder (`#FFCF39`) mit schwarzem Rand, Überschriften und Zahlen in Barlow Condensed (Großbuchstaben), Fließtext in Barlow, „führt heute“ und die Schilder in Comic Neue. Jede Person ist auf Heute ein kleines Ortsschild (Name, schwarzer Balken, Punkte), die führende Person ein doppelt breites Schild. Symbole sind eigene SVGs (keine Emojis), Dialoge und Meldungen hell auf dunkel.

| Screen | Inhalt | Hauptaktion |
| --- | --- | --- |
| **Heute** | Oben: unbestätigte Nieser mit großem „Gesundheit!“-Knopf, dann offene Abstimmungen (bis 12 Uhr auch die von gestern). Darunter Kacheln aller aktiven Mitstreiter, sortiert nach heutigen Punkten, dann Name. Hinweise auf Sondertage. | Tap = Nieser melden, lang = Doppelnieser |
| **Akten** | Offene Anträge (zum Abstimmen, mit „ausstehend: Namen“), erledigte Urteile mit allen Stimmen (neueste oben), Protokoll aller Nieser des Tages mit Aktenzeichen, Melder, Zeuge, Status. Von hier aus Einspruch stellen. | Ja/Nein stimmen |
| **Ruhmeshalle** | Jahresrangliste nach Tagessiegen (dann Punkte), Abzeichen je Person, Kuriositäten-Statistik, Vorjahre. | ansehen |
| **Amtsblatt** | Tagesausgaben als Liste, neueste oben. | lesen |
| **Regelwerk** | Aktuelle Fassung mit Version (inkl. Ehrenregeln), Unterschriftenliste (Name, Datum, Unterschriftsbild), frühere Fassungen, Knopf „Regel beantragen“. | Regelantrag |

Zusätzlich:

- **Dienstausweis** (über das Profil): eigener Gesundheits-Ausweis (7.1) mit Drucken und PNG, Laufbahn, Personalien, Statistik, Profil bearbeiten, Passwort ändern, „Überall abmelden“, Links zur eigenen Akte und zum Personalverzeichnis.
- **Personalverzeichnis** (`/personal`, Knopf in der Ruhmeshalle und auf dem Dienstausweis): alle vereidigten, nicht gelöschten Accounts mit Avatar, Ausweisnummer, Dienstgrad, Ehrentitel und Zahl der gültigen Nieser, Stempel „ABGELAUFEN“ oder „RUHEND“. Darunter die Laufbahnordnung.
- **Akte** (`/akte/{id}`): Gesundheits-Ausweis der Person mit Drucken und PNG, Laufbahn mit Fortschritt, Personalien, Statistik (Tagessiege, Abzeichen, Doppelnieser, Zeuge, Lieblingsstunde, Einsprüche, zurückgezogene Nieser). Jeder Name in Ruhmeshalle, Amtsblatt, Protokoll, Bescheid und Unterschriftenliste führt dorthin. Gelöschte Accounts haben keine Akte.
- **Bescheid** (`/bescheid/{id}`, aus Urteil und Amtsblatt): Aktenzeichen, Datum, Adressat, Betreff, Tenor mit Stempel, Rechtsfolge, Gründe mit Stimmergebnis, Begründung des Antrags, Rechtsbehelfsbelehrung („Gegen diesen Bescheid ist kein Rechtsmittel gegeben …“), Siegel, maschinell erstellt und ohne Unterschrift gültig. Druckbar wie die Urkunde.
- **Amtsstube** (Vereidigung, Abschnitt 4).
- **Verwaltung** (nur Admin, über Profil erreichbar): Accounts, Standorte und Büros, Gruppeneinstellungen.
- Jede Automatik (Punkte, Stempelkarte, Taschentuch, Krone, Faktor, Ausschluss) zeigt ein kleines „§“, das zum Paragraphen springt.

**Kuriositäten-Statistik** (pro Jahr): häufigste Nies-Stunde, längste Serie an Tagessiegen, „Zeuge des Jahres“ (meiste Bestätigungen), meiste Doppelnieser, meistgestellte Einsprüche.

Live-Aktualisierung: Kacheln, Punktestände, unbestätigte Nieser und offene Abstimmungen aktualisieren sich bei allen offenen Clients ohne Neuladen (Server-Sent Events).

---

## 9. Datenmodell (SQLite)

Alle Zeitstempel in UTC gespeichert, Tag-Zuordnung (`day`, ISO-Datum) in Gruppenzeit beim Schreiben berechnet.

```
group_settings(id=1, name, timezone, created_at)
site(id, name UNIQUE, created_at)                          -- Standort
office(id, site_id, name, created_at, UNIQUE(site_id, name))
user(id, username UNIQUE, password_hash, must_change_password BOOL,
     role ENUM(ADMIN, PLAYER), status ENUM(ACTIVE, LOCKED, DELETED),
     display_name UNIQUE NULL, avatar_kind ENUM(PHOTO, NOSE) NULL, avatar_ref NULL,
     birth_month NULL, birth_day NULL,                     -- kein Geburtsjahr
     work_office_id NULL, work_home_office BOOL,
     badge_no NULL, sworn_at NULL, created_at,
     careless BOOL)                                         -- Vermerk „Nimmt es nicht so genau“
session(id, user_id, token_hash, csrf_token, created_at, expires_at, last_seen_at)
rule_version(id, version TEXT "3.0", major INT, minor INT, text_markdown, valid_from,
             created_by_request_id NULL)
signature(id, user_id, rule_version_id, image_png BLOB NULL, signed_at,
          kind ENUM(SWORN, RULE_VOTE, NEW_MAJOR))           -- RULE_VOTE ohne Bild
sneeze(id, case_no, day, user_id, reporter_id, weight 1|2, created_at,   -- 2 = Doppelnieser markiert
       sneezer_office_id NULL, sneezer_home BOOL,
       reporter_office_id NULL, reporter_home BOOL,
       witness_id NULL, witness_office_id NULL, witness_home BOOL NULL,
       witness_kind ENUM(SAME_OFFICE, NEIGHBOR, VIDEO) NULL, witnessed_at NULL,
       status ENUM(ACTIVE, UNDONE, STRUCK, EXPIRED, WITHDRAWN))   -- WITHDRAWN seit V004
stamp_redemption(id, user_id, day, created_at)              -- eingelöste Stempelkarte (§3.4.2)
request(id, case_no, kind ENUM(OBJECTION, TISSUE, SABOTAGE, FRAUD, RULE),
        created_by, created_at, day NULL, deadline,
        target_user_id NULL,            -- TISSUE: die Person; SABOTAGE/FRAUD: die beschuldigte Person
        target_sneeze_id NULL,          -- OBJECTION
        exclusion_days NULL,            -- FRAUD, 1..30
        rule_title NULL, rule_text NULL, -- RULE: neuer Paragraph
        reason, status ENUM(OPEN, ACCEPTED, REJECTED), closed_at NULL)
        -- SABOTAGE: created_by ist immer die geschädigte Person
request_voter(request_id, user_id, PRIMARY KEY(request_id, user_id))   -- Snapshot
vote(request_id, user_id, yes BOOL, voted_at, PRIMARY KEY(request_id, user_id))
exclusion(user_id, day, request_id, PRIMARY KEY(user_id, day))         -- aus angenommenen FRAUD-Anträgen
day_closure(day PRIMARY KEY, closed_at)
day_result(day, user_id, raw, counted, factor, sabotage, points, is_winner,
           PRIMARY KEY(day, user_id))
award(id, user_id, kind ENUM(DAY, WEEK, MONTH, YEAR), year, day, created_at)
gazette(day PRIMARY KEY, headline, body_json, created_at)
```

Fortlaufende Nummern (`case_no`) pro Jahr: `2026/0001`. Nieser und Anträge haben getrennte Zähler (Annahme).

---

## 10. Technik

Stand der Versionen: 28.11.2026, jeweils die neueste stabile Version, geprüft direkt in den offiziellen Quellen (Maven Central, Gradle Plugin Portal, services.gradle.org, GitHub-Releases der Hersteller). Beim Bau gilt: **immer die dann neueste stabile Version** nehmen (keine Alpha, Beta, RC, Milestone); die Tabelle ist der Mindeststand. Vorabversionen wie htmx 4 oder Kotlin 2.5 RC werden nicht verwendet.

### 10.1 Stack

| Baustein | Wahl | Version | Offizielle Quelle |
| --- | --- | --- | --- |
| JDK / Laufzeit | Amazon Corretto 25 (aktuelle LTS) | 25.0.5.1.2 | github.com/corretto/corretto-25, corretto.aws |
| Sprache | Kotlin (JVM, Ziel 25) | 2.4.21 | Gradle-Plugin `org.jetbrains.kotlin.jvm` (Plugin Portal) |
| Build | Gradle mit Kotlin DSL, Wrapper im Repo | 9.9.3 | services.gradle.org |
| Fat-JAR | Shadow-Plugin `com.gradleup.shadow`, Task `shadowJar` (das Ktor-Plugin bringt Docker/Jib mit und wird deshalb nicht verwendet) | 9.6.1 | Gradle Plugin Portal |
| Webserver | Ktor mit **CIO**-Engine (`ktor-server-cio`) | 3.6.2 | Maven Central, `io.ktor` |
| Ktor-Module | `ktor-server-core`, `-cio`, `-html-builder`, `-sse`, `-forwarded-header`, `-default-headers`, `-status-pages`, `-call-logging`, `-body-limit`; Tests: `-test-host` | 3.6.2 | Maven Central, `io.ktor` |
| HTML | kotlinx.html (über `ktor-server-html-builder`) | 0.12.0 | Maven Central, `org.jetbrains.kotlinx` |
| htmx in Kotlin | `ktor-htmx-html` (typisierte `hx-*`-Attribute in der kotlinx.html-DSL) und `ktor-server-htmx` (`hx { … }`-Routen, htmx-Header); von Ktor als experimentell markiert, Opt-in `@OptIn(ExperimentalKtorApi::class)` | 3.6.2 | Maven Central, `io.ktor` |
| Nebenläufigkeit | kotlinx.coroutines (kommt mit Ktor) | 1.11.0 | Maven Central, `org.jetbrains.kotlinx` |
| Datenbank | SQLite über `sqlite-jdbc` | 3.54.1.0 | Maven Central, `org.xerial` |
| DB-Zugriff | Exposed: `exposed-core`, `exposed-jdbc` (Zeitstempel als Millisekunden, Tage als ISO-Text) | 1.6.1 | Maven Central, `org.jetbrains.exposed` |
| Migrationen | eigene, kleine Lösung (siehe unten), kein Flyway | – | – |
| Passwort-Hashing | **Argon2id** aus Bouncy Castle (`bcprov-jdk18on`) | 1.87 | Maven Central, `org.bouncycastle` |
| Logging | Logback Classic (SLF4J), Ausgabe nur auf stdout | 1.6.8 | Maven Central, `ch.qos.logback` |
| Tests | JUnit (BOM `org.junit:junit-bom`, Jupiter) + `kotlin-test` | 6.1.3 | Maven Central, `org.junit` |
| htmx (Browser-Teil) | `htmx.min.js`, als Datei im JAR. Die Ktor-Module oben erzeugen nur die Attribute; das JavaScript, das sie im Browser ausführt, liefern sie nicht mit | 2.0.11 | GitHub-Release `bigskysoftware/htmx`, Asset `htmx.min.js` |
| Schrift | Comic Neue Regular + Bold + BoldItalic (WOFF2), dazu `OFL.txt` | 2.51 | github.com/crozynski/comicneue (Ordner `Fonts/WebFonts`) |
| Schrift | Barlow (400 bis 700) und Barlow Condensed (600 bis 800) als WOFF2, dazu `OFL.txt` | 1.422 | github.com/jpt/barlow, Tag 1.422 (Ordner `fonts/woff2`) |
| Bilder | Java-eigenes ImageIO (JPEG/PNG lesen und schreiben), keine Zusatzbibliothek | JDK | – |

Bewusst **nicht** verwendet: Docker oder andere Container (gibt es in keiner Form), WebJars (inoffizielle Umverpackung), Flyway, Connection-Pool-Bibliotheken, npm und Frontend-Build-Werkzeuge (kein Bundler), CDNs.

### 10.2 Herkunft und Integrität der Abhängigkeiten

- Abhängigkeiten nur aus `mavenCentral()`, Gradle-Plugins nur aus `gradlePluginPortal()` (in `settings.gradle.kts`, `dependencyResolutionManagement` mit `RepositoriesMode.FAIL_ON_PROJECT_REPOS`). Keine weiteren Repositories.
- Alle Versionen zentral in `gradle/libs.versions.toml`.
- **Gradle Dependency Verification** ist an: `gradle/verification-metadata.xml` mit SHA-256 aller Artefakte, erzeugt mit `./gradlew --write-verification-metadata sha256 help` und eingecheckt. Ein Artefakt mit falscher Prüfsumme bricht den Build ab.
- Gradle-Wrapper mit `distributionSha256Sum` in `gradle-wrapper.properties` (Wert von services.gradle.org).
- htmx und Comic Neue liegen als Dateien unter `src/main/resources/static/vendor/`. Daneben eine `VENDOR.md` mit Quelle, Version, Download-URL und SHA-256 jeder Datei. Beide werden einmalig von den GitHub-Releases der Hersteller geladen (htmx: Asset `htmx.min.js`; Comic Neue: Ordner `Fonts/WebFonts` und `OFL.txt`) und eingecheckt. Ein Update heißt: neue Datei holen, Prüfsumme in `VENDOR.md` erneuern.
- Java-Toolchain in Gradle: `languageVersion = 25`, `vendor = AMAZON`. Kein automatischer JDK-Download; Corretto 25 wird aus der offiziellen Quelle installiert.

### 10.3 Start und Konfiguration

```
java -jar nieserverwaltung.jar [--port 8080] [--host 0.0.0.0] [--data-dir ./data] [--stempelkarte 5]
```

- Alle Argumente sind optional. Standard: Port `8080`, Host `0.0.0.0`, Datenverzeichnis `./data` (wird angelegt). `--help` zeigt die Hilfe. Unbekannte oder ungültige Argumente: verständliche Fehlermeldung, Exit-Code 2.
- Keine Umgebungsvariablen, keine Konfigurationsdatei, die man anlegen oder verlinken muss. Alles Weitere wird in der Oberfläche eingestellt und in der Datenbank gespeichert.
- Die App darf in ihrem Datenverzeichnis eigene Dateien anlegen und nutzen (Datenbank, Avatare).
- Betrieb: Linux, `java -jar` als **systemd-Dienst** unter eigenem Benutzer. Ein Beispiel-Unit-File steht im README. HTTPS über einen vorgeschalteten Reverse-Proxy; dann empfiehlt das README `--host 127.0.0.1`.

### 10.4 Umsetzungsdetails

- **Oberfläche:** serverseitiges HTML mit kotlinx.html, Interaktion mit htmx. JavaScript ist erlaubt, wenn es etwas deutlich besser macht, aber sparsam: Long-Press, Unterschrift auf Canvas, 3-Sekunden-Schwur-Knopf, SSE-Anbindung, PNG-Export, Karten-Wischen in der Vereidigung. Eine eigene Datei `app.js`, kein Framework, kein Build-Schritt.
- **Live-Updates:** Ktor-SSE-Plugin. Der Server schickt nur kurze Ereignisse („heute geändert“, „Akten geändert“); `app.js` löst daraufhin htmx-Events aus, und die betroffenen Bereiche laden sich per `hx-trigger="… from:body"` neu. Keine htmx-SSE-Erweiterung nötig.
- **Datenbank:** eine SQLite-Datei `nieserverwaltung.db`. Beim Öffnen `PRAGMA journal_mode=WAL`, `foreign_keys=ON`, `busy_timeout=5000`. Schreibzugriffe laufen nacheinander (ein `Mutex` im Server), Lesen parallel.
- **Migrationen:** nummerierte SQL-Dateien `src/main/resources/db/migration/V001__start.sql`, `V002__….sql`. Beim Start liest ein kleiner Migrator (ca. 50 Zeilen) die Tabelle `schema_version` und spielt fehlende Dateien der Reihe nach je in einer Transaktion ein. Bereits eingespielte Dateien werden nie geändert (Prüfsumme in `schema_version`; Abweichung = Start bricht ab). Eine neue Hauptfassung des Regelwerks kommt ebenfalls als Migration.
- **Passwörter:** Argon2id mit den Mindestwerten der OWASP: Speicher 19 MiB (`m=19456`), 2 Durchläufe (`t=2`), Parallelität 1, Salt 16 Byte aus `SecureRandom`, Hash 32 Byte. Gespeichert im üblichen PHC-Format `$argon2id$v=19$m=19456,t=2,p=1$<salt>$<hash>` (Base64 ohne Padding), damit die Werte später erhöht werden können: Beim Login mit veralteten Werten wird der Hash neu berechnet. Vergleich in konstanter Zeit.
- **Zeit:** `java.time` mit injizierbarer `Clock`. Gespeichert wird in UTC, gerechnet in der Zeitzone der Gruppe.
- **Scheduler:** eine Coroutine im Server prüft jede Minute, ob ein Tagesabschluss fällig ist (5.7). Beim Start wird Verpasstes nachgeholt.
- **Tests:** JUnit + `kotlin-test`, Ktor-Routen mit `ktor-server-test-host`, Datenbank in Tests als SQLite-Datei im Temp-Verzeichnis. Pflicht: Punkteberechnung, Abstimmungslogik (Mehrheit, Gleichstand, Einstimmigkeit, Fristen), Tagesabschluss (Mitternacht, 12-Uhr-Frist, Nachholen), Jahressieger-Garantie, Zeugen-Tabelle, Migrator, Passwort-Hashing, Sicherheitsregeln aus 10.5.
- **Quellcode:** Git-Repository, für alle Mitspieler einsehbar (§11.1.1).
- **Backup:** die SQLite-Datei mit `sqlite3 nieserverwaltung.db ".backup …"` oder bei gestopptem Dienst kopieren, dazu den Avatar-Ordner (Hinweis im README). Logs nach stdout (systemd-Journal), ohne Passwörter, Tokens oder Geburtstage.

### 10.5 Sicherheit (Grundschutz, Pflicht)

Ziel ist solider Grundschutz ohne Übertreibung:

- **Login-Bremse:** Nach 5 Fehlversuchen für denselben Benutzernamen innerhalb von 15 Minuten wird dieser für 15 Minuten
  gesperrt; je IP gilt eine Grenze von 30 Fehlversuchen, damit eine Person nicht das ganze Büro hinter einer gemeinsamen
  IP aussperrt (Zähler im Speicher, Neustart setzt zurück). Dieselbe Fehlermeldung für unbekannten Namen und falsches
  Passwort. Argon2id-Berechnung auch bei unbekanntem Namen (gegen Zeitmessung).
- **Sessions:** Token mit 256 Bit aus `SecureRandom`, in der Datenbank nur als SHA-256-Hash. Neues Token bei jedem Login. Passwortwechsel, Passwort-Reset durch Admin, Sperren und Löschen beenden alle Sessions der Person (beim eigenen Passwortwechsel alle außer der aktuellen). „Überall abmelden“ im Dienstausweis.
- **Cookies:** `HttpOnly`, `SameSite=Lax`, `Secure` sobald die Anfrage per HTTPS kam (über `X-Forwarded-Proto` des Reverse-Proxys, Ktor-Plugin `XForwardedHeaders`).
- **CSRF:** Alles, was etwas ändert, ist `POST` (nie `GET`). Jede solche Anfrage braucht das Session-CSRF-Token (verstecktes Feld bzw. htmx-Header `X-CSRF-Token` über `hx-headers` am `<body>`) und einen passenden `Origin`-Header. Sonst 403.
- **Rechte serverseitig:** Jede Aktion prüft auf dem Server Rolle, Status, Vereidigung, Ausschluss, Stimmberechtigung, Fristen und „nur die meldende Person darf rückgängig machen“. IDs aus dem Client werden nie ungeprüft übernommen.
- **Ausgabe:** kotlinx.html escaped alle Texte. Nutzertexte (Namen, Begründungen, Ehrenregeln) werden nur als Text ausgegeben; Ehrenregel-Text höchstens mit einfachen Absätzen, kein HTML. SVG-Platzhalter werden XML-escaped.
- **HTTP-Header:** `Content-Security-Policy: default-src 'self'; img-src 'self' data: blob:; style-src 'self'; script-src 'self'; font-src 'self' data:; frame-ancestors 'none'; form-action 'self'`, dazu `X-Content-Type-Options: nosniff`, `Referrer-Policy: same-origin`. Daher kein Inline-JavaScript und keine Inline-Styles (`htmx.config.includeIndicatorStyles = false`).
- **Caching:** Eigene CSS/JS-Dateien werden mit einer Inhalts-Prüfsumme verlinkt (`app.js?v=…`), damit Browser nach
  einem Update sofort die neue Fassung laden.
- **Uploads:** Avatar nur JPEG/PNG (an den ersten Bytes erkannt, nicht an der Endung), max. 5 MB, Bildmaße vor dem Dekodieren prüfen (max. 4000x4000 px), dann neu kodieren auf 256x256 JPEG. Dabei fallen Metadaten (EXIF, GPS) weg. Unterschrift: PNG, max. 300 KB, max. 1200x600 px, ebenfalls neu kodiert. Größenlimit für Anfragen insgesamt 6 MB.
- **Eingaben:** Längen begrenzen (Benutzername 3–30, Anzeigename 2–30, Begründung 280, Ehrenregel-Titel 80, Text 2000 Zeichen).
- **SSE:** nur für eingeloggte, vereidigte Nutzer; sendet nur, was diese Person auch auf den Seiten sehen darf.
- **Datei-Rechte:** Datenverzeichnis und SQLite-Datei nur für den Dienst-Benutzer lesbar (`700`/`600`), im README erwähnt.
- **Abhängigkeiten:** aktuelle Versionen, im README steht, wie man sie aktualisiert.

### 10.6 Datenschutz

- Geburtstag nur Tag und Monat, kein Jahr.
- Avatar-Fotos werden ohne Metadaten gespeichert.
- Gelöschte Accounts siehe 3.3.

---

## 11. Ausbaustufen

| Stufe | Inhalt |
| --- | --- |
| 1. Minimal spielbar | Zero-Config-Start, Admin-Verwaltung (Accounts, Standorte, Büros), Login, Sicherheit (10.5), Pflicht-Vereidigung, Arbeitsort, Nieser melden inkl. Doppelnieser und Rückgängig, Zeugen-Bestätigung, Punkteberechnung, Tagesabschluss, Nieser des Tages, Regelwerk lesen |
| 2. Gerichtsbarkeit | Einspruch, Taschentuch-Status, Anzeigen (Sabotage, Betrug mit Ausschluss), Abzeichen, Sondertage, Amtsblatt, Akten-Screen |
| 3. Gesetzgebung | Regelanträge (Ehrenregeln), Regelwerks-Versionen, Ruhmeshalle mit Kuriositäten, Nieser des Jahres mit Urkunde |
| 4. Komfort (später) | Web-Push-Nachrichten für „Gesundheit!“ und Abstimmungen |

Stand 29.11.2026: Stufen 1 bis 3 sind umgesetzt und getestet, Stufe 4 ist bewusst offen.

Bewusst nicht enthalten: Nies-Erkennung per Mikrofon, Video-Upload, Chat, mehrere Gruppen pro Installation, Ligen zwischen Gruppen, Datenübernahme aus der alten App, Erfassung von Arbeitszeiten, Ändern bestehender Regeln per Antrag.

---

## 12. Entscheidungen zu früher offenen Punkten

| Nr | Frage | Entscheidung |
| --- | --- | --- |
| OFFEN-1 | Zählt ein Nieser, den bis Mitternacht niemand bestätigt hat? | Nein, er verfällt. |
| OFFEN-2 | Freitag der 13. und Geburtstag am selben Tag? | Multiplizieren (×6), steht in §6.4. |
| OFFEN-3 | Account löschen: Spuren anonym behalten oder alles entfernen? | Anonym behalten. |
| OFFEN-4 | Eine Installation = eine Gruppe? | Ja. |
| OFFEN-5 | Mehrere Admins möglich und Admin-Rolle übertragbar? | Ja, mindestens einer bleibt. |

---

## Anhang A: Entscheidungsprotokoll

**28.11.2026, 1. Runde**

- Regelwerk 3.0 (Stempelkarte statt Doppelnieser-Joker, 12.12.2026) löst 2.0 ab. Neue Regeln nur per Regelantrag in der App.
- Kein Ein-/Ausstempeln; Tag endet um Mitternacht.
- Jeder darf für jeden melden; meldende Person ist automatisch Zeuge; sonst bestätigt ein zweites Mitglied. Eine Bestätigung reicht.
- Arbeitsort pro Person (Büro oder Home-Office); Zeuge im selben Büro, im Call/per Beweisvideo oder (zufällig) aus dem Nachbarbüro; allein im Büro zählt wie Home-Office. Keine Videos in der App.
- Keine Push-Nachrichten bis Stufe 4.
- Vereidigung beim ersten Login Pflicht; Abbruch = Neustart von vorn.
- §9-Anträge 14 Tage offen, danach abgelehnt. §1 und §9 unveränderbar.
- §5.1 Sabotage: einfache Mehrheit.
- Kein Montags-Bonus, kein „erster Nieser doppelt“. Freitag der 13. dreifach, Geburtstag doppelt; Geburtstag freiwillig, nur Admin ändert ihn.
- Erster Spieler ist Admin; Admin erstellt, sperrt, löscht Accounts, setzt Passwörter zurück, ändert Geburtstage, legt Büros an. Login mit Benutzername und Passwort. Initialpasswort im Log, sonst nichts vorkonfigurieren.
- Gesundheits-Schilder (Ortsschild-Optik) bleiben erhalten.

**28.11.2026, 2. Runde (nach Prüfung des Übergabepakets)**

- Sondertage stehen jetzt als §6.4 im Regelwerk.
- §7: Tag endet um Mitternacht. Neu §3.5: Nieser zählen nur während der Arbeitszeit, Pausen nicht (Ehrenregel, App prüft nicht).
- Abstimmungen über Anträge eines Tages laufen bis 12 Uhr des Folgetages (§13.5); erst dann wird der Tag abgeschlossen.
- Feste Werte sind nicht per Antrag änderbar. Per Antrag gibt es nur neue Ehrenregeln ab §14 (§11.5). Bestehende Paragraphen ändern sich nur mit einer neuen Hauptfassung per App-Update.
- Sabotage anzeigen darf nur die geschädigte Person.
- Einstimmig heißt: alle Stimmberechtigten stimmen Ja. Jeder sieht, wer noch nicht abgestimmt hat.
- Zwei Ebenen: Standort (Ort/Gebäude) und Büro (Raum). „Nachbarbüro“ nur am selben Standort.
- Gestrichener Doppelnieser verliert seinen Stempel, eine eingelöste Karte bleibt eingelöst. Ausgeschlossene behalten Sabotage-Punkte und dürfen melden, bezeugen und abstimmen.
- Urkunde ohne Unterschriften, dafür Dienstsiegel und „maschinell erstellt, ohne Unterschrift gültig“.
- Sicherheits-Grundschutz (10.5) vollständig umsetzen.
- Geburtstag ohne Jahr.

**28.11.2026, 3. Runde (Tech-Stack)**

- Corretto 25 (LTS), Kotlin, Ktor mit CIO; immer die neueste stabile Version aus offiziellen Quellen, abgesichert per Dependency Verification.
- Argon2id aus Bouncy Castle statt bcrypt.
- Start-Argumente `--port`, `--host`, `--data-dir`, `--stempelkarte`, alle optional; keine Umgebungsvariablen, keine Konfigurationsdatei.
- Kein Docker, in keiner Form. Betrieb als systemd-Dienst.
- JavaScript, wo es etwas deutlich besser macht, aber sparsam.
- Eigener kleiner Migrator statt Flyway; htmx 2 (stabil) statt htmx 4 (Vorabversion).
- Fat-JAR mit Shadow statt Ktor-Gradle-Plugin (das zieht Docker/Jib mit).
- Kein npm. htmx-Attribute über die Ktor-Module `ktor-htmx-html`/`ktor-server-htmx` in der Kotlin-DSL; `htmx.min.js` kommt einmalig aus dem offiziellen GitHub-Release ins Repo.

**29.11.2026, 4. Runde (Design und Fertigstellung)**

- Drei Designvorschläge (Amtsstube, Ortsschild, Wartezimmer), gewählt: B „Ortsschild“, am Handy und am Desktop.
- Schrift Barlow lokal eingebunden (OFL), Symbole als eigene SVGs statt Emojis.
- Stufen 2 und 3 umgesetzt: Anträge und Abstimmungen, Abzeichen, Amtsblatt, Regelanträge mit Fassungen, Unterschrift unter neue Hauptfassungen, Ruhmeshalle, Nieser des Jahres mit Urkunde.
- Anträge werden in den Akten gestellt, nicht über die Schilder auf Heute (die bleiben allein fürs Melden).

**14.12.2026, 5. Runde (Personal und Ausweis)**

- Profile anderer Mitstreiter als Akte mit Ausweis, Gültigkeit, Vereidigung und Statistik, erreichbar über ein Personalverzeichnis und Links auf allen Namen. Der Geburtstag bleibt privat.
- Gültigkeit des Ausweises: bis zur nächsten Hauptfassung, danach „ABGELAUFEN“ bis zur neuen Unterschrift.
- Eine unbestätigte Selbstmeldung lässt sich bis Mitternacht zurückziehen, sie bleibt als „zurückgezogen“ im Protokoll. Dafür Migration V004 (neuer Status im CHECK-Constraint).
- Kein Bestätigungsdialog beim Melden für andere: das schnelle Tippen bleibt der Kern, gegen Absicht hilft der Einspruch. Stattdessen Rückgängig 30 statt 10 Sekunden und der Name groß im Toast.
- Gesundheits-Ausweis im Scheckkartenformat nach Mockup, als PNG und als Druckseite. Erkennbar als Ausweis, erkennbar als Spaß.
- Dienstgrade nach gültigen Niesern seit der Vereidigung, Ehrentitel „Schnupfkanzler“ für die Amtsleitung.
- Dienstjubiläum und Beförderungen im Amtsblatt, Bescheide zu jedem Urteil.

## Anhang B: Texte (Beispiele, erweiterbar)

Amtssprüche beim Melden:
- „Ihr Nieser wurde unter Aktenzeichen {nr} ordnungsgemäß erfasst.“
- „Gesundheit! Der Vorgang wird bearbeitet.“
- „Nieser eingegangen. Bitte ziehen Sie keine Wartenummer.“
- „Formular N-13 (Niesmeldung) wurde automatisch ausgefüllt.“
- „Der Amtsschimmel wiehert anerkennend.“

Schlagzeilen-Vorlagen fürs Amtsblatt:
- „{Name} niest sich zum {n}. Tagessieg“
- „Pollenalarm in {Büro}: {Gesamt} Nieser an einem Tag“
- „Stempelkarte eingelöst: {Name} sichert sich den Tagessieg“
- „Einspruch stattgegeben: Nieser von {Name} amtlich gestrichen“
- „Freitag, der 13.: Die Katze niest mit“

Kleingedrucktes (Vereidigung, sehr klein): „Mit Absenden dieses Antrags bestätigt die antragstellende Person, dass sie über eine funktionsfähige Nase verfügt, diese ausschließlich zu Nieszwecken im Sinne von §2 einsetzt und sich der Tragweite eines amtlich erfassten Niesers bewusst ist. Gesundheitswünsche Dritter werden nicht erstattet. …“

Ablehnungsbescheid (Antrag will §1 oder §9 ändern): „Ihr Antrag ist unzulässig. §1 und §9 sind für alle Ewigkeit in Stein gemeißelt (vgl. §9 Satz 4). Mit freundlichen Grüßen, Ihre Nieserverwaltung.“

Hinweis beim Regelantrag: „Bestehende Paragraphen ändert nur eine neue Hauptfassung. Hier können Sie eine neue Regel beantragen (§11.5).“

Urkunde: „Diese Urkunde wurde maschinell erstellt und ist ohne Unterschrift gültig.“

Antrag mit zu wenigen Stimmberechtigten: „Für diesen Antrag fehlt das Quorum (§13.2). Bitte vermehren Sie zunächst die Belegschaft.“

Kontrollfragen (richtige Antwort zuerst):

- „Sie niesen, im Raum ist nur ein Besucher. Zählt das?“ → „Nein, Gäste sind keine Zeugen“ / „Ja, Zeuge ist Zeuge“ / „Ja, wenn er unterschreibt“ (§3.3)
- „Sie niesen im Home-Office. Wann zählt das?“ → „Nur, wenn Mitstreiter es live per Video sehen“ / „Immer“ / „Nie“ (§12)
- „Ein Kollege hält Ihnen die Nase zu, der Nieser bleibt aus. Was gilt?“ → „Ich bekomme trotzdem einen Punkt, er verliert einen“ / „Pech gehabt“ / „Er bekommt meinen Punkt“ (§5.1)
- „Sie haben gestern vergessen, einen Nieser einzutragen. Was nun?“ → „Er zählt nicht mehr“ / „Ich trage ihn heute nach“ / „Die Amtsleitung trägt ihn nach“ (§11.3)

Richtig: „Korrekt.“ Falsch: „Falsch. Lesen Sie §… nochmal.“ Vermerk auf dem Ausweis: „NIMMT ES NICHT SO GENAU“.
