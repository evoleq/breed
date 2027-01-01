package org.evoleq.breed.lab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable
internal fun DraftText(
    value: String, color: Color, size: Int = 14, bold: Boolean = false, modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip,
) {
    BasicText(value,modifier,style=TextStyle(color=color,fontSize=size.sp,lineHeight=(size+4).sp,fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Normal),
        maxLines=maxLines,overflow=overflow)
}

/** Compose text measurement owns label bounds; routes and node order are the painted inputs. */
internal fun measuredGraphHitScene(
    nodes: List<DraftNode>, positions: Map<String,Offset>, groups: Map<String,GraphBounds>,
    edges: List<DraftEdge>, routes: Map<String,DraftRoute>, textMeasurer: TextMeasurer, density: Float,
    labelOwners: Map<String,String> = emptyMap(),
): GraphHitScene {
    return GraphHitScene(
        nodes.associate { node -> positions.getValue(node.id).let { node.id to GraphBounds(it.x,it.y,180f,66f) } },
        groups,
        routes.mapValues { (_,r) -> r.points.map { LayoutPoint(it.x,it.y) } },
        routes.mapValues { (id,r) ->
            val size=textMeasurer.measure(edges.first { it.id==id }.label,
                TextStyle(fontSize=11.sp,lineHeight=15.sp)).size
            GraphBounds(r.label.x-28f,r.label.y-9f,size.width/density+6f,size.height/density+6f)
        },
        labelOwners,
    )
}

/** Separate layers retain caller overlays between base edges and labels. */
@Composable
internal fun GraphEdges(
    edges: List<DraftEdge>, routes: Map<String,DraftRoute>, boardOrigin: Offset, density: Float,
    selectedEdge: String?, card: MissionCardColors, modifier: Modifier,
) {
    Canvas(modifier) {
        for(edge in edges) {
            val points=routes.getValue(edge.id).points.map { (it-boardOrigin)*density }
            val ink=if(edge.id==selectedEdge) Color(0xFF3C78B8) else card.secondary
            val path=Path().apply { moveTo(points.first().x,points.first().y);points.drop(1).forEach { lineTo(it.x,it.y) } }
            drawPath(path,ink,style=Stroke(if(edge.id==selectedEdge)3.dp.toPx() else 1.5.dp.toPx(),
                pathEffect=if(edge.pending)PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(),5.dp.toPx())) else null))
            val end=points.last();val before=points[points.lastIndex-1]
            val angle=atan2(end.y-before.y,end.x-before.x);val r=7.dp.toPx()
            val arrow=Path().apply {
                moveTo(end.x,end.y)
                lineTo(end.x-r*cos(angle-.5f),end.y-r*sin(angle-.5f))
                lineTo(end.x-r*cos(angle+.5f),end.y-r*sin(angle+.5f));close()
            }
            drawPath(arrow,ink)
        }
    }
}

@Composable
internal fun GraphLabels(
    edges: List<DraftEdge>, routes: Map<String,DraftRoute>, boardOrigin: Offset, card: MissionCardColors,
    focusModifier: (DraftEdge) -> Modifier,
) {
    for(edge in edges) {
        val label=routes.getValue(edge.id).label-boardOrigin
        // Focus/semantics must observe the same positioned, padded surface as painting and picking.
        DraftText(edge.label,card.secondary,11,modifier=Modifier.offset(label.x.dp-28.dp,label.y.dp-9.dp)
            .then(focusModifier(edge))
            .background(card.surface,RoundedCornerShape(4.dp)).padding(3.dp))
    }
}

/** Display facts only; the caller owns status, selection and authority decisions. */
internal data class GraphNodePresentation(
    val fill: Color, val borderWidth: Dp, val border: Color, val subtitle: String,
)

@Composable
internal fun GraphNodes(
    nodes: List<DraftNode>, positions: Map<String,Offset>, boardOrigin: Offset, card: MissionCardColors,
    presentation: (DraftNode) -> GraphNodePresentation,
    focusModifier: (DraftNode) -> Modifier,
    measurementModifier: (DraftNode) -> Modifier = { Modifier },
    decoration: @Composable (DraftNode, Offset, Boolean) -> Unit = { _, _, _ -> },
) {
    for(node in nodes) {
        key(node.id) {
            val xy=positions.getValue(node.id)-boardOrigin
            val interaction=remember(node.id) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val style=presentation(node)
            Column(Modifier.offset(xy.x.dp,xy.y.dp).size(180.dp,66.dp).then(focusModifier(node))
                .then(measurementModifier(node)).background(style.fill,RoundedCornerShape(10.dp))
                .border(style.borderWidth,style.border,RoundedCornerShape(10.dp))
                .hoverable(interaction)
                .padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                // Keep fixed route/hit bounds; BasicText retains the full value in text semantics.
                DraftText(node.title,card.text,14,true,maxLines=1,overflow=TextOverflow.Ellipsis)
                DraftText(style.subtitle,card.secondary,11,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            decoration(node,xy,hovered)
        }
    }
}
