package org.evoleq.breed.lab.ui

import androidx.compose.ui.graphics.Color
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Phase.*
import org.evoleq.breed.core.Role
import org.evoleq.breed.core.Role.*
import org.evoleq.breed.lab.LocalMission

internal enum class GalleryVariant { EXECUTION_CONFIRMED, QUOTA_WAIT, CORRECTION, OPEN_FEEDBACK }

internal data class GalleryExample(
    val phase: Phase,
    val title: String,
    val tone: BadgeTone,
    val badge: String,
    val instruction: String,
    val detailTitle: String,
    val detail: String,
    val message: MissionStatusMessage? = null,
    val variant: GalleryVariant? = null,
    val responsibleRole: Role? = phase.actor,
    val outcome: String = "",
) {
    fun card(dark: Boolean = false) = MissionStatusCard(
        title, badge,
        if (dark) tone.darkInk else tone.ink,
        if (dark) tone.darkFill else tone.fill,
        responsibleRole?.label ?: outcome,
        instruction, detailTitle, detail, message,
    )
}

internal enum class BadgeTone(
    val ink: Color,
    val fill: Color,
    val darkInk: Color,
    val darkFill: Color,
) {
    HUMAN(Color(0xFF8C4300), Color(0xFFFFF0D6), Color(0xFFFFD2A0), Color(0xFF583414)),
    PLAN(Color(0xFF5C39A0), Color(0xFFEEE9FF), Color(0xFFDCC8FF), Color(0xFF433263)),
    WORK(Color(0xFF124F8B), Color(0xFFE2F1FF), Color(0xFFB7DBFF), Color(0xFF203D60)),
    VERIFY(Color(0xFF006664), Color(0xFFDCF6EF), Color(0xFFA0EEE5), Color(0xFF164847)),
    DONE(Color(0xFF146538), Color(0xFFE0F6E8), Color(0xFFBAF0C6), Color(0xFF23492F)),
    RISK(Color(0xFF784B05), Color(0xFFFAF0CB), Color(0xFFF8E398), Color(0xFF4E4217)),
    STOP(Color(0xFFA32A39), Color(0xFFFFE8EB), Color(0xFFFFC2CB), Color(0xFF582D3B)),
}

private val Role.label: String
    get() = when (this) {
        HUMAN -> "Mission Owner"
        REVIEWER -> "Reviewer"
        IMPLEMENTOR -> "Implementor"
        VERIFIER -> "Verifier"
    }

private fun note(from: Role, to: Role, name: String?, body: String, outcome: String) =
    MissionStatusMessage("${from.label} → ${to.label}", from.label, name, body, outcome)

