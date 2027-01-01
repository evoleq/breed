package org.evoleq.breed.lab.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure rigid placement: keep a collision-free frame exactly; otherwise search Y then X.
 * All retained frames (including source/empty frames) and unselected 180x66 nodes are obstacles.
 * Touching edges are allowed. Search is limited to 224 dp on either axis, never diagonal.
 * Balance an obstacle-bounded free interval only when both ends are within that local window;
 * otherwise use its nearest point. Choose the shortest translation, Y on ties, then positive.
 * At most n+1 free intervals per axis; sorting costs O(n log n), defensive full collision
 * checks cost O(n²) worst case. This is deliberately not exhaustive 2D packing.
 */
internal fun localGroupCreationTranslation(frame: GraphBounds, obstacles: List<GraphBounds>): LayoutPoint? {
    if (!frame.finiteGeometry() || obstacles.any { !it.finiteGeometry() }) return null
    fun intersects(a: GraphBounds,b: GraphBounds) =
        a.x < b.x+b.width && b.x < a.x+a.width && a.y < b.y+b.height && b.y < a.y+a.height
    if (obstacles.none { intersects(frame,it) }) return LayoutPoint(0f,0f)
    val limit=224f
    fun along(vertical: Boolean): Float? {
        val blocked=obstacles.filter {
            if(vertical) frame.x < it.x+it.width && it.x < frame.x+frame.width
            else frame.y < it.y+it.height && it.y < frame.y+frame.height
        }.map {
            if(vertical) (it.y-frame.y-frame.height) to (it.y+it.height-frame.y)
            else (it.x-frame.x-frame.width) to (it.x+it.width-frame.x)
        }.sortedWith(compareBy<Pair<Float,Float>> { it.first }.thenBy { it.second })
        val candidates=mutableListOf<Float>()
        fun free(low: Float, high: Float) {
            val left=max(low,-limit)
            val right=min(high,limit)
            if(left>right) return
            val value=if(low.isFinite() && high.isFinite() && low>=-limit && high<=limit)
                low+(high-low)/2f else 0f.coerceIn(left,right)
            val moved=if(vertical) frame.copy(y=frame.y+value) else frame.copy(x=frame.x+value)
            if(obstacles.none { intersects(moved,it) }) candidates.add(value)
        }
        var end=Float.NEGATIVE_INFINITY
        for ((low,high) in blocked) {
            if(low>=end) free(end,low)
            end=max(end,high)
        }
        free(end,Float.POSITIVE_INFINITY)
        return candidates.minWithOrNull(compareBy<Float> { abs(it) }.thenBy { if(it<0f) 1 else 0 })
    }
    val y=along(true)
    val x=along(false)
    return when {
        y!=null && (x==null || abs(y)<=abs(x)) -> LayoutPoint(0f,y)
        x!=null -> LayoutPoint(x,0f)
        else -> null
    }
}
