# Lizenzen

Die Nieserverwaltung steht unter der [MIT-Lizenz](../LICENSE). Alles Eingebundene ist freie Software mit freizügiger
Lizenz. Pflicht ist nur, die Lizenztexte mitzugeben. Das erledigt der Ordner
[src/main/resources/licenses](../src/main/resources/licenses), er landet im JAR unter `licenses/`.

## Im Fat-JAR

| Komponente                                                                                 | Lizenz                                    |
|--------------------------------------------------------------------------------------------|-------------------------------------------|
| Kotlin Standardbibliothek, kotlin-reflect                                                  | Apache-2.0                                |
| kotlinx.coroutines, kotlinx.html, kotlinx-io, kotlinx-serialization-core, kotlinx-datetime | Apache-2.0                                |
| Ktor                                                                                       | Apache-2.0                                |
| Exposed                                                                                    | Apache-2.0                                |
| sqlite-jdbc (enthält SQLite, Public Domain)                                                | Apache-2.0                                |
| Typesafe Config, Jansi, JetBrains Annotations                                              | Apache-2.0                                |
| Bouncy Castle (bcprov)                                                                     | MIT (Bouncy-Castle-Lizenz)                |
| SLF4J API                                                                                  | MIT                                       |
| Logback                                                                                    | EPL-1.0 oder LGPL-2.1, hier unter EPL-1.0 |

Keine dieser Bibliotheken bringt eine NOTICE-Datei mit, die nach Apache-2.0 weitergegeben werden müsste. Die EPL-1.0
von Logback verlangt bei Weitergabe als Binärdatei den Hinweis, wo der Quellcode zu finden ist. Er steht in
[DRITTANBIETER.txt](../src/main/resources/licenses/DRITTANBIETER.txt).

## Im Repository eingebunden

| Datei                         | Komponente      | Lizenz                                         |
|-------------------------------|-----------------|------------------------------------------------|
| `static/vendor/htmx.min.js`   | htmx 2.0.11     | 0BSD, ohne Pflichten                           |
| `static/vendor/fonts/ComicNeue-*.woff2` | Comic Neue 2.51 | SIL Open Font License 1.1, `OFL.txt` liegt bei |
| `static/vendor/fonts/Barlow*.woff2` | Barlow und Barlow Condensed 1.422 | SIL Open Font License 1.1, `Barlow-OFL.txt` liegt bei |

Comic Neue und Barlow haben keinen reservierten Schriftnamen. Die OFL erlaubt das Mitliefern in Programmen und das Einbetten in
Dokumente, beim SVG-Download wird die Schrift eingebettet. Verboten ist nur, die Schrift allein zu verkaufen.

## Nur zum Bauen und Testen

Gradle und der Wrapper (Apache-2.0), Shadow (Apache-2.0), JUnit (EPL-2.0). Sie landen nicht im JAR.

## Eigene Inhalte

Schilder, Dienstsiegel, Nasen-Avatare, Texte und Regelwerk sind eigene Werke des Projekts. Die Schilder nennen Arial
nur als Schriftname, die Schrift selbst wird nicht mitgeliefert.

[Zurück zur README](../README.md)
