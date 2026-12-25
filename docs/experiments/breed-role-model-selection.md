# Entwurf: Modellwahl pro Breed-Rolle

Status: Idee; keine Implementierung oder Modellumstellung beschlossen.

## Rollen-Konfiguration

Jede agentische Rolle erhält eine eigene, explizite Konfiguration. Zunächst sind das Reviewer und Implementor; Human und Verifier führen keine Codex-Session aus. Pro Rolle sollen mindestens Modell, Reasoning-Effort, Zeit- und Kostenbudget, Tool-Berechtigungen und Fallback festgelegt werden. Die effektiven Werte werden vor jedem Dispatch protokolliert. Bestehende `model`-Konfigurationen bleiben als kompatibler Standardwert lesbar.

## Aufgabenabhängige Auswahl

Ein späterer Selektor schätzt für Task, Rolle und verfügbare Modelle die erwartete Erfolgswahrscheinlichkeit, Laufzeit und Kosten. Ein neuronales Netz ist eine zu prüfende Option, sobald genug verlässlich gelabelte Breed-Läufe vorliegen. Bis dahin dient eine einfache, erklärbare Regel als Vergleichsbasis.

Eingaben: Rollen- und Phasenkennung, Task-Typ, Umfang, betroffene Dateien und Sprachen, benötigte Tools, Verifikationsvertrag, Budget und bekannte Modellgrenzen. Keine privaten Task-Inhalte an einen separaten Trainingsdienst senden. Labels beruhen auf unabhängig geprüften Ergebnissen, nicht allein auf der Selbsteinschätzung eines Agenten.

Die Auswahl muss harte Vorgaben für erlaubte Modelle, Datenschutz, Budget und Verfügbarkeit vor jeder Bewertung anwenden. Bei geringer Konfidenz oder fehlenden Daten gilt der konfigurierte Rollen-Standard. Jede Entscheidung speichert Modellkandidaten, geschätzte Werte, Grund, Konfidenz und tatsächliches Ergebnis für spätere Auswertung.

## Prüfung vor Einführung

Historische Missionen nach Zeit auf Trainings- und Testdaten trennen, um Informationslecks zu vermeiden. Gegen feste Rollen-Modelle und einfache Regeln vergleichen. Erfolg an unabhängiger Review und CI, Kosten, Latenz, Retry-Rate und Fehlentscheidungen messen. Zuerst im Schattenmodus ohne Einfluss auf Dispatches ausführen; eine Aktivierung braucht eigene Freigabe und einen Rückweg zum Rollen-Standard.
