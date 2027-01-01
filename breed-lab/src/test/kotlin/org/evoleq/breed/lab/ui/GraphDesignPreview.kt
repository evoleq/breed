package org.evoleq.breed.lab.ui

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

internal fun graphDesignPreview() = graphDesignPreview(
    mutableStateOf(PreviewRevision(syntheticRows(), syntheticGeometry)),
)

/** Gallery and native Showcases exercise the production editor, not a second implementation. */
internal fun graphDesignPreview(source: State<PreviewRevision>, proof: GraphHostProof? = null,
    groupTitleEntry: GroupTitleHostEntry? = null,
) = openLocalGraphEditor(source, proof, groupTitleEntry)
