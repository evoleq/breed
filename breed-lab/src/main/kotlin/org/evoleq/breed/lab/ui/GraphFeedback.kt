package org.evoleq.breed.lab.ui

/** One display projection shared by the rendered UI and its read-only observation. */
internal fun graphFeedbackText(state: GraphPositionState, boundaryProblem: NodeDropProblem?, storageMessage: String): String =
    when (boundaryProblem ?: state.dropProblem) {
        NodeDropProblem.OUTSIDE_GROUP -> if (boundaryProblem != null)
            "Außerhalb der Gruppe · Loslassen setzt den Knoten zurück."
            else "Zum Herausbewegen zuerst aus der Gruppe lösen."
        NodeDropProblem.GROUP_UNAVAILABLE -> "Gruppe nicht verfügbar · Knoten zuerst aus der Gruppe lösen."
        null -> when (state.assignmentProblem) {
            AssignmentProblem.NO_ROOM -> "Kein freier Platz in dieser Gruppe. Layout bleibt unverändert."
            AssignmentProblem.STORAGE_FAILURE -> "Zuordnung nicht gespeichert. Bitte erneut versuchen."
            AssignmentProblem.BUSY -> "Bitte laufende Speicherung abwarten."
            null -> storageMessage
            else -> "Zuordnung nicht möglich. Bitte Menü erneut öffnen."
        }
    }
