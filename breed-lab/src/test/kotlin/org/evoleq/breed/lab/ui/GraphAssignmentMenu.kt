package org.evoleq.breed.lab.ui

internal data class AssignmentMenuChoice(val id: String, val label: String)

/** Display projection only: eligibility and assignment remain owned by the existing flow.
 * Repeated identities produce one control; conflicting titles resolve independently of input order.
 */
internal fun assignmentMenuChoices(names: List<Pair<String, String>>): List<AssignmentMenuChoice> {
    val unique = names.groupBy({ it.first }, { it.second }).mapValues { (_, titles) -> titles.minOrNull()!! }
    val counts = unique.values.groupingBy { it }.eachCount()
    return unique.toSortedMap().map { (id, title) ->
        AssignmentMenuChoice(id, if (counts.getValue(title) > 1) "$title · $id" else title)
    }
}
