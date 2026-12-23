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
    val badge: String,
    val instruction: String,
    val detailTitle: String,
    val detail: String,
    val message: MissionStatusMessage? = null,
    val variant: GalleryVariant? = null,
    val responsibleRole: Role? = phase.actor,
    val outcome: String = "",
) {
    fun tone(viewer: GalleryViewer): BadgeTone = when {
        phase == HALTED || phase == DONE_WITH_ACCEPTED_RISK || variant == GalleryVariant.QUOTA_WAIT ->
            BadgeTone.WARNING
        phase == DONE -> BadgeTone.SUCCESS
        responsibleRole == HUMAN && viewer == GalleryViewer.OWNER -> BadgeTone.ACTION
        else -> BadgeTone.INFO
    }

    fun card(
        dark: Boolean = false,
        viewer: GalleryViewer = GalleryViewer.OWNER,
        context: ResponsibilityContext = ResponsibilityContext.CURRENT,
    ): MissionStatusCard {
        val tone = tone(viewer)
        val replay = context == ResponsibilityContext.REPLAY
        val colors = tone.colors(dark, replay)
        val guidance = when {
            replay -> "Read-only"
            viewer == GalleryViewer.OBSERVER && responsibleRole == HUMAN -> "Der Mission Owner entscheidet."
            else -> instruction
        }
        val label = if (replay) "Verlauf · $badge" else badge
        return MissionStatusCard(
            title, label, colors.ink, colors.fill,
            responsibleRole?.label ?: outcome,
            guidance, detailTitle, detail, message,
            responsibilityContext = context,
        )
    }
}

internal enum class GalleryViewer { OWNER, OBSERVER }

internal data class BadgeColors(val ink: Color, val fill: Color) {
    fun muted(retain: Float) = BadgeColors(ink.muted(retain), fill.muted(retain))

    // Move toward a neutral of similar brightness without reducing text opacity.
    private fun Color.muted(retain: Float): Color {
        val gray = 0.21f * red + 0.72f * green + 0.07f * blue
        fun tint(channel: Float) = gray + (channel - gray) * retain
        return Color(tint(red), tint(green), tint(blue))
    }
}

