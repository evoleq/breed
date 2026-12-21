# Breed Lab Replay

Im Tool Window **Breed Lab → Replay** wählt man unter **Sources** eine
projektlokale Mission. Für eine explizit autorisierte externe Kopie trägt
der Operator den ausgewählten Ordner sowie die erwartete Projekt- und
Missionsidentität ein und wählt **Authorize and inspect**. Diese Angaben
müssen aus der Autorisierung stammen. **Refresh replay** lädt dieselbe
Quelle erneut. **Prev**, **Next** und **Timeline** wechseln zwischen
Kernelrevisionen. Knoten und Transferbeschriftungen öffnen die zugehörigen
Ereignisse im Inspektor. **Fit** setzt Zoom und Verschiebung zurück.

Die Quellenaufnahme benötigt einen lokalen Dateisystemprovider mit
deskriptorrelativem Zugriff. Für die Routing-Provider der gepinnten IDEA
verwendet Lab eine Laufzeitanpassung an deren lokale Pfadzuordnung.
Fehlende Methoden und nichtlokale Zuordnungen führen zur Ablehnung.
Plugin-Verifier und ein installierter Smoke prüfen unterschiedliche
Aspekte dieser Versionsabhängigkeit.

## Reproduktion

JDK 21, Gradle 8.14.3 und IDEA Ultimate 2026.3.0.1
(Build 263.7307.353) verwenden. Im Kandidaten-Checkout ausführen:

```sh
gradle --no-daemon check :runner:runnerTest :breed-lab:test
gradle --no-daemon :breed-lab:buildPlugin :breed-lab:verifyPluginStructure :breed-lab:verifyPlugin :breed-lab:recordLabIde
(cd formalization-lean && lake build)
```

ZIP-Inspektion, Prüfsummen und installierten synthetischen Smoke gemäß
`.github/workflows/verify-lab.yml` ausführen. Den ausgecheckten SHA, den
Kandidaten-SHA, den IDEA-Build und den ZIP-Digest gemeinsam dokumentieren.
Der Smoke umfasst Mission Approval, Synthetic Demo und ein historisches
Replay-Gate mit Refresh und Inhaltsvergleich.

Die private Abnahme erfolgt lokal durch den Operator im isolierten
IDE-Profil mit autorisierten Kopien. Für jede Quelle sämtliche Präfixe,
Auswahl nach Refresh, Reconnect und Neustart, unveränderte Dateimanifeste
und Digests sowie die Bedienung in beiden Themes prüfen. Der bereinigte
Nachweis enthält den Kandidaten-SHA, ZIP-Digest, IDEA-Build, Soll/Ist,
Revisionsabdeckung, GUI-Prüfungen und Quellenimmutabilität.

## Synthetische Regressionen

`LocalMissionsTest` prüft die Nur-Lese-Grenze, das Öffnen derselben
Ereignis-ID aus einem frisch dekodierten Journal und die Unterscheidung
zwischen fehlgeschlagener Verifikation und einem später vom Menschen
akzeptierten Abschlussrisiko. Falls eine gespeicherte Ereignis-ID
inzwischen fehlt, zeigt Replay r0. Ohne gespeicherte Auswahl startet es
bei der neuesten Revision. `GraphRoutesTest` prüft getrennte Anschlüsse
und Spuren für Gegenrichtungen, parallele Verbindungen und Schleifen.
Der Inspektor hält lange Ereignisdetails in einem scrollbaren Bereich.
