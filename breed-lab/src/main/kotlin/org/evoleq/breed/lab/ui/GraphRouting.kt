package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.*
import org.evoleq.breed.lab.GraphRoute

internal data class DraftRoute(val points: List<Offset>, val label: Offset)
internal fun graphRoute(edge: DraftEdge, positions: Map<String, Offset>, hint: GraphRoute? = null,
                        corridorBottom: Float? = null, corridorSpan: Float = 96f): DraftRoute {
    val a = positions.getValue(edge.from)
    val b = positions.getValue(edge.to)
    val horizontal = abs(b.x-a.x) >= abs(b.y-a.y)
    val forward = if (horizontal) b.x >= a.x else b.y >= a.y
    val start = if (edge.bottom) a+Offset(90f,66f) else if (horizontal) a+Offset(if(forward)180f else 0f,33f) else a+Offset(90f,if(forward)66f else 0f)
    val end = if (edge.bottom) b+Offset(90f,66f) else if (horizontal) b+Offset(if(forward)0f else 180f,33f) else b+Offset(90f,if(forward)0f else 66f)
    if (edge.bottom) {
        val loop = edge.from == edge.to
        val from = if (hint != null) a + Offset(90f + 160f * hint.fromPort, 66f)
            else if (loop) start - Offset(35f, 0f) else start
        val to = if (hint != null) b + Offset(90f + 160f * hint.toPort, 66f)
            else if (loop) end + Offset(35f, 0f) else end
        val y = if (hint != null) (corridorBottom ?: max(from.y, to.y)) + 32f + hint.lane * corridorSpan
            else max(from.y, to.y) + 65f
        return DraftRoute(listOf(from,Offset(from.x,y),Offset(to.x,y),to),Offset((from.x+to.x)/2,y))
    }
    val middle = (start+end)/2f
    val c1 = if (horizontal) Offset(middle.x,start.y) else Offset(start.x,middle.y)
    val c2 = if (horizontal) Offset(middle.x,end.y) else Offset(end.x,middle.y)
    val points=(0..30).map { i ->
        val t=i/30f;val u=1f-t
        start*(u*u*u)+c1*(3f*u*u*t)+c2*(3f*u*t*t)+end*(t*t*t)
    }
    return DraftRoute(points,points[15])
}
