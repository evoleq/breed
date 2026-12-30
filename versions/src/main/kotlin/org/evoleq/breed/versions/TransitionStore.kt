package org.evoleq.breed.versions

import java.nio.file.Path
import java.util.UUID

/** Owns append-only transition evidence; live authority remains ONLY the existing mission active file. */
internal class TransitionStore(val root: TransitionRoot, private val control: ManagedControl) {
    init {
        ManagedFiles.localRoot(root.path, root.localPersistentConfirmed)
        managedRequire(ManagedFiles.read(root.path.resolve(".breed-transition-control-2"), 256)
            .contentEquals(marker(root.id)))
        managedRequire(listOf(control.roots.control, control.roots.missions).none { root.path.startsWith(it) || it.startsWith(root.path) }, ManagedCode.UNSAFE)
        ManagedFiles.directory(root.path.resolve("missions"))
    }
    fun home(mission: UUID, transition: UUID): Path = root.path.resolve("missions/$mission/$transition")
    fun reserve(k: TransitionTemplate, proposal: ByteArray, grant: ByteArray, intent: ByteArray, fence: ByteArray) = ManagedLocks.exclusive(root.path.resolve(".allocation.lock")) {
        managedRequire(k.root == root.path && k.rootId == root.id)
        val maximumSpike = k.inputs.sumOf { it.bytes * 9L } + k.encode().size * 9L + 2L * 1024 * 1024
        managedRequire(maximumSpike <= root.bytesPerAttempt, ManagedCode.CAPACITY)
        val missions = ManagedFiles.names(root.path.resolve("missions"), 129)
        managedRequire(missions.all { canonicalUuid(it) })
        val parent = root.path.resolve("missions/${k.source.plan.mission}")
        if (!ManagedFiles.exists(parent)) {
            managedRequire(missions.size < root.maxMissions, ManagedCode.CAPACITY); ManagedFiles.mkdir(parent)
        }
        val attempts = ManagedFiles.names(parent, 9)
        managedRequire(attempts.all { canonicalUuid(it) })
        val h = home(k.source.plan.mission, k.transition)
        if (!ManagedFiles.exists(h)) {
            managedRequire(attempts.size < root.maxAttempts, ManagedCode.CAPACITY)
            ManagedFiles.mkdir(h) // This partial directory already charges an attempt, including a crash before template.
        }
        put(k, "template", k.encode())
        put(k, "proposal", proposal); put(k, "grant", grant); put(k, "intent", intent); put(k, "fence", fence)
    }
    fun put(k: TransitionTemplate, name: String, bytes: ByteArray, max: Int = MANAGED_RECORD_BYTES) {
        managedRequire(name.matches(Regex("[A-Z_a-z0-9-]{1,80}")))
        val h = home(k.source.plan.mission, k.transition)
        capacity(h, bytes.size * 9L, 9)
        ManagedFiles.publish(h.resolve(name), bytes, max)
    }
    private fun capacity(home: Path, bytes: Long, entries: Int) {
        val names = ManagedFiles.names(home, 1025)
        val stored = names.sumOf { ManagedFiles.size(home.resolve(it)).also { n -> managedRequire(n <= MANAGED_OBJECT_BYTES) } }
        managedRequire(names.size + entries <= 1024 && bytes <= root.bytesPerAttempt - stored, ManagedCode.CAPACITY)
    }
    fun get(k: TransitionTemplate, name: String, max: Int = MANAGED_RECORD_BYTES): ByteArray =
        ManagedFiles.read(home(k.source.plan.mission, k.transition).resolve(name), max)
    fun exists(k: TransitionTemplate, name: String) = ManagedFiles.exists(home(k.source.plan.mission, k.transition).resolve(name))
    fun retain(k: TransitionTemplate, values: Map<TransitionInputKind, ByteArray>) {
        managedRequire(values.keys == k.inputs.map { it.kind }.toSet())
        for (input in k.inputs) {
            val bytes = requireNotNull(values[input.kind])
            managedRequire(bytes.size == input.bytes && managedHash(bytes) == input.hash)
            put(k, input.kind.name, bytes, input.kind.maxBytes)
        }
        verifyInputs(k)
        put(k, "retained", retainReceipt(k))
    }
    fun verifyInputs(k: TransitionTemplate) {
        for (input in k.inputs) {
            val bytes = get(k, input.kind.name, input.kind.maxBytes)
            managedRequire(bytes.size == input.bytes && managedHash(bytes) == input.hash)
        }
        managedRequire(get(k, "SOURCE_READY").contentEquals(k.source.encode()))
        managedRequire(managedHash(get(k, "PROFILE", MANAGED_PROFILE_BYTES)) == k.source.plan.profile)
        managedRequire(managedHash(get(k, "JOURNAL", MANAGED_JOURNAL_BYTES)) == k.journal)
    }
    companion object {
        private fun canonicalUuid(text: String) = runCatching { UUID.fromString(text).toString() == text }.getOrDefault(false)
        private fun marker(id: UUID) = "breed-transition-control-2\n$id\n".toByteArray()
        fun provision(root: TransitionRoot) {
            ManagedFiles.localRoot(root.path, root.localPersistentConfirmed)
            managedRequire(ManagedFiles.names(root.path, 1).isEmpty(), ManagedCode.CONFLICT)
            ManagedFiles.write(root.path.resolve(".breed-transition-control-2"), marker(root.id))
            ManagedFiles.mkdir(root.path.resolve("missions"))
        }
    }
}

