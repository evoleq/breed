# Auftrag: GitHub Copilot als dritten Anbieter im Breed-Piloten einrichten

Ausgangspunkt ist der aktuelle `main`. Arbeite auf dem Branch `feature/copilot-pilot`.

## Ziel

Mit `provider=copilot` kann jede Pilot-Rolle mit der Copilot CLI laufen, im
Docker-Container wie bei Codex und Claude. Bestehende Konfigurationen verhalten
sich unverändert.

## Zuerst lesen

- [AGENTS.md](../AGENTS.md) und [CSA-Policy](csa-policy.md), beide verbindlich
- [PR #45](https://github.com/evoleq/breed/pull/45) (Claude, dient als Vorlage) und
  [PR #48](https://github.com/evoleq/breed/pull/48) (Prüfung der Rollen-Einstellungen)
- Module `claude/` und `reply/`, im Modul `pilot/` die Dateien `AgentChoice.kt`,
  `Main.kt` und `PilotConfiguration.kt`
- `Dockerfile`, `compose.claude.yaml`, `compose.sandbox.yaml`, `scripts/check-pilot-host.sh`
- [Host-Einrichtung](pilot-host-onboarding.md) und [Runner](runner.md)

Verwende das Vorhandene wieder. Keine neue Abstraktionsschicht, kein Umbau von
Codex oder Claude.

## Umsetzen

1. Modul `copilot/` mit `CopilotEnvironment`: ein frischer Aufruf pro Schritt.
   Prompt, Antwortformat und Decoder kommen aus `reply/`.
2. `Provider.COPILOT`, `copilotExecutable` und die Rollen-Einstellungen im Piloten.
3. Dockerfile-Ziel `pilot-copilot`: feste Version, Prüfsumme, x64 und ARM.
4. `compose.copilot.yaml` mit eigenem Volume für die Anmeldung. Die Datei lässt sich
   mit den anderen Anbietern und mit `compose.sandbox.yaml` kombinieren.
5. Host-Prüfung, CI (`verify-pilot-hosts.yml`) und Anleitungen erweitern.

## Bekannt über die Copilot CLI

Stand 25.12.2026 laut Dokumentation und Release-Seite. Nicht ausprobiert, bitte selbst prüfen.

- Version 1.0.129 von [github/copilot-cli](https://github.com/github/copilot-cli/releases). SHA-256:
  - `copilot-linux-x64.tar.gz`: `b505a3226876543e5f24a20fe00916b80ece8d349a78e7ab6d37dcb368bddf87`
  - `copilot-linux-arm64.tar.gz`: `cf54443fc1a324fa72eb1a5a94f22f622252b54bf43af7c9d8e892f155ea6701`
- Nützliche Optionen: `-p`, `--output-format json` (JSONL), `--model`, `--no-ask-user`,
  `--no-auto-update`, `--disable-builtin-mcps`, `--available-tools`, `--allow-tool`, `--deny-tool`.
- `COPILOT_HOME` legt den Konfigurationsordner fest. Ohne Schlüsselbund liegt die
  Anmeldung dort im Klartext in `config.json`.
- Eine Option, die für `-p` ein Antwortschema erzwingt, wurde nicht gefunden. Falls es
  keine gibt: Schema in den Prompt schreiben, Antworten streng prüfen und ungültige
  ablehnen. Nicht raten.
- Es gibt eine eingebaute Sandbox (`copilot help sandbox`). Kläre, ob sie sich ohne
  Rückfrage erzwingen lässt.

## Sicherheitsregeln

- Planung und Review dürfen nichts ändern, auch nicht über Shell-Befehle.
- Umsetzung nur in einer Sandbox. Startet sie nicht, bricht der Schritt ab. Niemals
  ohne Sandbox weiterlaufen.
- Shell-Befehle der Rollen dürfen Journal und Anmeldung nicht lesen, Git-Konfiguration
  und Hooks nicht ändern und das Netzwerk nicht erreichen.
- Verboten sind `--allow-all`, `--yolo`, `--no-sandbox`, `privileged` und zusätzliche
  Capabilities.
- Einstellungen aus Nutzerprofil oder Repo dürfen Rechte nicht erweitern.
- Nur `COPILOT_HOME` und `COPILOT_GITHUB_TOKEN` als Anmeldung weitergeben. `GH_TOKEN`,
  `GITHUB_TOKEN` und `COPILOT_PROVIDER_*` nicht weitergeben.
- Lässt sich eine Regel nicht einhalten: diesen Teil weglassen und im PR klar benennen.

## Arbeitsweise

- Auf dem Host nichts installieren. Builds und Tests nur in Docker.
- Keine echte Anmeldung und keine echten Modellaufrufe. Tests nutzen eine Attrappe.
- Tests im Container nicht als root ausführen, sonst schlägt `preflight` fälschlich fehl.
- Keine Tokens, privaten Repos oder persönlichen Daten in Code, Commits oder PR.
  Dieses Repo ist öffentlich.
- Als Commit-Adresse die Adresse aus den bisherigen Commits des Maintainers verwenden.
  Die voreingestellte Git-Adresse vorher prüfen.
- Code, Commits und PR auf Englisch. Nur eigene Container und Volumes aufräumen.

## Fertig, wenn

- [ ] Codex- und Claude-Konfigurationen laufen unverändert, alle bisherigen Tests sind grün.
- [ ] Tests decken ab: gültige, ungültige und abgebrochene Antwort, richtiges Modell je
      Rolle, gemischte Anbieter und getrennte Anmeldungen.
- [ ] Die Host-Prüfung zeigt für Copilot, dass die Sandbox startet und die verbotenen
      Zugriffe wirklich scheitern.
- [ ] Die CI ist grün auf Ubuntu 22.04, 24.04 und ARM.
- [ ] Die Anleitung erklärt Einrichtung, Anmeldung im Container und Grenzen.

## Abgabe

Ein PR gegen `main`: was geht, was nicht geht, was getestet wurde und was offen ist.
Nicht mergen. Bei Widersprüchen oder fehlenden Rechten anhalten und fragen.
