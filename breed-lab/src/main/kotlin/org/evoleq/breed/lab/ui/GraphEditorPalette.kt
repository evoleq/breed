package org.evoleq.breed.lab.ui

import androidx.compose.ui.graphics.Color

internal data class PreviewPalette(
    val background: Color,
    val toolbar: Color,
    val card: MissionCardColors,
    val button: Color,
    val disabled: Color,
    val disabledText: Color,
    val focus: Color,
)

internal val lightPalette = PreviewPalette(
    Color(0xFFF4F7FB), Color(0xFFE7EFF8),
    MissionCardColors(Color.White, Color(0xFFD4DFEC), Color(0xFF17263B), Color(0xFF43556E), Color(0xFFEDF4FC)),
    Color(0xFF164C86), Color(0xFFDCE4EF), Color(0xFF39495E), Color(0xFFFFD166),
)

internal val darkPalette = PreviewPalette(
    Color(0xFF101722), Color(0xFF1A2534),
    MissionCardColors(Color(0xFF1A2534), Color(0xFF60728A), Color(0xFFF0F5FF), Color(0xFFBFCEE1), Color(0xFF293C54)),
    Color(0xFF345D95), Color(0xFF303C4D), Color(0xFFBFCBDA), Color(0xFFFFD166),
)

