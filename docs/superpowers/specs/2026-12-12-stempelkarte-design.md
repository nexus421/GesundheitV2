# Stempelkarte statt Doppelnieser-Joker (Regelwerk 3.0)

## Warum

Der Joker (einmal pro Tag zählt ein Doppelnieser zwei) wurde als unfair empfunden. Neu zählt jeder Doppelnieser
einfach und gibt einen Stempel. Volle Karten werden gezielt eingelöst. Das ist schwächer, aber gleichmäßiger.
Bisher wurde nicht ernsthaft gespielt, alle beginnen bei 0.

## Regel (§3.4 in Fassung 3.0)

- Ein markierter Doppelnieser zählt 1 und gibt 1 Stempel, kein Tageslimit. Die 3-Sekunden-Regel bleibt.
- Eine Karte ist mit `n` Stempeln voll (Startparameter `--stempelkarte`, Standard 5), danach beginnt eine neue.
- Eine volle Karte bringt beim Einlösen +1 Nieser für heute. Nur während der eigenen Arbeitszeit (Arbeitsort
  gesetzt) und nur mit mindestens einem eigenen gültigen Nieser an diesem Tag. Kein Faktor, kein Taschentuch.
- Stempel und Karten zählen je Kalenderjahr, sie verfallen also am Jahresende.
- Ein gestrichener Doppelnieser verliert seinen Stempel. Eine eingelöste Karte bleibt eingelöst, der fehlende
  Stempel muss nachgeholt werden.
- Wird der eigene Nieser des Tages später ungültig (keiner mehr gültig), zählt die Einlösung an diesem Tag nicht. Die
  Karte bleibt verbraucht.

## Umsetzung (KISS)

- Keine Schemaänderung an `sneeze`: `weight = 2` bedeutet „als Doppelnieser markiert“. Gezählt wird pro Nieser 1.
- Neue Tabelle `stamp_redemption (id, user_id, day, created_at)` per Migration `V002`.
- Reine Funktion `StampCard(stamps, size, redeemed)`: `full = stamps / size`, `progress = stamps % size`,
  `available = max(0, full - redeemed)`. Stempel = gültige Doppelnieser im laufenden Jahr, berechnet, nicht gespeichert.
  Eine Änderung von `--stempelkarte` gilt dadurch sofort.
- `Scoring`: `raw` = Anzahl gültiger Nieser, `bonus = redeemed` nur wenn `raw > 0`, `points = counted × factor + bonus + sabotage`.
- Regelwerk 3.0 als `regelwerk/3.0.md` mit Platzhalter `{stempelkarte}`, der beim Lesen ersetzt wird. Neue Datenbank:
  direkt 3.0. Bestehende Datenbank ohne Fassung 3.x: 3.0 wird beim Start angelegt, Ehrenregeln ab §14 übernommen. Alle
  unterschreiben neu (vorhandene Logik „Neue Hauptfassung“).
- Heute: Schild zeigt „Karte 3/5“ statt „2× frei“ und „+1 Karte“ nach einer Einlösung. Eigene Stempelkarte mit Knopf
  „Karte einlösen“ (Bestätigung) unter den Schildern. Amtsblatt-Schlagzeile „Stempelkarte eingelöst“ statt Joker.

## Verworfen

- Verfall nach 4 Wochen: verhindert den Sieg an ruhigen Tagen nicht, mehr Buchführung. Ersetzt durch „nur mit eigenem
  gültigem Nieser“.
- Automatischer Bonus am Tag der vollen Karte: weniger spannend. Einlösen nach Wahl gewählt.
- Gespeicherter Stempelzähler: müsste bei Einspruch und Parameteränderung nachgeführt werden. Berechnen ist einfacher.
