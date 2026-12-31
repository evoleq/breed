package org.evoleq.breed.lab.ui

internal enum class ConnectionShowcaseMode { UNATTENDED, GUIDED, MANUAL }
internal fun connectionShowcaseMode(value: String?): ConnectionShowcaseMode? = when(value) {
    null -> null
    "unattended" -> ConnectionShowcaseMode.UNATTENDED
    "guided" -> ConnectionShowcaseMode.GUIDED
    "manual" -> ConnectionShowcaseMode.MANUAL
    else -> throw IllegalArgumentException("BREED_CONNECTION_MODE must be unattended, guided or manual")
}

internal fun connectionInputEnabled(mode: ConnectionShowcaseMode?) = mode != null
internal fun connectionDriverEnabled(mode: ConnectionShowcaseMode?) = mode == ConnectionShowcaseMode.UNATTENDED || mode == ConnectionShowcaseMode.GUIDED

internal fun captionVariant(value: String?): CaptionVariant =
    if(value=="A") CaptionVariant.A else CaptionVariant.B


/** Immutable local diagram input. No Breed execution capabilities are supplied. */
internal interface GraphEditorTemplate {
    val scope: String
    val revision: PreviewRevision
    val layout: GraphLayout
    val groups: List<LayoutGroupSpec>
}
