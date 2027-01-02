package org.evoleq.breed.lab.ui

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.*
import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import org.evoleq.breed.lab.host.MissionCatalog
import org.evoleq.breed.lab.host.MissionGraphHost
import java.nio.file.Path
import kotlin.test.*

class MissionCatalogBrowserComposeTest {
    @Test fun productionOwnerReconcilesGenerationsFailuresReplacementAndInterveningIntent() = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val runner = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        val a = LocalMission("same", Path.of("a/pilot.properties"), Phase.INITIAL_GATE, 1L, "decision", "plan")
        val b = a.copy(config = Path.of("b/pilot.properties"))
        var listing = listOf(a, b)
        var fail = false
        fun catalog() = MissionCatalog(true, { check(!fail); listing }, { "simulation" }, { it() }, { it() })
        val binding = mutableStateOf(catalog(), referentialEqualityPolicy())
        fun host(c: MissionCatalog) = MissionGraphHost(c, { true }, { error("No capture") }, { _ -> {} }, { it() }).also { it.setActive(true) }
        val hostBinding = mutableStateOf(host(binding.value), referentialEqualityPolicy())
        lateinit var owner: MutableState<MissionCatalogBrowserState>
        var intervening: (() -> Unit)? = null
        val tick = mutableStateOf(0)
        suspend fun pump() { repeat(30) { Snapshot.sendApplyNotifications(); clock.sendFrame(System.nanoTime()); yield() } }
        try {
            binding.value.refresh()
            composition.setContent {
                tick.value
                // Before the owner's persistence effect, an already admitted UI intent advances it.
                SideEffect { intervening?.also { intervening = null; it() } }
                owner = rememberMissionCatalogBrowserState(binding.value, hostBinding.value)
            }
            pump()
            val key = MissionDisplayKey(a.config, a.id)
            owner.value = owner.value.apply(MissionDisplayIntent.ToggleDisclosure(key))
            pump()
            assertEquals(MissionDisclosure.Expanded, owner.value.display.disclosure(key))
            var admitted = 0
            fun disclosure() = requireNotNull(owner.value.disclosureAction(binding.value, hostBinding.value, a) { admitted++ })
            val obsolete = disclosure()
            binding.value.refresh(); pump()
            obsolete()
            assertEquals(0, admitted, "a retained disclosure cannot cross catalog generations")
            disclosure()()
            assertEquals(1, admitted)
            val inactive = disclosure()
            hostBinding.value.setActive(false)
            inactive()
            assertEquals(1, admitted, "host admission still owns disclosure")
            hostBinding.value.setActive(true)
            val first = owner.value.generation
            binding.value.refresh(); pump()
            assertTrue(owner.value.generation > first, "same-looking successful listing is a new generation")
            listing = listOf(b); binding.value.refresh(); pump()
            assertEquals(setOf(key), owner.value.removed)
            val retained = owner.value
            fail = true; binding.value.refresh(); pump()
            assertSame(retained, owner.value, "failed refresh retains context and explanation")
            fail = false; listing = listOf(a, b); binding.value.refresh()
            intervening = { owner.value = owner.value.current(binding.value).apply(MissionDisplayIntent.Select(key)) }
            tick.value++; pump()
            assertEquals(key, owner.value.display.selected, "persistence must not roll back an admitted intent")
            val priorOwner = owner
            binding.value = catalog(); binding.value.refresh()
            hostBinding.value = host(binding.value); pump()
            assertNotSame(priorOwner, owner)
            assertNull(owner.value.display.selected)
            assertEquals(MissionDisclosure.Collapsed, owner.value.display.disclosure(key))
        } finally {
            composition.dispose()
            recomposer.cancel(); runner.cancelAndJoin()
            hostBinding.value.dispose()
        }
    }
}
