package org.evoleq.breed.lab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.evoleq.breed.core.Command
import org.evoleq.breed.lab.Approval
import org.evoleq.breed.lab.MissionView
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun MissionPanel(view: MissionView, onApprove: (Approval) -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Synthetic mission")
        Text("Phase: ${view.phase}")
        Text("Revision: ${view.revision}")
        view.approval?.let { approval ->
            Text("Available transition: ${view.phase} → ${approval.destination}")
            DefaultButton(onClick = { onApprove(approval) }) {
                Text("Approve initial plan")
            }
        }
        Text("Observed history")
        view.history.forEach { entry ->
            val action = when (entry.event.command) {
                is Command.Propose -> "Plan proposed"
                is Command.Approve -> "Plan approved"
                else -> entry.event.id
            }
            Text("$action · ${entry.from} → ${entry.to}")
        }
    }
}