internal val galleryExamples = listOf(
    GalleryExample(REVIEWER_PLAN, "Reviewer plant", BadgeTone.PLAN, "Planung",
        "Unabhängigen Erstplan erarbeiten.", "Auftrag liegt vor",
        "Für die Galerie sollen geeignete Vorschauwege verglichen werden."),
    GalleryExample(INITIAL_GATE, "Erstplan prüfen", BadgeTone.HUMAN, "Freigabe offen",
        "Über den Erstplan des Reviewers entscheiden.", "Plan von Reviewer/Alex",
        "Zuerst die Compose-Galerie erproben, später die IDE-Integration prüfen.",
        note(REVIEWER, HUMAN, "Alex", "Die Galerie nutzt ausschließlich Beispieldaten.", "Hinweis · Keine Antwort erforderlich")),
    GalleryExample(IMPLEMENTOR_PLAN, "Umsetzung planen", BadgeTone.WORK, "Planung",
        "Eine eigene Umsetzung vorschlagen.", "Erstplan freigegeben",
        "Die gemeinsame Oberfläche soll auch ohne laufende IDE sichtbar sein."),
    GalleryExample(REVIEWER_DIALOGUE, "Vorschlag begutachten", BadgeTone.PLAN, "Abstimmung",
        "Den Vorschlag des Implementors prüfen und den gemeinsamen Plan ausarbeiten.", "Entwurf des Implementors",
        "Ein gemeinsames Layout soll die Darstellung für beide Hosts liefern.",
        note(IMPLEMENTOR, REVIEWER, "Chris", "Reicht ein einziger Renderer mit austauschbaren Bedienelementen?", "Zum Umsetzungsvorschlag")),
    GalleryExample(IMPLEMENTOR_DIALOGUE, "Plan abstimmen", BadgeTone.WORK, "Abstimmung",
        "Dem aktuellen Vorschlag zustimmen oder ihn überarbeiten.", "Gemeinsamer Entwurf",
        "Die Vorschau soll echte Anordnung und synthetische Eingaben kombinieren.",
        note(REVIEWER, IMPLEMENTOR, "Alex", "Bitte berücksichtige auch die Darstellung bei 240 Pixeln.", "Zum gemeinsamen Entwurf")),
    GalleryExample(PLAN_GATE, "Gesamtplan freigeben", BadgeTone.HUMAN, "Freigabe offen",
        "Über den gemeinsam vereinbarten Plan entscheiden.", "Beide Rollen haben sich geeinigt",
        "Geplant sind die adaptive Anordnung, eine erste Missionskarte und ein visueller Vergleich."),
    GalleryExample(IMPLEMENT, "Umsetzung", BadgeTone.WORK, "Umsetzung vorgesehen",
        "Den freigegebenen Schritt umsetzen.", "Nächste Änderung",
        "Bei Platzmangel soll der Status unter die Schaltfläche wechseln."),
    GalleryExample(QUESTION, "Rückfrage", BadgeTone.HUMAN, "Antwort offen",
        "Über die Position des nächsten Schritts entscheiden.", "Rückfrage zur Missionskarte",
        "Die Umsetzung wartet auf eine Antwort.",
        note(IMPLEMENTOR, HUMAN, null, "Soll der nächste Schritt direkt unter dem Kartentitel stehen, damit er auch bei wenig Platz sichtbar ist?", "Antwort erforderlich · Danach zurück zur Umsetzung")),
    GalleryExample(VERIFICATION, "Verifikation", BadgeTone.VERIFY, "Nachweis ausstehend",
        "Prüfergebnis für den übergebenen Stand liefern.", "Übergabe an den Reviewer",
        "Der Reviewer ist Empfänger der Übergabe. Zuerst wird der Prüfnachweis benötigt.",
        note(IMPLEMENTOR, REVIEWER, "Chris", "Der Kartenentwurf liegt zur Begutachtung bereit.", "Übergabe · Keine Antwort des Owners erforderlich")),
    GalleryExample(REVIEW, "Begutachtung", BadgeTone.PLAN, "Review ausstehend",
        "Die Änderung und ihre Nachweise unabhängig prüfen.", "Prüfergebnis liegt vor",
        "Der Reviewer kann die Änderung akzeptieren oder zur Korrektur zurückgeben."),
    GalleryExample(FINAL_GATE, "Abnahme", BadgeTone.HUMAN, "Abnahme offen",
        "Nachweise prüfen und über den Abschluss entscheiden.", "Review angenommen",
        "Die unabhängige Begutachtung ist abgeschlossen. Die Mission wartet noch auf die menschliche Abnahme.",
        note(REVIEWER, HUMAN, "Alex", "Die Karte bleibt auch im schmalen Fenster lesbar. Ich empfehle die Abnahme.", "Empfehlung · Entscheidung steht noch aus")),
    GalleryExample(DONE, "Abgeschlossen", BadgeTone.DONE, "Abgeschlossen",
        "Die Mission ist beendet.", "Ergebnis", "Die geprüfte Änderung wurde abgenommen. Der Verlauf bleibt lesbar.",
        outcome = "Keine Aktion offen"),
    GalleryExample(DONE_WITH_ACCEPTED_RISK, "Restrisiko akzeptiert", BadgeTone.RISK, "Mit Restrisiko abgeschlossen",
        "Die Nacharbeit ist separat vermerkt.", "Akzeptierte Abweichung",
        "Die CI ist fehlgeschlagen. Das Restrisiko wurde bewusst angenommen und mit einer Folgeaufgabe verknüpft.",
        outcome = "Keine Aktion in dieser Mission"),
    GalleryExample(HALTED, "Angehalten", BadgeTone.STOP, "Angehalten",
        "Vor einer Fortsetzung muss das weitere Vorgehen geklärt werden.", "Grund des Stopps",
        "Das vereinbarte Rundenlimit wurde erreicht.", outcome = "Kein automatischer Folgeschritt"),
    GalleryExample(IMPLEMENT, "Ausführung bestätigt", BadgeTone.WORK, "In Bearbeitung",
        "Der Auftrag wurde übernommen. Auf das Ergebnis warten.", "Ausführung erfasst",
        "Ein Start ist belegt. Ein Abschluss steht noch aus.", variant = GalleryVariant.EXECUTION_CONFIRMED),
    GalleryExample(IMPLEMENT, "Kontingent erschöpft", BadgeTone.RISK, "Wartet auf Kontingent",
        "Der automatische Versuch steht noch aus.", "Umsetzung pausiert",
        "Ein neuer Versuch ist erst nach Freigabe des Kontingents möglich.",
        variant = GalleryVariant.QUOTA_WAIT, responsibleRole = null, outcome = "Warten"),
    GalleryExample(IMPLEMENT, "Korrektur", BadgeTone.WORK, "Korrektur angefordert",
        "Den gemeldeten Fehler beheben und erneut übergeben.", "Review zurückgegeben",
        "Die Verifikation des geänderten Stands steht danach erneut an.",
        note(REVIEWER, IMPLEMENTOR, "Alex", "Der Status überlappt bei schmalen Karten die Schaltfläche.", "Korrekturauftrag"),
        variant = GalleryVariant.CORRECTION),
    GalleryExample(PLAN_GATE, "Feedback offen", BadgeTone.HUMAN, "Freigabe blockiert",
        "Offenes Feedback klären oder ausdrücklich zurückstellen.", "Rückmeldung zum Plan",
        "Vor der Freigabe muss der Umgang mit der offenen Anforderung feststehen.", variant = GalleryVariant.OPEN_FEEDBACK),
)

