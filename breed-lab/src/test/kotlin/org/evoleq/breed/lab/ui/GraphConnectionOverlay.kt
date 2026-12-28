package org.evoleq.breed.lab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.*

internal enum class ConnectionCue { OUTLINE, MARKER }

internal fun connectionInk(normal: Color, drawing: Color, active: Boolean = false): Color =
    if(active) drawing else normal

/** Local comparison only; the host owns environment selection. */
internal enum class CaptionVariant { A, B }
internal data class CaptionContour(val stroke: Float, val tintAlpha: Float, val fillAlpha: Float = 1f)
internal fun captionContour(variant: CaptionVariant, hovered: Boolean) = CaptionContour(
    stroke=if(hovered) 1.8f else 1f,
    tintAlpha=if(variant==CaptionVariant.B) .08f else 0f,
)

/** Use the existing winning hit and draft identity; never invent another picking model. */
internal fun hoveredDraftCaption(scene: GraphHitScene, drafts: List<ConnectionDraft>, point: LayoutPoint?): String? {
    val hit=point?.let { graphHitsAt(scene,it,0f).firstOrNull() } as? GraphHit.Label ?: return null
    return hit.id.takeIf { id -> drafts.any { "connection:${it.id}"==id && it.caption is ConnectionCaption.Text } }
}

/** Nested gallery lanes: largest clear exposed gap, ties right/bottom/left/top.
 * Reverse pairs retain their offset on the chosen side. If every lane is blocked,
 * retain the largest-gap lane deterministically; this is not general routing. */
private fun nestedConnectionLane(source: GraphBounds, target: GraphBounds,
    visibleNodes: List<GraphBounds>): Pair<LayoutPoint,LayoutPoint>? {
    fun encloses(a: GraphBounds,b: GraphBounds)=b.x>=a.x && b.y>=a.y &&
        b.x+b.width<=a.x+a.width && b.y+b.height<=a.y+a.height
    val sourceOutside=encloses(source,target)
    val targetOutside=encloses(target,source)
    if(sourceOutside==targetOutside) return null
    val outer=if(sourceOutside) source else target
    val inner=if(sourceOutside) target else source
    val gaps=listOf(outer.x+outer.width-inner.x-inner.width,
        outer.y+outer.height-inner.y-inner.height,inner.x-outer.x,inner.y-outer.y)
    fun lane(side: Int): Pair<LayoutPoint,LayoutPoint> {
        val horizontal=side==1 || side==3
        val tangent=if(horizontal) inner.width else inner.height
        val offset=min(22f,tangent/4f)*(if(sourceOutside) 1f else -1f)
        val x=inner.x+inner.width/2+if(horizontal) offset else 0f
        val y=inner.y+inner.height/2+if(horizontal) 0f else offset
        val ends=when(side) {
            0 -> LayoutPoint(outer.x+outer.width,y) to LayoutPoint(inner.x+inner.width,y)
            1 -> LayoutPoint(x,outer.y+outer.height) to LayoutPoint(x,inner.y+inner.height)
            2 -> LayoutPoint(outer.x,y) to LayoutPoint(inner.x,y)
            else -> LayoutPoint(x,outer.y) to LayoutPoint(x,inner.y)
        }
        return if(sourceOutside) ends else ends.second to ends.first
    }
    val blockers=visibleNodes.filter { it!=source && it!=target }
    fun clear(route: Pair<LayoutPoint,LayoutPoint>): Boolean {
        val (a,b)=route
        // Include the arrow's transverse extent as well as the dashed shaft.
        val left=min(a.x,b.x)-if(a.x==b.x) 5f else 0f
        val right=max(a.x,b.x)+if(a.x==b.x) 5f else 0f
        val top=min(a.y,b.y)-if(a.y==b.y) 5f else 0f
        val bottom=max(a.y,b.y)+if(a.y==b.y) 5f else 0f
        return blockers.none { it.x<right && it.x+it.width>left && it.y<bottom && it.y+it.height>top }
    }
    val ranked=gaps.indices.sortedWith(compareByDescending<Int> { gaps[it] }.thenBy { it })
    return ranked.firstOrNull { gaps[it]>0f && clear(lane(it)) }?.let(::lane) ?: lane(ranked.first())
}

