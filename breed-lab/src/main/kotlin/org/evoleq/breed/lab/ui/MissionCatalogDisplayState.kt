package org.evoleq.breed.lab.ui

import java.nio.file.Path
import java.util.Collections

/** Exact source identity; neither canonicalizes paths nor carries execution authority. */
internal data class MissionDisplayKey(val config: Path, val missionId: String)

internal enum class MissionDisclosure { Expanded, Collapsed }

internal sealed interface MissionDisplayIntent {
    data class Select(val key: MissionDisplayKey) : MissionDisplayIntent
    data object ClearSelection : MissionDisplayIntent
    data class ToggleDisclosure(val key: MissionDisplayKey) : MissionDisplayIntent
}

/** Only successful listings may remove context. Failure carries no replacement listing. */
internal sealed interface MissionDisplayListing {
    data class Success(val keys: List<MissionDisplayKey>) : MissionDisplayListing
    data object Failed : MissionDisplayListing
}

internal data class MissionDisplayReconciliation(
    val state: MissionCatalogDisplayState,
    val removed: Set<MissionDisplayKey>,
    val ambiguous: Set<MissionDisplayKey>,
)

/** Display only. The host still owns busy/stale status, capabilities and callback revocation. */
internal class MissionCatalogDisplayState private constructor(
    keys: Set<MissionDisplayKey>,
    val selected: MissionDisplayKey?,
    disclosurePreferences: Map<MissionDisplayKey, MissionDisclosure>,
    private val defaultDisclosure: MissionDisclosure,
) {
    // Defensive snapshots prevent callers from mutating a previous display value.
    val keys: Set<MissionDisplayKey> = Collections.unmodifiableSet(keys.toSet())
    val disclosurePreferences: Map<MissionDisplayKey, MissionDisclosure> =
        Collections.unmodifiableMap(disclosurePreferences.toMap())

    constructor() : this(emptySet(), null, emptyMap(), MissionDisclosure.Collapsed)

    fun disclosure(key: MissionDisplayKey): MissionDisclosure? = when {
        key !in keys -> null
        else -> disclosurePreferences[key] ?: defaultDisclosure
    }

    fun apply(intent: MissionDisplayIntent): MissionCatalogDisplayState = when (intent) {
        is MissionDisplayIntent.Select -> if (intent.key in keys)
            MissionCatalogDisplayState(keys, intent.key, disclosurePreferences, defaultDisclosure) else this
        MissionDisplayIntent.ClearSelection -> MissionCatalogDisplayState(keys, null, disclosurePreferences, defaultDisclosure)
        is MissionDisplayIntent.ToggleDisclosure -> when (disclosure(intent.key)) {
            null -> this
            MissionDisclosure.Expanded -> MissionCatalogDisplayState(keys, selected,
                disclosurePreferences + (intent.key to MissionDisclosure.Collapsed), defaultDisclosure)
            MissionDisclosure.Collapsed -> MissionCatalogDisplayState(keys, selected,
                disclosurePreferences + (intent.key to MissionDisclosure.Expanded), defaultDisclosure)
        }
    }

    fun reconcile(listing: MissionDisplayListing): MissionDisplayReconciliation = when (listing) {
        MissionDisplayListing.Failed -> MissionDisplayReconciliation(this, emptySet(), emptySet())
        is MissionDisplayListing.Success -> reconcile(listing)
    }

    private fun reconcile(listing: MissionDisplayListing.Success): MissionDisplayReconciliation {
        val counts = listing.keys.groupingBy { it }.eachCount()
        val ambiguous = counts.filterValues { it > 1 }.keys
        val unique = counts.filterValues { it == 1 }.keys
        val retained = MissionCatalogDisplayState(unique, selected?.takeIf { it in unique },
            disclosurePreferences.filterKeys { it in unique },
            // Count every presented entry, including ambiguous and errored sources.
            if (listing.keys.size == 1) MissionDisclosure.Expanded else MissionDisclosure.Collapsed)
        // Missing and ambiguous sources need different later explanations.
        return MissionDisplayReconciliation(retained, keys - counts.keys, ambiguous)
    }

    override fun equals(other: Any?): Boolean = other is MissionCatalogDisplayState &&
        keys == other.keys && selected == other.selected && disclosurePreferences == other.disclosurePreferences &&
            defaultDisclosure == other.defaultDisclosure

    override fun hashCode(): Int = 31 * (31 * (31 * keys.hashCode() + (selected?.hashCode() ?: 0)) +
        disclosurePreferences.hashCode()) + defaultDisclosure.hashCode()
}