internal enum class BadgeTone(
    private val light: BadgeColors,
    private val dark: BadgeColors,
) {
    INFO(
        BadgeColors(Color(0xFF124F8B), Color(0xFFDEEEFF)),
        BadgeColors(Color(0xFFBDDEFF), Color(0xFF1E416B))),
    ACTION(
        BadgeColors(Color(0xFF873900), Color(0xFFFFE6C7)),
        BadgeColors(Color(0xFFFFD1A0), Color(0xFF63320E))),
    WARNING(
        BadgeColors(Color(0xFF9B1C32), Color(0xFFFFE1E6)),
        BadgeColors(Color(0xFFFFC5CC), Color(0xFF642635))),
    SUCCESS(
        BadgeColors(Color(0xFF0C6034), Color(0xFFD8F6E5)),
        BadgeColors(Color(0xFFB6F4D1), Color(0xFF154C36)));

    fun colors(darkTheme: Boolean, replay: Boolean): BadgeColors {
        val pair = if (darkTheme) dark else light
        return when {
            replay -> pair.muted(retain = 0.40f)
            this == SUCCESS -> pair.muted(retain = 0.60f)
            else -> pair
        }
    }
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
    GalleryExample(REVIEWER_PLAN, "Reviewer plant", "Planung",
        "Unabhängigen Erstplan erarbeiten.", "Auftrag liegt vor",
        "Für die Galerie sollen geeignete Vorschauwege verglichen werden."),
    GalleryExample(INITIAL_GATE, "Erstplan prüfen", "Freigabe offen",
        "Über den Erstplan des Reviewers entscheiden.", "Plan von Reviewer/Alex",
        "Zuerst die Compose-Galerie erproben, später die IDE-Integration prüfen.",
        note(REVIEWER, HUMAN, "Alex", "Die Galerie nutzt ausschließlich Beispieldaten.", "Hinweis · Keine Antwort erforderlich")),
    GalleryExample(IMPLEMENTOR_PLAN, "Umsetzung planen", "Planung",
        "Eine eigene Umsetzung vorschlagen.", "Erstplan freigegeben",
        "Die gemeinsame Oberfläche soll auch ohne laufende IDE sichtbar sein."),
    GalleryExample(REVIEWER_DIALOGUE, "Vorschlag begutachten", "Abstimmung",
        "Den Vorschlag des Implementors prüfen und den gemeinsamen Plan ausarbeiten.", "Entwurf des Implementors",
        "Ein gemeinsames Layout soll die Darstellung für beide Hosts liefern.",
        note(IMPLEMENTOR, REVIEWER, "Chris", "Reicht ein einziger Renderer mit austauschbaren Bedienelementen?", "Zum Umsetzungsvorschlag")),
    GalleryExample(IMPLEMENTOR_DIALOGUE, "Plan abstimmen", "Abstimmung",
        "Dem aktuellen Vorschlag zustimmen oder ihn überarbeiten.", "Gemeinsamer Entwurf",
        "Die Vorschau soll echte Anordnung und synthetische Eingaben kombinieren.",
        note(REVIEWER, IMPLEMENTOR, "Alex", "Bitte berücksichtige auch die Darstellung bei 240 Pixeln.", "Zum gemeinsamen Entwurf")),
    GalleryExample(PLAN_GATE, "Gesamtplan freigeben", "Freigabe offen",
        "Über den gemeinsam vereinbarten Plan entscheiden.", "Beide Rollen haben sich geeinigt",
        "Geplant sind die adaptive Anordnung, eine erste Missionskarte und ein visueller Vergleich."),
    GalleryExample(IMPLEMENT, "Umsetzung", "Geplant",
        "Den freigegebenen Schritt umsetzen.", "Nächste Änderung",
        "Bei Platzmangel soll der Status unter die Schaltfläche wechseln."),
    GalleryExample(QUESTION, "Rückfrage", "Antwort offen",
        "Über die Position des nächsten Schritts entscheiden.", "Rückfrage zur Missionskarte",
        "Die Umsetzung wartet auf eine Antwort.",
        note(IMPLEMENTOR, HUMAN, null, "Soll der nächste Schritt direkt unter dem Kartentitel stehen, damit er auch bei wenig Platz sichtbar ist?", "Antwort erforderlich · Danach zurück zur Umsetzung")),
    GalleryExample(VERIFICATION, "Verifikation", "Nachweis offen",
        "Prüfergebnis für den übergebenen Stand liefern.", "Übergabe an den Reviewer",
        "Der Reviewer ist Empfänger der Übergabe. Zuerst wird der Prüfnachweis benötigt.",
        note(IMPLEMENTOR, REVIEWER, "Chris", "Der Kartenentwurf liegt zur Begutachtung bereit.", "Übergabe · Keine Antwort des Owners erforderlich")),
    GalleryExample(REVIEW, "Begutachtung", "Review offen",
        "Die Änderung und ihre Nachweise unabhängig prüfen.", "Prüfergebnis liegt vor",
        "Der Reviewer kann die Änderung akzeptieren oder zur Korrektur zurückgeben."),
    GalleryExample(FINAL_GATE, "Abnahme", "Abnahme offen",
        "Nachweise prüfen und über den Abschluss entscheiden.", "Review angenommen",
        "Die unabhängige Begutachtung ist abgeschlossen. Die Mission wartet noch auf die menschliche Abnahme.",
        note(REVIEWER, HUMAN, "Alex", "Die Karte bleibt auch im schmalen Fenster lesbar. Ich empfehle die Abnahme.", "Empfehlung · Entscheidung steht noch aus")),
    GalleryExample(DONE, "Abgeschlossen", "Erledigt",
        "Die Mission ist beendet.", "Ergebnis", "Die geprüfte Änderung wurde abgenommen. Der Verlauf bleibt lesbar.",
        outcome = "Keine Aktion offen"),
    GalleryExample(DONE_WITH_ACCEPTED_RISK, "Restrisiko akzeptiert", "Erledigt mit Restrisiko",
        "Die Nacharbeit ist separat vermerkt.", "Akzeptierte Abweichung",
        "Die CI ist fehlgeschlagen. Das Restrisiko wurde bewusst angenommen und mit einer Folgeaufgabe verknüpft.",
        outcome = "Keine Aktion in dieser Mission"),
    GalleryExample(HALTED, "Angehalten", "Limit erreicht",
        "Vor einer Fortsetzung muss das weitere Vorgehen geklärt werden.", "Grund des Stopps",
        "Das vereinbarte Rundenlimit wurde erreicht.", outcome = "Kein automatischer Folgeschritt"),
    GalleryExample(IMPLEMENT, "Ausführung bestätigt", "In Bearbeitung",
        "Der Auftrag wurde übernommen. Auf das Ergebnis warten.", "Ausführung erfasst",
        "Ein Start ist belegt. Ein Abschluss steht noch aus.", variant = GalleryVariant.EXECUTION_CONFIRMED),
    GalleryExample(IMPLEMENT, "Kontingent erschöpft", "Wartet auf Kontingent",
        "Der automatische Versuch steht noch aus.", "Umsetzung pausiert",
        "Ein neuer Versuch ist erst nach Freigabe des Kontingents möglich.",
        variant = GalleryVariant.QUOTA_WAIT, responsibleRole = null, outcome = "Warten"),
    GalleryExample(IMPLEMENT, "Korrektur", "Korrektur offen",
        "Den gemeldeten Fehler beheben und erneut übergeben.", "Review zurückgegeben",
        "Die Verifikation des geänderten Stands steht danach erneut an.",
        note(REVIEWER, IMPLEMENTOR, "Alex", "Der Status überlappt bei schmalen Karten die Schaltfläche.", "Korrekturauftrag"),
        variant = GalleryVariant.CORRECTION),
    GalleryExample(PLAN_GATE, "Feedback offen", "Freigabe blockiert",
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

private fun GalleryExample.viewerBadge(condition: PanelCondition, viewer: GalleryViewer): String? {
    if (condition == PanelCondition.COMMUNICATION || condition == PanelCondition.REPLAY) return null

    val ownerBadge = when (phase) {
        QUESTION -> "Deine Antwort"
        INITIAL_GATE, PLAN_GATE, FINAL_GATE -> if (variant == null) "Deine Freigabe" else return null
        else -> return null
    }
    return when (viewer) {
        GalleryViewer.OWNER -> ownerBadge
        GalleryViewer.OBSERVER -> "Wartet auf Owner"
    }
}

internal fun previewPanel(
    mission: LocalMission,
    example: GalleryExample,
    condition: PanelCondition,
    refreshCount: Int,
    statusOnly: Boolean,
    dark: Boolean = false,
    viewer: GalleryViewer = GalleryViewer.OWNER,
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
        val context = if (condition == PanelCondition.REPLAY) ResponsibilityContext.REPLAY
            else ResponsibilityContext.CURRENT
        val baseCard = example.card(dark, viewer, context)
        val original = example.viewerBadge(condition, viewer)?.let { baseCard.copy(badge = it) } ?: baseCard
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
            PanelCondition.STALE, PanelCondition.RETAINED_BUSY -> {
                val stale = condition == PanelCondition.STALE
                val tone = if (stale) BadgeTone.WARNING else BadgeTone.INFO
                val colors = tone.colors(dark, replay = false)
                original.copy(
                    badge = if (stale) "Veraltete Daten" else "Aktualisierung läuft",
                    badgeInk = colors.ink,
                    badgeFill = colors.fill,
                    instruction = "Letzter bekannter Stand · Bitte aktuelle Daten abwarten.",
                )
            }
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