/** Current endpoint bounds are the only geometry authority; no stored pointer route. */
internal fun connectionRoute(source: GraphBounds, target: GraphBounds,
    visibleNodes: List<GraphBounds> = emptyList()): Pair<LayoutPoint,LayoutPoint> {
    nestedConnectionLane(source,target,visibleNodes)?.let { return it }
    fun center(b: GraphBounds)=LayoutPoint(b.x+b.width/2,b.y+b.height/2)
    val a=center(source); val b=center(target)
    fun boundary(bounds: GraphBounds, from: LayoutPoint, to: LayoutPoint): LayoutPoint {
        val dx=to.x-from.x;val dy=to.y-from.y
        if(dx==0f && dy==0f) return from
        val scale=min(if(dx==0f) Float.POSITIVE_INFINITY else bounds.width/2/abs(dx),
            if(dy==0f) Float.POSITIVE_INFINITY else bounds.height/2/abs(dy))
        return LayoutPoint(from.x+dx*scale,from.y+dy*scale)
    }
    return boundary(source,a,b) to boundary(target,b,a)
}

/** Separate lane keeps an observed route visible even for the same directed pair.
 * Intersect the shifted centre line with the actual endpoint rectangles. */
internal fun draftConnectionRoute(source: GraphBounds, target: GraphBounds,
    visibleNodes: List<GraphBounds> = emptyList()): Pair<LayoutPoint,LayoutPoint> {
    nestedConnectionLane(source,target,visibleNodes)?.let { return it }
    val dx=target.x+target.width/2-source.x-source.width/2
    val dy=target.y+target.height/2-source.y-source.height/2
    val distance=hypot(dx,dy)
    if(distance==0f) return connectionRoute(source,target)
    val offset=min(22f,min(min(source.width,source.height),min(target.width,target.height))/4f)
    val ox=-dy/distance*offset; val oy=dx/distance*offset
    fun end(b: GraphBounds, vx: Float, vy: Float): LayoutPoint {
        val x=b.x+b.width/2+ox;val y=b.y+b.height/2+oy
        val tx=if(vx==0f) Float.POSITIVE_INFINITY else (if(vx>0) b.x+b.width-x else b.x-x)/vx
        val ty=if(vy==0f) Float.POSITIVE_INFINITY else (if(vy>0) b.y+b.height-y else b.y-y)/vy
        val t=min(tx,ty)
        return LayoutPoint(x+vx*t,y+vy*t)
    }
    return end(source,dx,dy) to end(target,-dx,-dy)
}

/** Derived only: Anchor has a circle, Text has only its padded mask, Hidden has neither. */
internal data class DraftCaptionGeometry(val anchor: GraphBounds?, val label: GraphBounds?)
internal fun draftCaptionGeometry(caption: ConnectionCaption, route: Pair<LayoutPoint,LayoutPoint>,
    width: Float, height: Float, blocked: List<GraphBounds>, zoom: Float): DraftCaptionGeometry {
    if(caption==ConnectionCaption.Hidden) return DraftCaptionGeometry(null,null)
    val middle=LayoutPoint((route.first.x+route.second.x)/2,(route.first.y+route.second.y)/2)
    if(caption==ConnectionCaption.Anchor) return DraftCaptionGeometry(
        GraphBounds(middle.x-6f/zoom,middle.y-6f/zoom,12f/zoom,12f/zoom),null)
    val dx=route.second.x-route.first.x; val dy=route.second.y-route.first.y
    val distance=hypot(dx,dy)
    val ux=if(distance>0f) dx/distance else 1f
    val uy=if(distance>0f) dy/distance else 0f
    val w=width+6f/zoom; val h=height+4f/zoom
    // Reserve the arrow tip and tail, including the mask's extent along the shaft.
    val extent=abs(ux)*w/2+abs(uy)*h/2
    val travel=(distance/2-extent-10f/zoom).coerceAtLeast(0f)
    fun candidate(offset: Double)=GraphBounds(
        (middle.x.toDouble()+ux.toDouble()*offset-w/2).toFloat(),
        (middle.y.toDouble()+uy.toDouble()*offset-h/2).toFloat(),w,h)
    val label=nearestClearCaption(middle,ux,uy,w,h,travel,blocked,::candidate)
        ?: candidate(0.0)
    return DraftCaptionGeometry(null,label)
}

/** An obstacle forbids an open interval: contact at either end remains legal. */
private data class CaptionBand(val start: Double, val end: Double)

