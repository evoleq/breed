package org.evoleq.breed.lab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun MissionPanel(missions: List<LocalMission>, message: String?, busy: Boolean,
                          onRefresh: () -> Unit, onApprove: (LocalMission) -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Local missions")
        DefaultButton(onClick = onRefresh, enabled = !busy) { Text("Refresh") }
        message?.let { Text(it) }
        if (missions.isEmpty() && !busy) Text("No missions found in .breed-operator/*/pilot.properties for this project.")
        missions.forEach { mission ->
            Text("Mission: ${mission.id}")
            mission.error?.let { Text("Could not load mission: $it") }
            mission.phase?.let { Text("Phase: $it") }
            mission.revision?.let { Text("Revision: $it") }
            if (mission.error == null) {
                Text("Next step: ${mission.next}")
                if (mission.approvalTarget != null) {
                    val label = if (mission.phase == Phase.INITIAL_GATE) "Approve initial plan" else "Approve plan"
                    DefaultButton(onClick = { onApprove(mission) }, enabled = !busy) { Text(label) }
                }
                Text("History")
                if (mission.history.isEmpty()) Text("No events yet.")
                mission.history.forEach { Text(it) }
            }
        }
    }
}
