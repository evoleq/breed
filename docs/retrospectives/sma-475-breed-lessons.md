# Breed-Referenz: Lessons Learned aus SMA-475

Status: dokumentierte Anforderungen für die nächste Breed-Implementierung. Dieses Dokument ändert noch kein Laufzeitverhalten und ist unabhängig von einem bestimmten Rechner, Docker-Setup oder KVM.

## Ziel

Ein späterer Breed-Lauf soll von einem bekannten, reproduzierbaren Zustand aus starten, den aktuellen Stand sichtbar halten und bei Blockern genau eine nächste menschliche oder technische Aktion nennen. Bestätigte Nachweise dürfen nicht erneut kostenintensiv geprüft werden. Ein erfolgreicher Retry darf keinen Fehler als behoben ausgeben.

## 1. Laufmanifest und Wiederverwendung

Jede Mission erhält vor dem ersten Rollenstart ein dauerhaftes Manifest mit:

- Ticket/Mission, Basis- und Zielrevision, Branch und separatem Checkout;
- Modell, Rollenfassung und genehmigten Rollenanweisungen;
- Ausführungsumgebung, Docker-Endpunkt, Image-Referenzen/Digests und Datenbankmodus;
- Verifikationsvertrag, Budget-/Zeitgrenzen und menschlichen Freigabepunkten;
- Pfaden zu unveränderlichen Reports und dem Protokoll-Hash.

Das Manifest ist die Quelle für Resume und Status. Ein bestätigter Stand wird anhand von Mission, SHA, Vertrag und Evidence-Referenz wiederverwendet; er wird nicht stillschweigend erneut geprüft.

## 2. Portable Ausführungsumgebung

- Breed darf keinen lokalen Pfad, Hostnamen, persönlichen IDE-Zugang, KVM oder Standard-Docker-Socket voraussetzen.
- Docker ist ein parametrisierter Boundary: `DOCKER_HOST`/Endpoint, Image-Quelle und Capability-Set kommen aus der Projektkonfiguration.
- Der native Socket kann verwendet werden, wenn er explizit gebunden und vor dem Lauf erreichbar ist. Ein fehlender oder abweichender Endpoint führt zu `BLOCKED`, nicht zu einem stillen Ersatzlauf.
- Die Sandbox braucht eine isolierte Laufzeit (Wegwerf-VM, rootless Container oder gleichwertige geprüfte Boundary), die die erforderlichen Namespaces bereitstellt, ohne Privilegien oder Netzwerkrechte pauschal zu erweitern.
- Scratch und private Laufzeitdaten liegen in einem konfigurierten, schreibbaren Runtime-Verzeichnis. Sie dürfen nicht unter einem schreibgeschützten Bind-Mount oder im Repository liegen.
- Lokale Images werden über einen dokumentierten, reproduzierbaren Import/Build-Schritt bereitgestellt; der Runner meldet Image-Name, Digest und Herkunft.

## 3. Sicherheits- und Autoritätsgates

Die sieben Sicherheitsbereiche werden als portable, einzeln sichtbare Checks ausgeführt:

1. `identity-and-privileges`: Teilnehmeridentität, Rollenbindung und minimale Rechte vor Dispatch prüfen.
2. `workspace-and-private-state`: separaten Checkout, Branch/SHA, private Runtime-Daten und Scratch-Rechte prüfen.
3. `connectivity`: nur konfigurierte Endpunkte, Healthchecks und Zertifikats-/Socket-Bindings verwenden.
4. `limits-and-cleanup`: Quota, Zeitlimits, Prozessgrenzen, Abbruch und Cleanup nachweisen.
5. `authority`: menschliche Freigaben, Empfänger, Gate-ID und Verifikationsvertrag erzwingen.
6. `failure-handling`: Fehler, Flaky-Ergebnis und unklare externe Wirkung getrennt klassifizieren; kein blindes Retry.
7. `controlVerifier`: unabhängigen Verifier an exakten SHA, Vertrag und unveränderlichen Report binden.

Jeder Check liefert `PASS`, `FAIL`, `BLOCKED` oder `UNKNOWN` mit Evidence. `UNKNOWN` ist kein Erfolg. Keine Rolle startet, solange ein erforderlicher Check oder ein menschliches Gate offen ist.

## 4. Sichtbarer Prozesszustand

`status` muss mindestens anzeigen:

- Mission, Branch, SHA und Revision des Journals;
- aktuelle Phase, verantwortliche Rolle und genau eine nächste Aktion;
- offene menschliche Frage/Freigabe mit Ziel-ID;
- Verifikationsstatus und gebundene CI-/Artifact-Referenz;
- bestätigte Nachweise, die wiederverwendet werden;
- Blocker, Quota-Wartezeit und ob ein Retry sicher oder untersagt ist;
- Folge-Tickets und Scope-Abgrenzung.

Die Ausgabe verwendet eindeutige Zustände wie `READY`, `RUNNING`, `WAITING_FOR_HUMAN`, `WAITING_FOR_VERIFICATION`, `BLOCKED`, `DONE` und `DONE_WITH_ACCEPTED_RISK`. Freitext darf keinen Gate- oder Erfolgszustand ersetzen.

