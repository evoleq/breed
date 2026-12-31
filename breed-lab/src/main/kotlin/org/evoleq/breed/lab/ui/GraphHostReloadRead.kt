package org.evoleq.breed.lab.ui

/** Synchronous IO adaptor; the host owns dispatch, cancellation and Reload publication.
 * Connection fixture policy applies only to connection hosts. Its verifier retains each
 * mode's byte/lock and gesture-write rules; ordinary layout hosts may save their fixture.
 */
internal fun readOrdinaryHostReload(proof: GraphEditorProbe?, layoutStore: JsonGraphLayoutStore): LayoutRead {
    if (proof?.connectionMode != null) proof.verifyConnectionFixture()
    return layoutStore.read()
}
