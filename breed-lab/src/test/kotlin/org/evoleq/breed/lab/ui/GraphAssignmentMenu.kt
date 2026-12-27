package org.evoleq.breed.lab.ui

internal data class AssignmentMenuChoice(val id: String, val label: String)

/** Display projection only: eligibility and assignment remain owned by the existing flow.
 * Repeated identities produce one control; conflicting titles resolve independently of input order.
 */
internal fun assignmentMenuChoices(names: List<Pair<String, String>>, reservedLabels: Set<String> = emptySet()): List<AssignmentMenuChoice> {
    val unique = names.groupBy({ it.first }, { it.second }).mapValues { (_, titles) -> titles.minOrNull()!! }
    val counts = unique.values.groupingBy { it }.eachCount()
    return unique.toSortedMap().map { (id, title) ->
        AssignmentMenuChoice(id, if (counts.getValue(title) > 1 || title in reservedLabels) "$title · $id" else title)
    }
}

/** Use the same collision-aware names in the confirmation as in the menus. */
internal fun assignmentConfirmationText(request: GraphPositionAction.Assign, names: Map<String,String>, nodeTitle: String): String {
    val labels=assignmentMenuChoices(names.toList()).associate { it.id to it.label }
    val source=(request.expected.memberships[request.node] as? LayoutMembership.Group)?.id
    return "$nodeTitle: ${labels[source] ?: source} → ${labels[request.target] ?: request.target}"
}