/** Read-only validation starts at a real active Ready2, never at a phase label or candidate file. */
internal class TransitionHistory(private val control: ManagedControl) {
    fun validate(binding: ReadyBinding) { bindings(binding) }
    fun bindings(binding: ReadyBinding): List<ReadyBinding> {
        val result = mutableListOf<ReadyBinding>(); var current = binding
        while (true) {
            managedRequire(result.size < 9 && result.none { it.generation == current.generation })
            result += current
            val a = current.activation ?: break
            val store = TransitionStore(TransitionRoot(a.root, a.rootId, true), control)
            val bytes = ManagedFiles.read(store.home(current.plan.mission, a.transition).resolve("template"))
            val k = TransitionTemplate.decode(bytes)
            managedRequire(k.root == a.root && k.rootId == a.rootId && k.transition == a.transition && k.hash == a.template &&
                k.generation == a.generation && k.source.plan == current.plan && k.target == a.release && k.archivePolicy == a.archivePolicy && k.archiveRoute == a.archiveRoute)
            store.verifyInputs(k)
            val grant = store.get(k, "grant"); val intent = store.get(k, "intent")
            val ft = fence(k, managedHash(grant), managedHash(intent))
            managedRequire(store.get(k, "fence").contentEquals(ft))
            managedRequire(store.get(k, "retained").contentEquals(retainReceipt(k)))
            val seed = if (k.archivePolicy == "OFF") "OFF" else managedHash(store.get(k, "seed"))
            val budget = store.get(k, "budget-realized")
            managedRequire(budget.contentEquals(store.get(k, "BUDGET")))
            val l = seal(k, managedHash(grant), managedHash(intent), managedHash(ft), managedHash(retainReceipt(k)), seed, managedHash(budget))
            managedRequire(store.get(k, "seal").contentEquals(l) && managedHash(l) == a.seal && a.seed == seed)
            managedRequire(realizedReady(k, a.seal, seed).encode().contentEquals(current.encode()))
            // Its FromReady was observed under the original admission/producer/journal locks.
            current = k.source
        }
        managedRequire(current.generation == 1L && current.plan == binding.plan)
        return result
    }
}

/** Explicit setup of an empty Owner-selected local transition root, never a mission operation. */
fun provisionTransitions(root: TransitionRoot) = TransitionStore.provision(root)
