package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

internal data class DraftRoute(val points: List<Offset>, val label: Offset)
internal fun graphRoute(edge: DraftEdge, positions: Map<String, Offset>): DraftRoute {
    val a = positions.getValue(edge.from)
    val b = positions.getValue(edge.to)
    val horizontal = abs(b.x-a.x) >= abs(b.y-a.y)
    val forward = if (horizontal) b.x >= a.x else b.y >= a.y
    val start = if (edge.bottom) a+Offset(90f,66f) else if (horizontal) a+Offset(if(forward)180f else 0f,33f) else a+Offset(90f,if(forward)66f else 0f)
    val end = if (edge.bottom) b+Offset(90f,66f) else if (horizontal) b+Offset(if(forward)0f else 180f,33f) else b+Offset(90f,if(forward)0f else 66f)
    if (edge.bottom) {
        val y = max(start.y,end.y)+65f
        return DraftRoute(listOf(start,Offset(start.x,y),Offset(end.x,y),end),Offset((start.x+end.x)/2,y))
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
