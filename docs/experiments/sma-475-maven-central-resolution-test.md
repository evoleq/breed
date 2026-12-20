# SMA-475: Maven-Central-Auflösungstest

**Stand 19.12.2026** – Maven Central hat beide Module für
`0.1.0-alpha.3` veröffentlicht. Solawi hat die öffentliche Version ohne
GitHub-Packages-Zugang geladen (Exitcode **0**). Die ersten Abschnitte halten die
Fehlversuche vor der Veröffentlichung fest. Das Ergebnis steht unter
[Öffentliche Abnahme](#öffentliche-abnahme).

## Erster Versuch

Prüfen, ob `solawi-bid` den bekannten Breed-Plugin-Stand
`0.1.0-alpha.3` ohne GitHub-Package-Repository und ohne GitHub-Package-
Zugangsdaten auflösen kann. Es wurde keine neue Version veröffentlicht.

## Ablauf

1. Eine Wegwerfkopie von `solawi-bid` wurde unter `/tmp` erstellt. Die
   Originalarbeitskopie blieb unverändert.
2. In der Wegwerfkopie wurde das Repository
   `https://maven.pkg.github.com/evoleq/breed` durch `mavenCentral()` ersetzt.
3. Die bereits festgelegte Version `0.1.0-alpha.3` wurde verwendet.
4. Korrektur zum ersten Test: Die Kopie enthielt eine lokale, unversionierte
   `local.properties` mit Zugangsdatenfeldern. Das zugehörige Repository
   war entfernt. Die Abwesenheit von Zugangsdaten war damit nicht belegt.
   Die Zugriffsrechte der Kopie wurden nachträglich auf den Eigentümer
   beschränkt. Der Folgetest verwendet nur versionierte Dateien.
5. Ausgeführt wurde:

   ```text
   GRADLE_USER_HOME=<wegwerfverzeichnis> ./gradlew --no-daemon --refresh-dependencies help --stacktrace
   ```

   Der erste Aufruf mit dem standardmäßigen Gradle-Home wurde vor der
   Projektauflösung wegen eines schreibgeschützten lokalen Gradle-Verzeichnisses
   abgebrochen. Der reproduzierbare Test wurde anschließend mit einem
   wegwerfbaren `GRADLE_USER_HOME` und freigegebenem Netzwerkzugriff ausgeführt.

## Ergebnis

Exitcode: **1**

Gradle suchte den Plugin-Marker
`org.evoleq.bees.n.drones:org.evoleq.bees.n.drones.gradle.plugin:0.1.0-alpha.3`
unter anderem in:

- Gradle Central Plugin Repository
- Maven Central (`MavenRepo`)
- JitPack
- Google
- Maven Local

und meldete anschließend:

```text
Plugin [id: 'org.evoleq.bees.n.drones', version: '0.1.0-alpha.3'] was not found
```

## Schlussfolgerung

Der Test belegt nicht, dass die Implementierungsbibliothek grundsätzlich nicht
in Maven Central liegt. Er belegt jedoch, dass der für `plugins { ... }`
benötigte Gradle-Plugin-Marker für `0.1.0-alpha.3` über Maven Central/Plugin
Portal nicht auflösbar ist. Für diesen Consumer-Test reicht eine Veröffentlichung
der Implementierungsbibliothek allein daher nicht aus; der Plugin-Marker muss
ebenfalls in einer vom Consumer konfigurierten Repository-Quelle vorhanden sein.

Es wurde keine Rolle gestartet und kein E2E-Test ausgeführt.

## 19.12.2026 – Central-Veröffentlichung und isolierte Wiederholung

Breed basiert auf `c0899c9` (gleicher Dateibaum wie `87b5905`).
Der Consumer ist `doctor-smith/solawi-bid` bei `9efa144d`. Beide Module
sollen zusammen unter der vorhandenen Version `0.1.0-alpha.3` erscheinen.

### Ausgangslage

- [Alpha.1 im Gradle Plugin Portal](https://github.com/evoleq/breed/actions/runs/49981955516)
  und [Alpha.3 in GitHub Packages](https://github.com/evoleq/breed/actions/runs/50510869602)
  hatten jeweils einen erfolgreichen Workflow. Das sind getrennte Ziele.
- Anonyme GETs auf `https://repo.maven.apache.org/maven2/` ergaben HTTP 404
  für das Marker-POM und das Implementierungs-POM sowie die Implementierungs-JAR.
- Org-Secrets für Breed zum Zeitpunkt der Vorbereitung waren
  `GRADLE_PUBLISH_KEY` und `GRADLE_PUBLISH_SECRET`. Keine Central-Secrets
  im Repository oder in einem Breed-Environment. Die ToolKit-Vorlage nutzt
  separate Central-Zugangsdaten. Die SemVer-Läufe 45699105776 und 45686566357
  haben `publish-central` übersprungen. Eine lokale Veröffentlichung ist offen.

### Reproduzierbarer Consumer-Test

1. Mit `git archive 9efa144d` aus dem Consumer eine private Wegwerfkopie
   erzeugen. Keine lokalen Dateien, keine Gradle-Init-Skripte übernehmen.
2. Im Versionskatalog `bees-n-drones` von Alpha.2 auf Alpha.3 setzen.
   In `pluginManagement.repositories` den GitHub-Packages-Block und
   `mavenLocal()` entfernen. Für die beiden Breed-Gruppen ausschließlich
   Maven Central zulassen. Die Quellen der übrigen Plugins bleiben bestehen.

   ```kotlin
   exclusiveContent {
       forRepository { mavenCentral() }
       filter {
           includeGroup("org.evoleq.bees.n.drones")
           includeGroup("org.evoleq.breed")
       }
   }
   ```

3. Auf fehlende `local.properties` und GitHub-Packages-Verweise in den
   Gradle-Dateien prüfen. Mit Gradle 8.14.5, Java 21, leerer Umgebung
   und neuem Cache starten. Im Test wurde die bereits heruntergeladene
   Wrapper-Distribution direkt verwendet. Äquivalent mit dem Wrapper:

   ```bash
   env -i PATH="$PATH" LANG=C.UTF-8 GRADLE_USER_HOME="$(mktemp -d)" \
     ./gradlew --no-daemon --refresh-dependencies --no-configuration-cache --info help
   ```

4. Vor dem Upload endete der Lauf nach 55 s mit Exitcode **1**. Gradle
   meldete `Resource missing` für das Marker-POM auf `repo.maven.apache.org`
   und anschließend `UnknownPluginException` im Root-Build.

### Lokales Staging

Der erste Producer-Lauf brach mit Exitcode 1 ab, da die gewählte Java-21-
Installation keinen Compiler enthielt. Mit vollständigem JDK 21 und Gradle
8.14.5 liefen beide Befehle im Breed-Checkout mit Exitcode **0** durch.

```bash
gradle --no-daemon -p gradle-plugin -PcentralStaging check publishAllPublicationsToCentralStagingRepository
gradle --no-daemon -p examples/bees-n-drones -PbreedCentralStaging help --task writeBreedPilotConfig
```

- `validatePlugins` erfolgreich, `test` meldete `NO-SOURCE`, Javadoc 14 Warnungen.
  Keine Änderungen am Java-Code oder an der Versionsnummer.
- Der generierte Marker hat Packaging `pom` und verweist auf
  `org.evoleq.breed:bees-n-drones:0.1.0-alpha.3`. Beide POMs enthalten
  Lizenz, Projekt, Entwickler und SCM. Zu den beiden POMs kommen JAR,
  Sources, Javadoc und Gradle-Modulmetadaten.
- `bash scripts/bundle-gradle-plugin.sh 0.1.0-alpha.3` in einer isolierten
  Kopie des Stagings mit kurzlebigem Testschlüssel: sechs Signaturen
  verifiziert, vier Prüfsummen je Datei, ZIP-Prüfung erfolgreich, Exitcode
  **0**. Dieses Testarchiv darf nicht hochgeladen werden.
- Lokale Gegenprobe im gleichen Consumer mit exklusiver Quelle
  `forRepository { maven { url = uri("<Breed>/gradle-plugin/build/central-staging") } }`
  und `help --task writeBreedPilotConfig` lieferte den Typ
  `org.evoleq.breed.gradle.WriteBreedPilotConfig`, Exitcode **0** nach 74 s.
  Anschließend wurde die Testkopie auf die exklusive Central-Quelle zurückgestellt.
- YAML-Parsing und Bash-Syntaxprüfungen erfolgreich. Der Upload-Schritt lief
  lokal mit simulierten Portal-Antworten und Platzhalterdaten. `PUBLISHED`
  ergab Exitcode 0, `FAILED` erwartungsgemäß 1. Kein Netzwerkzugriff in
  dieser Simulation. Der Original-Checkout von Solawi blieb unverändert.

### Veröffentlichung und Abnahme

Der [Workflow](../../.github/workflows/bees-n-drones-central.yml) verwendet
die vier für Breed freigegebenen Org-Secrets `CENTRAL_SIGNING_KEY`
(ASCII-armored PGP-Schlüssel), `CENTRAL_SIGNING_PASSWORD`, `CENTRAL_USERNAME`
und `CENTRAL_PASSWORD` (Sonatype-Portal-Token). Die Berechtigung muss beide
Gruppen abdecken. Der öffentliche Signaturschlüssel muss auffindbar sein.
Siehe [Sonatype-Anforderungen](https://central.sonatype.org/publish/requirements/)
und [Publisher API](https://central.sonatype.org/publish/publish-portal-api/).

1. Der erste Push auf `release/central-0.1.0-alpha.3` löst die Veröffentlichung
   aus. Branchversion und Buildversion müssen übereinstimmen. Nur HTTP 404 an
   allen drei Zielpfaden erlaubt das Staging. Die CI baut neu und signiert
   ausschließlich im Signaturschritt.
2. Der Workflow übermittelt das Bundle einmal im Modus `AUTOMATIC` und
   protokolliert die Deployment-ID. Bei unklarem Uploadstatus zuerst den
   Portal-Eintrag prüfen. Keinen weiteren Upload auf Verdacht auslösen.
3. Nach `PUBLISHED` lädt der Beispiel-Build das Plugin mit `-PbreedCentral`
   aus einem leeren Cache. Für die Abnahme den Consumer-Test mit neuem Cache
   wiederholen und die Herkunft beider Module in der Gradle-Ausgabe prüfen.

**Stand vor dem Upload:** Die vier Central-Secrets sind für Breed noch
nicht verfügbar. Es gibt keine Deployment-ID und keinen öffentlichen
Erfolgsnachweis. Keine Rolle, keine Mission und kein E2E-Lauf gestartet.

### GitHub und Zugangsvorbereitung

- [Commit 3e5ea9d](https://github.com/evoleq/breed/commit/3e5ea9dd6382344c5aae63637e8abd9d7061d0f5)
  auf `release/breed-central-alpha3` gepusht (Exitcode 0).
  [Verify Breed 50513661354](https://github.com/evoleq/breed/actions/runs/50513661354)
  meldete Erfolg für Kotlin und Lean. Der Vorbereitungsbranch löst
  keinen Upload aus.
- Die GitHub-Organisation erlaubt die Verwaltung von Actions-Secrets.
  Für die neuen Einträge ist die Auswahl auf das Repository `breed`
  beschränkt. Keine neuen Zugriffsrechte für den Consumer erforderlich.
- In den geprüften lokalen Gradle-, Maven- und Evoleq-Konfigurationsdateien
  wurden keine Central-Zugangsdaten gefunden. Der lokale GnuPG-Standardordner
  enthielt keine privaten Schlüsseldateien. Es wurden keine Werte protokolliert.
  Ein bestehender [Portal-Token](https://central.sonatype.org/publish/generate-portal-token/)
  ist in Sonatype nach Schließen des Dialogs nicht erneut abrufbar.
- [Protokollstand 973fe0e](https://github.com/evoleq/breed/commit/973fe0eed27ead2788ae6b47bad3468e403b5c53)
  auf dem Vorbereitungsbranch veröffentlicht. [Verify Breed 50513880614](https://github.com/evoleq/breed/actions/runs/50513880614)
  war für Lean und Kotlin erfolgreich.
- Die Freigabe umfasst einen eigenen PGP-Schlüssel für `Evoleq Breed Releases`
  ohne persönliche E-Mail, die Veröffentlichung des öffentlichen Teils auf
  `keyserver.ubuntu.com` und auf Breed begrenzte Organisations-Secrets.
  Solyton-Schlüssel bleiben unberührt.
- Erster Eingabeversuch für Portal-Token und Signaturpassphrase:
  Beide lokalen Dialogskripte endeten mit Exitcode 3 vor der Übernahme.
  Kein neuer Schlüssel und keine `CENTRAL_*`-Einträge in der Organisation.
  Die Ursache für das Schließen der Dialoge ist unbekannt.
- Bei getrennter Eingabe wurden `CENTRAL_USERNAME` und `CENTRAL_PASSWORD`
  über die Standardeingabe an die GitHub CLI übergeben (Exitcode 0).
  GitHub bestätigte für jeden Eintrag genau ein freigegebenes Repository,
  `evoleq/breed`. Die erste separate Passphraseneingabe endete mit
  Exitcode 3 vor der Schlüsselerstellung.
- Der nächste Versuch endete bei der Eingabevalidierung mit Exitcode 4.
  Nach Umstellung auf ein einziges verdecktes Eingabefeld wurden der
  separate Signaturschlüssel erzeugt und `CENTRAL_SIGNING_KEY` sowie
  `CENTRAL_SIGNING_PASSWORD` eingerichtet (Exitcode 0). Die Prüfung über
  die GitHub-API ergab für jedes der vier Secrets ausschließlich `evoleq/breed`.
- Öffentlicher Schlüssel `Evoleq Breed Releases`, RSA 4096, gültig bis
  18.12.2028. Vor Ablauf die Signierung erneuern. Der verschlüsselte
  private Schlüssel und das Widerrufszertifikat bleiben außerhalb des
  Repositories. Upload mit GnuPG über HKPS und anonymer Abruf in einen
  separaten Schlüsselbund jeweils mit Exitcode 0. Der
  [öffentliche Fingerabdruck](https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x49914C4B0FD66521BDBA721F4E7B5784B781AA4A)
  stimmt mit `49914C4B0FD66521BDBA721F4E7B5784B781AA4A` überein.
- Der Push von `973fe0eed27ead2788ae6b47bad3468e403b5c53` auf
  `release/central-0.1.0-alpha.3` (Exitcode 0) startete
  [Central-Publishing](https://github.com/evoleq/breed/actions/runs/50515289708)
  und [Verify Breed](https://github.com/evoleq/breed/actions/runs/50515289869).
- Kotlin und Lean sowie Staging, Beispiel und alle sechs Signaturen waren
  erfolgreich. Sonatype akzeptierte das Bundle und meldete für Deployment
  `fdd14645-e831-4f6e-8cc3-18dd0f780a01` erst `VALIDATING`, dann `FAILED`
  (Exitcode 1). Für jede Signatur fehlte dem Validator der öffentliche
  Schlüssel. Ubuntu lieferte denselben Fingerabdruck sowohl per Schlüssel-ID
  als auch per Fingerabdruck. Der öffentliche Gradle-Schritt wurde übersprungen.
- Mit Freigabe wurde derselbe öffentliche Schlüssel zusätzlich an
  [keys.openpgp.org](https://keys.openpgp.org/vks/v1/by-fingerprint/49914C4B0FD66521BDBA721F4E7B5784B781AA4A)
  übermittelt und anonym anhand des Fingerabdrucks bestätigt (beide Exitcode 0).
  Dort fehlte die Benutzerkennung im Abruf. GnuPG warnte über einen fehlenden
  Verschlüsselungsunterschlüssel. Der Schlüssel dient der Signatur.
- Für diesen Fehlerfall kann ein neuer Branch
  `release/central-<Version>-retry-<Deployment-ID>` die Veröffentlichung
  wiederholen. Die CI prüft Duplikate, Deployment-ID, Status und beide
  betroffenen Koordinaten vor dem erneuten Upload. Simulation mit der
  Fehlermeldungsstruktur des ersten Versuchs: `FAILED` erlaubt den Upload,
  `PUBLISHED` und `VALIDATING` sperren ihn. YAML- und Bash-Prüfungen erfolgreich.
- [Zweiter Versuch](https://github.com/evoleq/breed/actions/runs/50515748637)
  von `d3a2444` am 19.12.2026 um 17:13 UTC. Die
  [CI](https://github.com/evoleq/breed/actions/runs/50515748615) war grün.
  Staging, Beispiel, sechs Signaturen und die Prüfung des vorigen Fehlers
  waren erfolgreich. Deployment `ba2befed-78a8-4f95-9542-6c1dd2fe083f`
  ging von `VALIDATING` auf `FAILED` (Exitcode 1). Dieselbe Meldung zur
  Schlüsselsuche betraf alle sechs Dateien. Die Ursache ist nicht bestätigt.
- Als zusätzliche Prüfung lädt der Runner den öffentlichen Schlüssel von
  Ubuntu in einen eigenen Schlüsselbund und verifiziert jede Signatur
  im fertigen ZIP gegen den freigegebenen Fingerabdruck. Bei Rotation
  muss der Fingerabdruck im Workflow aktualisiert werden. Der lokale Test
  mit dem öffentlichen Testschlüssel ergab sechs gültige Signaturen,
  Exitcode 0. Die Wiederholungslogik bestand die drei Statusprüfungen erneut.

## Öffentliche Abnahme

Nach einer Wartezeit bestätigten beide Schlüsselserver nochmals denselben
Fingerabdruck. Der Push von `e9e187c393968798c581f24ed3b37fb82da40a09`
auf den Wiederholungsbranch für `ba2befed-78a8-4f95-9542-6c1dd2fe083f`
hatte Exitcode 0. [Kotlin und Lean](https://github.com/evoleq/breed/actions/runs/50517062667)
und der [dritte Release-Lauf](https://github.com/evoleq/breed/actions/runs/50517062675)
waren erfolgreich. Der Runner verifizierte alle sechs Signaturen mit dem
frisch von Ubuntu geladenen Schlüssel. Deployment
`98bb3672-93d1-4dfe-8815-441b36250cbe` ging am 19.12.2026 von
`VALIDATING` (17:26:32 UTC) über `PUBLISHING` zu `PUBLISHED` (17:33:53 UTC).
Die beiden anonymen Zwischenabrufe während `PUBLISHING` ergaben HTTP 404
(curl 22). Der anschließende öffentliche Gradle-Beispielbuild war mit
Exitcode 0 erfolgreich. Welche Verzögerung oder welcher Schlüsselserver
für die vorherigen Fehler maßgeblich war, ist damit nicht geklärt.

Alle sechs Dateien samt `.asc` wurden nach der Veröffentlichung anonym
von `repo.maven.apache.org` heruntergeladen und unabhängig geprüft.
GnuPG bestätigte bei allen sechs `VALIDSIG` für den freigegebenen
Fingerabdruck (Exitcode 0). SHA-256 der veröffentlichten Dateien:

| Datei | SHA-256 |
|---|---|
| [Marker-POM](https://repo.maven.apache.org/maven2/org/evoleq/bees/n/drones/org.evoleq.bees.n.drones.gradle.plugin/0.1.0-alpha.3/org.evoleq.bees.n.drones.gradle.plugin-0.1.0-alpha.3.pom) | `856fbbb63b953807777d47567b87a4aa6d421d0f478c33b96087b5b80a6f44b3` |
| [Implementierungs-POM](https://repo.maven.apache.org/maven2/org/evoleq/breed/bees-n-drones/0.1.0-alpha.3/bees-n-drones-0.1.0-alpha.3.pom) | `be33a5985309b77ed909cf3b35533084c44ed79b261aff30b080a6988e1ef91b` |
| [Plugin-JAR](https://repo.maven.apache.org/maven2/org/evoleq/breed/bees-n-drones/0.1.0-alpha.3/bees-n-drones-0.1.0-alpha.3.jar) | `14d22ceea993a0c59a51acf62817d7e98b50855b2fadd5c3ab8da3a8d0773d88` |
| Modulmetadaten | `a503ee6195384ffbc321235d7356a6aa8cb5d736575c53fe9a0125afaa14f3ec` |
| Sources | `5db5343b0c8f64844ba91f5ded5ef317c244210dab0a646b6cfefa4a5b91dac4` |
| Javadoc | `28647501fcf2766db1dad39d7c6d08a8ec87ffd3e623e89d55714438317adf12` |

### Abnahme in solawi-bid

Für den abschließenden Lauf wurde die oben beschriebene Testkopie mit
`exclusiveContent` für Maven Central, einem neuen Gradle-Home und neuem
Projektcache verwendet. Die Umgebung enthielt nur PATH, JAVA_HOME, LANG
und GRADLE_USER_HOME. Reproduktion mit JDK 21 und Gradle 8.14.5 im PATH:

```bash
env -i PATH="$PATH" JAVA_HOME="$JAVA_HOME" LANG=C.UTF-8 GRADLE_USER_HOME="$(mktemp -d)" \
  gradle --no-daemon --refresh-dependencies --project-cache-dir "$(mktemp -d)" \
  --no-configuration-cache --info help --task writeBreedPilotConfig
```

Gradle lud Marker-POM, Implementierungs-POM, Modulmetadaten und Plugin-JAR
von `repo.maven.apache.org`. Der zusätzliche HEAD auf eine Marker-JAR ergab
erwartungsgemäß keinen Treffer, denn der Marker hat Packaging `pom`.
Die SHA-256 der Plugin-JAR im frischen Cache stimmt mit der oben geprüften
JAR überein. Die Hilfe meldete den Typ
`org.evoleq.breed.gradle.WriteBreedPilotConfig` und `BUILD SUCCESSFUL in 1m 51s`.
**Exitcode 0**. Der Original-Checkout blieb bei `9efa144d` mit Alpha.2
unverändert. Kein Aufruf der Konfigurationsaufgabe, kein Rollenstart, kein E2E.