private fun captionAxisBand(origin: Float, direction: Float, size: Float,
    low: Float, high: Float): CaptionBand? {
    if(direction==0f) {
        // Match candidate's rounded lower coordinate and painted Float extent.
        val coordinate=(origin.toDouble()-size/2).toFloat()
        return if(coordinate<high && coordinate+size>low)
            CaptionBand(Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY) else null
    }
    val halfSize=size/2
    val lower=low.toDouble()-halfSize
    val upper=high.toDouble()+halfSize
    val a=(lower-origin)/direction
    val b=(upper-origin)/direction
    return CaptionBand(min(a,b),max(a,b))
}

/** Pure gallery placement: midpoint, then the closest clear interval boundary.
 * Positive shaft offsets win equal distances, preserving the previous tie rule.
 * Float painting/picking bounds are checked after conversion; neighbouring Float
 * coordinates supply boundary candidates when rounding would turn contact into overlap.
 * No feasible painted rectangle retains the caller's deterministic midpoint fallback. */
private fun nearestClearCaption(middle: LayoutPoint, ux: Float, uy: Float,
    width: Float, height: Float, travel: Float, blocked: List<GraphBounds>,
    candidate: (Double)->GraphBounds): GraphBounds? {
    fun overlaps(a: GraphBounds,b: GraphBounds)=a.x<b.x+b.width && a.x+a.width>b.x &&
        a.y<b.y+b.height && a.y+a.height>b.y
    val bands=blocked.mapNotNull { b ->
        val x=captionAxisBand(middle.x,ux,width,b.x,b.x+b.width) ?: return@mapNotNull null
        val y=captionAxisBand(middle.y,uy,height,b.y,b.y+b.height) ?: return@mapNotNull null
        CaptionBand(max(x.start,y.start),min(x.end,y.end)).takeIf { it.start<it.end }
    }
    val limit=travel.toDouble()
    fun feasible(offset: Double)=offset>=-limit && offset<=limit &&
        bands.none { offset>it.start && offset<it.end }
    // Every non-midpoint optimum is a boundary of the closed feasible set.
    val boundaries=(listOf(0.0,-limit,limit)+bands.flatMap { listOf(it.start,it.end) })
        .filter { it.isFinite() && feasible(it) }.distinct()
    fun roundingNeighbours(offset: Double): List<Double> {
        val bounds=candidate(offset)
        fun axis(origin: Float,direction: Float,half: Float,coordinate: Float): List<Double> {
            if(direction==0f) return emptyList()
            return listOf(Math.nextDown(coordinate),Math.nextUp(coordinate)).map {
                (it.toDouble()+half-origin)/direction
            }
        }
        return axis(middle.x,ux,width/2,bounds.x)+axis(middle.y,uy,height/2,bounds.y)
    }
    return boundaries.flatMap { listOf(it)+roundingNeighbours(it) }
        .filter { it>=-limit && it<=limit }.distinct()
        .sortedWith(compareBy<Double> { abs(it) }.thenByDescending { it })
        .map(candidate).firstOrNull { c -> blocked.none { overlaps(c,it) } }
}

