# Bees ’n’ Drones im Gradle Plugin Portal

**Ergebnis:** [0.1.0-alpha.3](https://plugins.gradle.org/plugin/org.evoleq.bees.n.drones/0.1.0-alpha.3)
ist öffentlich als `latest` sichtbar. Die Auflösung über das Portal allein
war in CI und lokal erfolgreich (Exitcode 0).

## Ausgangslage am 19.12.2026

Das [Plugin Portal](https://plugins.gradle.org/plugin/org.evoleq.bees.n.drones)
zeigte vor dem Upload `0.1.0-alpha.1` als neueste Version. Die direkte
Versionsseite für `0.1.0-alpha.3` lieferte HTTP 400. Dieselbe Alpha.3 war
bereits [auf Maven Central verfügbar](sma-475-maven-central-resolution-test.md).
Der zweite Veröffentlichungsweg soll die bestehende Plugin-ID und Version
auch im Portal auffindbar machen.

## Vorbereitung

1. Den Branch `release/portal-0.1.0-alpha.3` auf dem Central-Stand
   `6cea032` angelegt. Den letzten Portal-Stand `3e64ae8` mit dem
   Release verglichen. Plugin-Quellcode und Projektname waren gleich.
2. Das Publishing-Plugin `com.gradle.plugin-publish:2.2.1`, Website,
   VCS-URL und Tags aus dem früheren Portal-Build übernommen. Die
   bestehende Central-Konfiguration bleibt erhalten. Der Beispiel-Build
   wählt mit `-PbreedPortal` ausschließlich `gradlePluginPortal()`.
3. Mit Gradle 8.14.5, JDK 21 und temporärem Gradle-Home lokal geprüft:

   ```bash
   gradle --no-daemon -p gradle-plugin -PcentralStaging check publishAllPublicationsToCentralStagingRepository publishAllPublicationsToExperimentRepository
   gradle --no-daemon -p examples/bees-n-drones -PbreedCentralStaging --refresh-dependencies help --task writeBreedPilotConfig
   ```

   Beide Befehle hatten Exitcode 0. Javadoc meldete 14 Warnungen,
   `test` meldete `NO-SOURCE`. Die entpackten Java-Klassen stimmten
   bytegenau mit der geprüften Central-JAR überein. Im Deskriptor ergänzte
   das Publishing-Plugin für Configuration Cache und Isolated Projects
   jeweils die Angabe `UNDECLARED`.
4. Workflow-YAML und Shell-Syntax geprüft. Der Versionsvergleich
   akzeptierte den Alpha.3-Branch und lehnte einen simulierten
   Alpha.2-Branch ab. `git diff --cached --check` hatte Exitcode 0.
   Nur die Namen der für Breed freigegebenen Portal-Secrets
   `GRADLE_PUBLISH_KEY` und `GRADLE_PUBLISH_SECRET` abgefragt.

## Veröffentlichung

Der erste Push von [d629ed0](https://github.com/evoleq/breed/commit/d629ed0f8d7f78c0c3c4f69f307c8a768211c869)
auf `release/portal-0.1.0-alpha.3` (Exitcode 0) startete
[Portal-Publishing](https://github.com/evoleq/breed/actions/runs/50519692406)
und [Verify Breed](https://github.com/evoleq/breed/actions/runs/50519692473).
Der [Workflow](../../.github/workflows/bees-n-drones-portal.yml) vergleicht
Branch, Plugin und Beispielversion. Er prüft die lokale Veröffentlichung
und stellt die beiden Zugangsdaten nur für den Portal-Schritt bereit:

```bash
gradle --no-daemon -p gradle-plugin publishPlugins --validate-only
gradle --no-daemon -p gradle-plugin publishPlugins
```

Nur der erste Lauf beim Anlegen des versionsgebundenen Branches kann
veröffentlichen. Spätere Dokumentations-Pushes lösen keinen Upload aus.
Vor einer Wiederholung zuerst die Versionsseite und den Einreichungsstatus
prüfen. Ein erfolgreicher Upload allein belegt noch keine öffentliche
Verfügbarkeit.

## Öffentliche Abnahme

Am 19.12.2026 um 17:51 UTC waren Portal-Validierung und Upload jeweils
mit Exitcode 0 abgeschlossen. Der öffentliche CI-Beispielbuild lief in
einem frischen Gradle-Home in 20 Sekunden durch. Der Release-Job und beide
Prüfungen von Verify Breed (Kotlin und Lean) sind grün. Die Plugin-Übersicht
und die Versionsseite lieferten HTTP 200 und zeigten `0.1.0-alpha.3 (latest)`.

Die lokale Gegenprobe verwendet nur das Portal und keine Zugangsdaten.
Voraussetzungen sind ein vollständiges JDK 21 und Gradle 8.14.5 im PATH.

```bash
env -i PATH="$PATH" JAVA_HOME="$JAVA_HOME" LANG=C.UTF-8 GRADLE_USER_HOME="$(mktemp -d)" \
  gradle --no-daemon -p examples/bees-n-drones --project-cache-dir "$(mktemp -d)" \
  -PbreedPortal --refresh-dependencies --info help --task writeBreedPilotConfig
```

Gradle lud Marker-POM, Implementierungs-POM, Modulmetadaten und Plugin-JAR
von `https://plugins.gradle.org/m2/`. Die Marker-JAR fehlt erwartungsgemäß,
weil der Marker nur ein POM ist. Die Hilfe zeigte den Aufgabentyp
`org.evoleq.breed.gradle.WriteBreedPilotConfig`, Exitcode 0 nach 20 Sekunden.
Die separate Probe mit `-PbreedCentral` und eigenem Cache hatte Exitcode 0
nach 15 Sekunden.

Die SHA-256 der vom Portal geladenen JAR ist
`c66b2a52eb8b6c57bba413f224da3c9cc25a73df69bb54a5344c325747c2de71`.
Gegenüber dem entpackten Central-Artefakt unterscheidet sich nur
`META-INF/gradle-plugins/org.evoleq.bees.n.drones.properties` wie oben
beschrieben. Die beiden Archive haben deshalb unterschiedliche Prüfsummen.
Bei Gradle Dependency Verification die Prüfsumme der gewählten Quelle beachten.

Die Hilfe führte die Konfigurationsaufgabe nicht aus. Keine Mission,
keine Rolle und keine E2E-Tests gestartet. Der Solawi-Checkout blieb unverändert.