## 5. CI-, E2E- und Flaky-Nachweise

- Eine Verification Receipt bindet Repository, vollständigen Commit, Vertrag, Umgebung, CI-Run/Job, Image-Digest, Datenbankzustand und unveränderlichen Report.
- Alte, fremde oder nur branchgleiche Läufe werden abgelehnt.
- Gezielt betroffene Tests laufen zuerst; danach entscheidet das Gate über Gesamtsuite und CI. Befehle, Exitcodes und Laufdauer werden protokolliert.
- `flaky` bedeutet: derselbe Test kann unter derselben Konfiguration einmal bestehen und einmal scheitern. Ein erfolgreicher Retry beweist keine Reparatur.
- Onboarding-Bereitschaft und Banking-Overlay sind getrennte Fehlerklassen. Keine gemeinsame Ursache annehmen und keine pauschalen Sleeps, Force-Klicks, Skips oder schwächeren Assertions verwenden.
- Flaky-/Umgebungsprobleme werden als Folgearbeit mit Ticket-ID übergeben; sie werden nicht durch Wiedereröffnen des fachlichen Kernauftrags oder durch verdeckte Ersatztests verschleiert.

## 6. Fehler, Quota und unsichere Wirkung

- Vor einem Dispatch wird ein `STARTED`-Eintrag atomar persistiert.
- Bei Quota wird mit ursprünglicher Dispatch-ID und frühestem Retry-Zeitpunkt gewartet.
- Bei unklarer externer Wirkung bleibt der Zustand `UNCERTAIN`; der Runner retryt nicht automatisch und verlangt Reconciliation.
- Prozess-, Socket-, Image- oder Scratch-Fehler werden konkret benannt. Ein Ersatzpfad ist nur zulässig, wenn er im Manifest vorab genehmigt und sicherheitlich gleichwertig ist.

## 7. Abschluss, Risiko und Scope

Ein Ticket wird erst als `DONE` markiert, wenn alle erforderlichen Verifikations- und Freigabegates erfüllt sind. Für eine bewusste Ausnahme gibt es eine eigene menschliche Entscheidung:

```text
DONE_WITH_ACCEPTED_RISK
ticket, candidate SHA, fehlendes Gate/CI-Ergebnis,
Begründung, Folge-Tickets, Entscheider und Zeitstempel
```

`DONE_WITH_ACCEPTED_RISK` darf nicht wie eine grüne Lieferung oder behobener Testfehler dargestellt werden. Der Kernauftrag und Folgearbeiten (z. B. fachliche Implementierung versus E2E-Stabilität) werden im Manifest und im Handover getrennt geführt.

## 8. Minimaler Implementierungsschritt

Als erste technische Nachschärfung wird der bestehende Verification Contract um einen persistierten Abschlussdatensatz und eine gebundene CI-Receipt ergänzt. Der Pilot soll danach:

1. vor Rollenstart ein Manifest ausgeben,
2. nach jedem Gate den Zustand und die nächste Aktion anzeigen,
3. bestätigte Evidence wiederverwenden,
4. `DONE` und `DONE_WITH_ACCEPTED_RISK` unterscheiden,
5. Flaky-Befunde mit Folge-Ticket statt Retry-Schleife übergeben.

Erst danach folgen die sieben ControlVerifier-Checks und weitere Provider-/IDE-Integrationen. Alle Implementierungstests bleiben synthetisch und rollenfrei, bis ein menschliches Start-Gate sie freigibt.

## 9. Versuchsprotokoll: Breed-Nachschärfung und Abschluss

Am 19.12.2026 wurde der kleinste freigegebene Breed-Nachschärfungsschritt auf
`feature/breed-close-decision` umgesetzt und veröffentlicht. Der Scope blieb auf
Breed beschränkt; es wurde keine Rolle gestartet.

- PR: [#7 — Persist risk-aware Breed closure decisions](https://github.com/evoleq/breed/pull/7)
- Basis: `release/bees-n-drones-alpha-1`
- geprüfter Head: `17da66b3091e64e9d1efbf92cb031012325cc581`
- Inhalt: persistierter `CloseDecision` mit gebundener `CiReceipt`, sichtbare Zustände
  `DONE`/`DONE_WITH_ACCEPTED_RISK`, Journal-Replay für Format v8 und Regressionstest
  für die akzeptierte Risikobeendigung.

Der erfolgreiche CI-Nachlauf war Workflow `Verify Breed`, Run `50496696111`
(Run-Nr. 61). Beide Jobs waren erfolgreich:

- `lean`: `success`
- `kotlin` (`gradle --no-daemon check`): `success`

Nach dem grünen CI-Nachlauf wurde PR #7 per Squash-Merge angenommen. Der resultierende
Merge-Commit ist `caa18f18ecec843134c36df8458f918a1cd87032`; GitHub meldete
`merged: true` und den PR-Zustand `closed`.

Der lokale, unabhängige `.gitignore`-Eintrag (`/local.properties`) war ausdrücklich
nicht Teil des PRs. Damit sind Implementierung, CI-Nachweis und Merge reproduzierbar
über Branch, vollständige SHAs und die CI-Run-ID dokumentiert.
