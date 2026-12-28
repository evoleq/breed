package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.graph.TypedElement
import evoleq.toolkit.types.Option

internal fun captionVariant(value: String?): CaptionVariant =
    if(value=="B") CaptionVariant.B else CaptionVariant.A

/** Explicit isolated host context; ordinary mission publication keeps its original scope. */
internal data class ConnectionGalleryFixture(
    val scope: String,
    val revision: PreviewRevision,
    val layout: GraphLayout,
    val groups: List<LayoutGroupSpec>,
    val scenes: List<ConnectionResultScene>,
)

/** An irrigation diagram, with no mission, role, gate or service identities or facts. */
internal fun irrigationConnectionFixture(): ConnectionGalleryFixture {
    val scope = "irrigation-gallery-v1"
    fun id(kind: PreviewKind, local: String) = PreviewKey(scope, kind, local).encoded()
    val geometry = mapOf("tank" to Offset(60f,90f), "fern" to Offset(540f,90f))
    val rows = listOf(
        TypedElement(id(PreviewKind.Node,"tank"), value=Option.Some<PreviewContent>(PreviewContent.Node("Wassertank",DraftKind.RESOURCE,"Vorrat"))),
        TypedElement(id(PreviewKind.Node,"fern"), value=Option.Some<PreviewContent>(PreviewContent.Node("Farn",DraftKind.RESOURCE,"Pflanze"))),
        TypedElement(id(PreviewKind.Edge,"watering"), listOf(id(PreviewKind.Node,"tank"),id(PreviewKind.Node,"fern")), Option.Some<PreviewContent>(PreviewContent.Edge(false,false))),
        TypedElement(id(PreviewKind.Label,"watering"), listOf(id(PreviewKind.Edge,"watering")), Option.Some<PreviewContent>(PreviewContent.Label("Bewässerung"))),
    )
    val groups = listOf(LayoutGroupSpec("WATER","Wasservorrat",listOf("tank")),
        LayoutGroupSpec("PLANTS","Pflanzenbank",listOf("fern")))
    val layout = GraphLayout(scope, geometry.mapValues { (_,p) -> LayoutPoint(p.x,p.y) },
        declaredMemberships(groups), mapOf("WATER" to GraphBounds(20f,20f,300f,220f),
            "PLANTS" to GraphBounds(500f,20f,300f,220f)))
    val scenes = listOf(
        ConnectionResultScene("node:tank","group:PLANTS","Wassertank → Pflanzenbank"),
        ConnectionResultScene("node:tank","node:fern","Wassertank → Farn; Bewässerung bleibt sichtbar"),
        ConnectionResultScene("group:WATER","node:fern","Wasservorrat → Farn"),
        ConnectionResultScene("group:WATER","group:PLANTS","Wasservorrat → Pflanzenbank"),
        ConnectionResultScene("group:PLANTS","group:WATER","Escape: Vorschau abbrechen",true),
        ConnectionResultScene("node:tank","group:PLANTS","Nach Reset: neuer Entwurf; dann Reload"),
    )
    return ConnectionGalleryFixture(scope,PreviewRevision(rows,geometry),layout,groups,scenes)
}

/** Measurement setup only. Host interaction always collects its live rendered scene. */
internal fun connectionFixtureHitScene(fixture: ConnectionGalleryFixture): GraphHitScene {
    val projection = (projectPreview(fixture.revision.facts,fixture.revision.geometry) as PreviewCandidate.Accepted).projection
    val routes = projection.edges.associate { edge -> edge.id to route(edge,fixture.revision.geometry) }
    return GraphHitScene(fixture.layout.positions.mapValues { (_,p) -> GraphBounds(p.x,p.y,180f,66f) },
        fixture.layout.groupBounds, routes.mapValues { (_,r) -> r.points.map { LayoutPoint(it.x,it.y) } },
        routes.mapValues { (_,r) -> GraphBounds(r.label.x-50f,r.label.y-10f,100f,20f) })
}

/** Hit collection alone: no Compose mount, drawing, layout store or host input. No speed claim. */
internal fun measureConnectionHits() {
    val scene = connectionFixtureHitScene(irrigationConnectionFixture())
    val points = listOf(LayoutPoint(80f,90f),LayoutPoint(600f,55f),LayoutPoint(400f,123f),LayoutPoint(-20f,-20f))
    var checksum = 0L
    repeat(10_000) { checksum += graphHitsAt(scene,points[it % points.size],7f).size }
    val iterations = 100_000
    val start = System.nanoTime()
    repeat(iterations) { checksum += graphHitsAt(scene,points[it % points.size],7f).size }
    val elapsed = System.nanoTime()-start
    println("HIT_COLLECTION fixture=irrigation-gallery-v1 warmup=10000 iterations=$iterations totalNs=$elapsed nsPerCollection=${elapsed.toDouble()/iterations} checksum=$checksum drawing=excluded")
}