internal fun nextGalleryIndex(index: Int): Int = (index + 1) % galleryExamples.size

internal enum class PanelCondition(val label: String, val status: String, val busy: Boolean = false) {
    NORMAL("Normal", ""),
    LOADING("Loading", "Loading synthetic missions…", true),
    RETAINED_BUSY("Retained busy", "Refreshing · showing previous data", true),
    EMPTY("Empty", "Synthetic catalog is empty"),
    LONG_TEXT("Long text", ""),
    MISSING_ERROR("Missing/error", "Synthetic catalog read failed"),
    STALE("Stale data", "Stale · showing previous data"),
    MISSING_ATTRIBUTION("Missing attribution", ""),
    REPEATED_MESSAGES("Repeated messages", ""),
    COMMUNICATION("Communication", "Synthetic conversation · read-only"),
    REPLAY("Replay", "At revision 1 · read-only"),
    ;

    fun next() = entries[(ordinal + 1) % entries.size]
}

internal data class PreviewPanel(
    val missions: List<LocalMission>,
    val card: MissionStatusCard?,
    val status: String,
    val busy: Boolean,
    val showRefresh: Boolean,
)

internal fun previewPanel(
    mission: LocalMission,
    example: GalleryExample,
    condition: PanelCondition,
    refreshCount: Int,
    statusOnly: Boolean,
    dark: Boolean = false,
): PreviewPanel {
    val selectedMission = mission.copy(
        phase = if (statusOnly) mission.phase else example.phase,
        approvalTarget = null,
    )
    val missions = when (condition) {
        PanelCondition.LOADING, PanelCondition.EMPTY -> emptyList()
        PanelCondition.MISSING_ERROR -> listOf(selectedMission.copy(
            phase = null, revision = null, error = "Synthetic snapshot unavailable",
        ))
        else -> listOf(selectedMission)
    }
    val card = if (statusOnly || missions.singleOrNull()?.error != null || missions.isEmpty()) null else {
        val original = example.card(dark)
        val sample = galleryExamples.first { it.phase == INITIAL_GATE }.message!!
        val message = original.message ?: sample
        when (condition) {
            PanelCondition.LONG_TEXT -> original.copy(detail = List(8) { original.detail }.joinToString(" "))
            PanelCondition.MISSING_ATTRIBUTION -> original.copy(
                message = message.copy(name = null),
                additionalMessages = listOf(message.copy(name = " ")),
            )
            PanelCondition.REPEATED_MESSAGES -> original.copy(message = message, additionalMessages = listOf(message))
            PanelCondition.COMMUNICATION -> original.copy(
                message = message,
                additionalMessages = listOf(note(HUMAN, REVIEWER, null,
                    "I have read the synthetic note.", "Recorded message · no reply controls")),
            )
            PanelCondition.REPLAY -> original.copy(
                responsibilityContext = ResponsibilityContext.REPLAY,
                instruction = "Read-only",
            )
            else -> original
        }
    }
    return PreviewPanel(
        missions, card,
        listOf("Synthetic data · Refresh intents: $refreshCount", condition.status)
            .filter { it.isNotEmpty() }.joinToString(" · "),
        condition.busy || refreshCount > 0,
        showRefresh = condition != PanelCondition.REPLAY && condition != PanelCondition.COMMUNICATION,
    )
}
