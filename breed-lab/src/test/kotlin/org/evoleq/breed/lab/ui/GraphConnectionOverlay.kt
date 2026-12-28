package org.evoleq.breed.lab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

/** Current endpoint bounds are the only geometry authority; no stored pointer route. */
internal fun connectionRoute(source: GraphBounds, target: GraphBounds): Pair<LayoutPoint,LayoutPoint> {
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
internal fun draftConnectionRoute(source: GraphBounds, target: GraphBounds): Pair<LayoutPoint,LayoutPoint> {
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

/** Labels share exactly the same resolved bounds between paint and picking. */
internal fun draftConnectionLabel(route: Pair<LayoutPoint,LayoutPoint>, width: Float, height: Float,
    blocked: List<GraphBounds>, zoom: Float): GraphBounds {
    val middle=LayoutPoint((route.first.x+route.second.x)/2,(route.first.y+route.second.y)/2)
    fun candidate(row: Int)=GraphBounds(middle.x+6f/zoom,
        middle.y+(6f+row*(height*zoom+8f))/zoom,width,height)
    fun overlaps(a: GraphBounds,b: GraphBounds)=a.x<b.x+b.width && a.x+a.width>b.x &&
        a.y<b.y+b.height && a.y+a.height>b.y
    return (0..20).asSequence().flatMap { if(it==0) sequenceOf(0) else sequenceOf(it,-it) }
        .map(::candidate).firstOrNull { label -> blocked.none { overlaps(label,it) } } ?: candidate(0)
}

/** Transient preview decorations are absent from GraphHitScene. Both cues share this renderer. */
@Composable
internal fun ConnectionOverlay(session: ConnectionSession, scene: GraphHitScene, scope: String,
    available: Boolean, cue: ConnectionCue, pan: Offset, density: Float, zoom: Float, ink: Color,
    tolerance: Float = 7f/(density*zoom), names: Map<String,String> = emptyMap(),
    presentationZoom: Float = zoom, labelSurface: Color = Color.White) {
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
        fun line(a: LayoutPoint,b: LayoutPoint) {
            val start=screen(a);val end=screen(b)
            drawLine(ink,start,end,length(2f),pathEffect=PathEffect.dashPathEffect(floatArrayOf(length(8f),length(4f))))
            val angle=atan2(end.y-start.y,end.x-start.x);val r=length(9f)
            val arrow=Path().apply {
                moveTo(end.x,end.y)
                lineTo(end.x-r*cos(angle-.5f),end.y-r*sin(angle-.5f))
                lineTo(end.x-r*cos(angle+.5f),end.y-r*sin(angle+.5f));close()
            }
            drawPath(arrow,ink)
            val middle=(start+end)/2f
            drawCircle(ink,length(4f),middle,style=Stroke(length(1.5f)))
        }
        session.drafts.forEach { draft ->
            val a=endpointBounds(draft.source,scene);val b=endpointBounds(draft.target,scene)
            if(a!=null && b!=null) draftConnectionRoute(a,b).let { (start,end) -> line(start,end) }
        }
        // All accepted labels paint above all accepted paths, matching GraphHitScene ordering.
        session.drafts.forEach { draft ->
            val a=endpointBounds(draft.source,scene);val b=endpointBounds(draft.target,scene)
            if(a!=null && b!=null) {
                val (start,end)=draftConnectionRoute(a,b)
                val text=measurer.measure("◇ Entwurf",TextStyle(color=ink,fontSize=(12f*cueScale).sp))
                val label=scene.labels["connection:${draft.id}"]
                val top=if(label!=null) screen(LayoutPoint(label.x,label.y))
                    else (screen(start)+screen(end))/2f+Offset(length(6f),length(6f))
                drawRect(labelSurface,top-Offset(length(3f),length(2f)),
                    Size(text.size.width+length(6f),text.size.height+length(4f)))
                drawText(text,topLeft=top)
            }
        }
        if(gesture!=null) {
            val source=endpointBounds(gesture.source,scene)
            if(source!=null) {
                val bounds=candidate?.let { endpointBounds(it,scene) }
                val end=bounds ?: GraphBounds(gesture.current.x,gesture.current.y,0f,0f)
                connectionRoute(source,end).let { (a,b) -> line(a,b) }
                if(bounds!=null) {
                    val top=screen(LayoutPoint(bounds.x,bounds.y))
                    if(cue==ConnectionCue.OUTLINE) drawRect(ink,top,Size(bounds.width*density*zoom,bounds.height*density*zoom),style=Stroke(length(3f)))
                    else {
                        val p=top+Offset(bounds.width*density*zoom-length(12f),length(12f))
                        drawCircle(ink,length(8f),p,style=Stroke(length(2f)))
                        drawLine(ink,p-Offset(length(4f),0f),p+Offset(length(4f),0f),length(2f))
                        drawLine(ink,p-Offset(0f,length(4f)),p+Offset(0f,length(4f)),length(2f))
                    }
                }
            }
        }
    }
}
