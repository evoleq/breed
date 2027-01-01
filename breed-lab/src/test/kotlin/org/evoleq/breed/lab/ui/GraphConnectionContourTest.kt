package org.evoleq.breed.lab.ui

import androidx.compose.ui.graphics.Color
import kotlin.test.*

class GraphConnectionContourTest {
    @Test fun hostDefaultsToBAndOnlyASelectsUntintedContour() {
        assertEquals(CaptionVariant.B, captionVariant(null))
        assertEquals(CaptionVariant.B, captionVariant("unknown"))
        assertEquals(CaptionVariant.A, captionVariant("A"))
        assertEquals(CaptionVariant.B, captionVariant("B"))
        for(variant in CaptionVariant.entries) {
            val idle=captionContour(variant,false)
            val hover=captionContour(variant,true)
            assertTrue(idle.stroke>0f)
            assertTrue(hover.stroke>idle.stroke)
            assertEquals(1f,idle.fillAlpha)
            assertEquals(1f,hover.fillAlpha)
            assertEquals(variant==CaptionVariant.B,idle.tintAlpha>0f)
        }
    }

    @Test fun settledInkRemainsNormalWhileAnotherConnectionIsDrawing() {
        val normal=Color(0xFF667788)
        val accent=Color(0xFF94006F)
        assertEquals(normal,connectionInk(normal,accent))
        assertEquals(accent,connectionInk(normal,accent,active=true))
        assertEquals(normal,connectionInk(normal,accent,active=false))
    }

    @Test fun hoverUsesWinningLabelWithoutPressAndExitClearsIt() {
        val source=ConnectionEndpoint.Node("gallery","a")
        val target=ConnectionEndpoint.Node("gallery","b")
        val draft=ConnectionDraft("one",source,target,ConnectionCaption.Text("Water"))
        val bounds=GraphBounds(20f,20f,60f,24f)
        val scene=GraphHitScene(emptyMap(),emptyMap(),emptyMap(),mapOf("connection:one" to bounds))
        val point=LayoutPoint(30f,30f)
        assertEquals("connection:one",hoveredDraftCaption(scene,listOf(draft),point))
        assertNull(hoveredDraftCaption(scene,listOf(draft),null))
        assertNull(hoveredDraftCaption(scene,listOf(draft),LayoutPoint(0f,0f)))
        assertNull(hoveredDraftCaption(scene,listOf(draft.copy(caption=ConnectionCaption.Anchor)),point))
        assertNull(hoveredDraftCaption(scene,listOf(draft.copy(caption=ConnectionCaption.Hidden)),point))
        assertNull(hoveredDraftCaption(scene.copy(nodes=mapOf("cover" to bounds)),listOf(draft),point))
        assertNull(hoveredDraftCaption(scene.copy(labels=mapOf("observed" to bounds)),listOf(draft),point))
    }
}