/** Transient preview decorations are absent from GraphHitScene. Both cues share this renderer. */
@Composable
internal fun ConnectionOverlay(session: ConnectionSession, scene: GraphHitScene, scope: String,
    available: Boolean, cue: ConnectionCue, pan: Offset, density: Float, zoom: Float, ink: Color, drawingAccent: Color,
    tolerance: Float = 7f/(density*zoom), names: Map<String,String> = emptyMap(),
    presentationZoom: Float = zoom, labelSurface: Color = Color.White,
    captions: Map<String,DraftCaptionGeometry> = emptyMap(),
    resolvedRoutes: Map<String,Pair<LayoutPoint,LayoutPoint>>,
    captionVariant: CaptionVariant = CaptionVariant.B, hoveredCaption: String? = null) {
    val measurer=rememberTextMeasurer()
    val cueScale=1f/presentationZoom
    val gesture=session.gesture
    val candidate=gesture?.let { g -> eligibleConnection(g.source,
        connectionTarget(scope,graphHitsAt(scene,g.current,tolerance).firstOrNull()),
        scene,scope,session.drafts,available) }
    fun name(e: ConnectionEndpoint)="${if(e is ConnectionEndpoint.Group) "Gruppe" else "Knoten"} ${names["${if(e is ConnectionEndpoint.Group) "group" else "node"}:${e.id}"] ?: e.id}"
    val description=(session.drafts.map { "${name(it.source)} → ${name(it.target)} · gerichteter Entwurf" } +
        listOfNotNull(gesture?.let { "${name(it.source)} → ${candidate?.let(::name) ?: "kein gültiges Ziel"} · Vorschau" })).joinToString("; ")
    Canvas(Modifier.fillMaxSize().semantics { contentDescription=description }) {
        fun length(dp: Float)=dp*density*cueScale
        fun screen(p: LayoutPoint)=Offset(p.x,p.y)*(density*zoom)+pan
        fun line(a: LayoutPoint,b: LayoutPoint, tipOnly: Boolean = false, color: Color = connectionInk(ink,drawingAccent)) {
            val start=screen(a);val end=screen(b)
            if(!tipOnly) drawLine(color,start,end,length(2f),pathEffect=PathEffect.dashPathEffect(floatArrayOf(length(8f),length(4f))))
            val angle=atan2(end.y-start.y,end.x-start.x);val r=length(9f)
            val arrow=Path().apply {
                moveTo(end.x,end.y)
                lineTo(end.x-r*cos(angle-.5f),end.y-r*sin(angle-.5f))
                lineTo(end.x-r*cos(angle+.5f),end.y-r*sin(angle+.5f));close()
            }
            drawPath(arrow,color)
        }
        session.drafts.forEach { draft ->
            resolvedRoutes["connection:${draft.id}"]?.let { (start,end) -> line(start,end) }
        }
        // Opaque padded text replaces the shaft beneath it; only Anchor paints a circle.
        session.drafts.forEach { draft ->
            val geometry=captions["connection:${draft.id}"] ?: return@forEach
            geometry.label?.let { label ->
                val caption=draft.caption as? ConnectionCaption.Text ?: return@let
                val top=screen(LayoutPoint(label.x,label.y))
                val text=measurer.measure(caption.value,TextStyle(color=ink,fontSize=(12f*cueScale).sp))
                val contour=captionContour(captionVariant,hoveredCaption=="connection:${draft.id}")
                val size=Size(label.width*density*zoom,label.height*density*zoom)
                // Keep the full rectangular opaque mask and all hit bounds unchanged.
                drawRect(labelSurface.copy(alpha=contour.fillAlpha),top,size)
                val inset=length(contour.stroke)/2
                val contourTop=top+Offset(inset,inset)
                val contourSize=Size((size.width-2*inset).coerceAtLeast(0f),(size.height-2*inset).coerceAtLeast(0f))
                val radius=CornerRadius(length(3f),length(3f))
                if(contour.tintAlpha>0f) drawRoundRect(ink.copy(alpha=contour.tintAlpha),contourTop,contourSize,radius)
                drawRoundRect(ink,contourTop,contourSize,radius,style=Stroke(length(contour.stroke)))
                drawText(text,topLeft=top+Offset(length(3f),length(2f)))
            }
            geometry.anchor?.let { anchor ->
                val center=screen(LayoutPoint(anchor.x+anchor.width/2,anchor.y+anchor.height/2))
                drawCircle(labelSurface.copy(alpha=1f),length(4f),center)
                drawCircle(ink,length(4f),center,style=Stroke(length(1.5f)))
            }
        }
        // Preserve exact arrowheads even when a short shaft cannot fit a full caption.
        session.drafts.forEach { draft ->
            resolvedRoutes["connection:${draft.id}"]?.let { (start,end) -> line(start,end,true) }
        }
        if(gesture!=null) {
            val source=endpointBounds(gesture.source,scene)
            if(source!=null) {
                val bounds=candidate?.let { endpointBounds(it,scene) }
                val end=bounds ?: GraphBounds(gesture.current.x,gesture.current.y,0f,0f)
                val previewRoute=if(bounds!=null) draftConnectionRoute(source,bounds,scene.nodes.values.toList())
                    else connectionRoute(source,end,scene.nodes.values.toList())
                previewRoute.let { (a,b) -> line(a,b,color=connectionInk(ink,drawingAccent,active=true)) }
                if(bounds!=null) {
                    val top=screen(LayoutPoint(bounds.x,bounds.y))
                    if(cue==ConnectionCue.OUTLINE) drawRect(drawingAccent,top,Size(bounds.width*density*zoom,bounds.height*density*zoom),style=Stroke(length(3f)))
                    else {
                        val p=top+Offset(bounds.width*density*zoom-length(12f),length(12f))
                        drawCircle(drawingAccent,length(8f),p,style=Stroke(length(2f)))
                        drawLine(drawingAccent,p-Offset(length(4f),0f),p+Offset(length(4f),0f),length(2f))
                        drawLine(drawingAccent,p-Offset(0f,length(4f)),p+Offset(0f,length(4f)),length(2f))
                    }
                }
            }
        }
    }
}
