package org.evoleq.breed.lab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.evoleq.breed.lab.LocalMission

internal enum class ResponsibilityContext(val heading: String) {
    CURRENT("Next"),
    REPLAY("Next at this revision"),
}

internal data class MissionStatusCard(
    val title: String,
    val badge: String,
    val badgeInk: Color,
    val badgeFill: Color,
    val responsibility: String,
    val instruction: String,
    val detailTitle: String,
    val detail: String,
    val message: MissionStatusMessage? = null,
    val additionalMessages: List<MissionStatusMessage> = emptyList(),
    val responsibilityContext: ResponsibilityContext = ResponsibilityContext.CURRENT,
) {
    val responsibilityHeading: String
        get() = "${responsibilityContext.heading} · $responsibility"
}

internal data class MissionStatusMessage(
    val direction: String,
    val role: String,
    val name: String?,
    val body: String,
    val outcome: String,
)

internal data class MissionCardColors(
    val surface: Color,
    val border: Color,
    val text: Color,
    val secondary: Color,
    val accentSurface: Color,
)

internal fun speakerPrefix(role: String, name: String?): String =
    role + (name?.trim()?.takeIf { it.isNotEmpty() }?.let { "/$it" } ?: "") + ":"

@Composable
internal fun MissionStatusCard(mission: LocalMission, card: MissionStatusCard, colors: MissionCardColors) {
    val shape = RoundedCornerShape(12.dp)
    val body = TextStyle(color = colors.text, fontSize = 14.sp, lineHeight = 20.sp)
    val detail = body.copy(color = colors.secondary, fontSize = 13.sp)
    val heading = body.copy(fontWeight = FontWeight.SemiBold)
    Column(
        Modifier.fillMaxWidth().background(colors.surface, shape)
            .border(1.dp, colors.border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText("${mission.id} · Revision ${mission.revision} · Time unavailable", style = detail)
            BasicText(card.title, style = heading.copy(fontSize = 22.sp, lineHeight = 28.sp))
            BasicText(mission.phase.toString(), style = detail)
            BasicText(
                card.badge,
                modifier = Modifier.background(card.badgeFill, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                style = heading.copy(color = card.badgeInk),
            )
        }
        Column(
            Modifier.fillMaxWidth().background(colors.accentSurface, RoundedCornerShape(8.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            BasicText(card.responsibilityHeading, style = heading)
            BasicText(card.instruction, style = body)
        }
        BasicText(card.detailTitle, style = heading)
        BasicText(card.detail, style = body)
        (listOfNotNull(card.message) + card.additionalMessages).forEach { message ->
            Column(
                Modifier.fillMaxWidth().border(1.dp, colors.border, RoundedCornerShape(8.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BasicText(message.direction, style = detail)
                BasicText(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(speakerPrefix(message.role, message.name))
                    }
                    append(" ")
                    append(message.body)
                }, style = body)
                BasicText(message.outcome, style = detail)
            }
        }
    }
}
