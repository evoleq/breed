package org.evoleq.breed.lab.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.evoleq.breed.core.Phase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MissionPreviewRegressionTest {
    @Test fun onlyNarrowCurrentOpenPlanGetsPinnedCue() {
        for (example in galleryExamples) for (condition in PanelCondition.entries) {
            assertFalse(showPinnedPlanBadge(false, example, condition), "Wide layout: $example $condition")
            assertEquals(example.phase == Phase.PLAN_GATE && example.variant == null &&
                condition == PanelCondition.NORMAL, showPinnedPlanBadge(true, example, condition))
        }
        val plan = galleryExamples.single { it.phase == Phase.PLAN_GATE && it.variant == null }
        for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
            // The pinned cue consumes the same projected card as the scrolling details.
            assertEquals(if (viewer == GalleryViewer.OWNER) "Deine Freigabe" else "Wartet auf Owner",
                previewPanel(org.evoleq.breed.lab.LocalMission("preview", java.nio.file.Path.of("synthetic"),
                    Phase.PLAN_GATE, 1, "synthetic"), plan, PanelCondition.NORMAL, 0, false, dark, viewer).card?.badge)
        }
    }

    @Test fun focusStrokesSeparateToolbarAndButton() {
        fun contrast(a: Color, b: Color): Double =
            (maxOf(a.luminance(), b.luminance()) + 0.05) / (minOf(a.luminance(), b.luminance()) + 0.05)
        val pairs = listOf(
            "light outer/toolbar" to (previewFocusOuter to lightPalette.toolbar),
            "light inner/outer" to (lightPalette.focus to previewFocusOuter),
            "light inner/button" to (lightPalette.focus to lightPalette.button),
            "dark focus/toolbar" to (darkPalette.focus to darkPalette.toolbar),
            "dark focus/button" to (darkPalette.focus to darkPalette.button),
        )
        for ((name, colors) in pairs) {
            val ratio = contrast(colors.first, colors.second)
            println("$name: $ratio:1")
            assertTrue(ratio >= 3, "$name: $ratio:1")
        }
    }
}
