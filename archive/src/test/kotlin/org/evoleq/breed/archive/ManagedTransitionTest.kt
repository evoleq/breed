package org.evoleq.breed.archive

import org.evoleq.breed.archive.runner.*
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.versions.*
import java.nio.file.Files
import java.util.UUID

/** Explicit invented proofs: these do NOT attest actual artifact compatibility, host drain or containment. */
internal class InventedDrain : TransitionDrainAuthority {
    override fun evidence(binding: ReadyBinding, journalHash: String) =
        "invented-drained:${binding.plan.mission}:${managedHash(binding.encode())}:$journalHash".toByteArray()
    override fun verify(binding: ReadyBinding, journalHash: String, evidence: ByteArray) {
        managedRequire(evidence.contentEquals(evidence(binding, journalHash)), ManagedCode.DENIED)
    }
}
internal class InventedCompatibility : TransitionCompatibility {
    override fun evidence(source: ReleaseManifest, target: ReleaseManifest, journal: ByteArray, inspection: TransitionInspection): CompatibilityEvidence {
        val proof = "invented:${source.id}:${target.id}:${managedHash(journal)}:${managedHash(inspection.projection)}".toByteArray()
        return CompatibilityEvidence(proof, proof, proof, inspection.projection, inspection.projection)
    }
    override fun recheck(template: TransitionTemplate, inspection: TransitionInspection, evidence: CompatibilityEvidence) {
        val expected = "invented:${template.source.release}:${template.target}:${template.journal}:${managedHash(inspection.projection)}".toByteArray()
        managedRequire(listOf(evidence.sourceProbe, evidence.targetProbe, evidence.pairCertificate).all { it.contentEquals(expected) })
        managedRequire(evidence.sourceProjection.contentEquals(inspection.projection) && evidence.targetProjection.contentEquals(inspection.projection))
    }
}
private class SwitchFixture(val required: Boolean = true, captures: ContinuousLimits = ContinuousLimits()) : AutoCloseable {
    val f = ManagedFixture(captures = captures)
    val root = TransitionRoot(f.dir("transition"), UUID.randomUUID(), true)
    var config = f.config
    init {
        provisionTransitions(root); f.create(required)
        f.open(required).use { s ->
            val r = Runner(s.store, Herd(RunnerSpec("invented-A", f.reviewer, reporting { AgentOutput(Command.Propose("Invented independent plan")) })))
            check(r.next() is Tick.Advanced && r.status().state.phase == Phase.INITIAL_GATE)
        }
    }
    fun namespace(human: ByteArray? = null) = TransitionNamespace(managedHash(f.profile), f.root.resolve("catalog-NOT-OPENED"),
        f.root.resolve("repository-NOT-OPENED"), f.root.resolve("workspaces-NOT-OPENED"), human)
    fun controller(targetConfig: ContinuousConfiguration? = null, step: (TransitionStep) -> Unit = {}, capture: (String) -> Unit = {}) =
        ManagedTransitionController(f.control, root, ManagedTransitionSource(f.control, f.genesis, InventedDrain(), namespace()), InventedCompatibility(),
            TransitionOwnerAuthority(null), if (required) ManagedTransitionArchive(f.control, config, requireNotNull(targetConfig), true, capture) else null, step)
    fun nextConfig() = config.copy(stateRoot = f.dir("capture-${UUID.randomUUID()}"), installationId = UUID.randomUUID())
    private val grants = mutableMapOf<String, ByteArray>()
    fun grant(p: TransitionProposal) = grants.getOrPut(p.template.hash) {
        TransitionOwnerAuthority.grant(TransitionOwnerAuthority.signingBytes(p.template, UUID.randomUUID()), byteArrayOf())
    }
    fun journal() = ManagedFiles.read(f.missions.resolve("${f.mission}/mission.bin"), MANAGED_JOURNAL_BYTES)
    override fun close() = f.close()
}
private fun refuses(action: () -> Any?) = check(runCatching(action).isFailure) { "Expected synthetic refusal" }

private fun fullDagAndTwoTransitionsKeepActualOldPayloadProducer() = SwitchFixture().use { s ->
    val old = s.journal(); val originalProfile = s.f.profile.copyOf()
    val protectedCaptures = mutableListOf(s.f.outbox)
    for (target in listOf(s.f.c.id, s.f.d.id)) {
        val next = s.nextConfig(); protectedCaptures.add(next.stateRoot); val controller = s.controller(next)
        val proposal = controller.propose(s.f.mission, target, UUID.randomUUID()); val k = proposal.template
        check(k.selectionReady != "NONE" && k.producer.release == s.f.a.id && k.producer.generation == 1L)
        check(TransitionTemplate.decode(k.encode()).encode().contentEquals(k.encode()))
        check(controller.apply(proposal, s.grant(proposal)) == TransitionResult.APPLIED)
        val ready = s.f.control.binding(s.f.mission)!!
        check(ready.release == target && ready.generation == k.generation && ready.plan.release == s.f.a.id)
        check(s.journal().contentEquals(old) && s.f.control.profile(ready.plan).contentEquals(originalProfile))
        val store = ManagedContinuousStore(next, s.f.control, true).store
        val seed = store.captures(store.registration(ready.plan.registration)).single()
        check(seed.origin?.release == s.f.a.id && seed.baseline?.fromRelease == k.source.release &&
            seed.baseline.checkpointRelease == target && seed.baseline.targetRelease == target)
        check(store.exportEligible(seed))
        check(controller.apply(proposal, s.grant(proposal)) == TransitionResult.ALREADY_APPLIED)
        s.config = next
    }
    val ready = s.f.control.binding(s.f.mission)!!
    ManagedMissionFactory(s.f.control, ManagedContinuousStore(s.config, s.f.control, true)).open(s.f.mission, s.f.genesis,
        ManagedAccess.OWNER_RECOVERY, null) { s.f.choice() }.use { session ->
        check(s.root.path in session.protectedPaths && protectedCaptures.all { it in session.protectedPaths })
        val r = Runner(session.store, Herd())
        val state = r.status().state
        check(r.human(Event(s.f.genesis.mission, "invented-approve-after-switch", state.revision, s.f.human, Command.Approve(state.reviewerPlan!!.id))) is Transition.Applied)
    }
    ManagedMissionFactory(s.f.control, ManagedContinuousStore(s.config, s.f.control, true)).open(s.f.mission, s.f.genesis,
        ManagedAccess.EXECUTE, ready.plan.profile) { s.f.choice() }.use { session ->
        val r = Runner(session.store, Herd(RunnerSpec("invented-C", s.f.implementor, reporting { task ->
            check(session.context.currentChoice("IMPLEMENTOR", task.revision).model == "invented-small")
            AgentOutput(Command.Propose("Invented C implementation plan"))
        })))
        check(r.next() is Tick.Advanced)
    }
    val after = ManagedJournal.decode(s.journal(), s.f.genesis, s.f.mission, ready.plan.birth)
    check(after.origin.release == s.f.d.id && after.origin.generation == 3L)
    check(ManagedFiles.magic(s.journal()) == "breed-managed-journal-2")
    check(s.f.control.history(s.f.control.binding(s.f.mission)!!).map { it.generation } == listOf(3L, 2L, 1L))
}
private fun everyTransitionEdgeRecoversWithoutChangingTheJournal() {
    for (edge in TransitionStep.entries) SwitchFixture().use { s ->
        val target = s.nextConfig(); var hit = false
        val controller = s.controller(target, { if (it == edge && !hit) { hit = true; error("Invented edge") } })
        val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID()); val grant = s.grant(p); val before = s.journal()
        refuses { controller.apply(p, grant) }; check(hit && s.journal().contentEquals(before))
        val observed = ManagedFiles.read(s.f.control.home(s.f.mission).resolve("active"))
        if (edge >= TransitionStep.FENCE_PUBLISHED) refuses { PredecessorReadyBinding.decode(observed) }
        else check(PredecessorReadyBinding.decode(observed).generation == 1L)
        val result = s.controller(target).apply(p, grant)
        check(result in setOf(TransitionResult.APPLIED, TransitionResult.ALREADY_APPLIED))
        check(s.f.control.binding(s.f.mission)!!.generation == 2L && s.journal().contentEquals(before))
    }
}
private fun captureSubedgesResumeExactlyOneSeed() {
    for (edge in listOf("REGISTERED", "MARKER", "ENROLLED", "RESERVED", "BLOB", "DESCRIPTOR", "PREPARED", "COMMITTED")) SwitchFixture().use { s ->
        val target = s.nextConfig(); var hit = false
        val controller = s.controller(target, capture = { if (it == edge && !hit) { hit = true; error("Invented capture edge") } })
        val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID()); val grant = s.grant(p)
        refuses { controller.apply(p, grant) }; check(hit && s.f.control.observe(s.f.mission) == "FENCED")
        s.controller(target).apply(p, grant)
        val registry = ManagedContinuousStore(target, s.f.control, true).store
        check(registry.captures(registry.registration(p.template.source.plan.registration)).size == 1)
    }
}
private fun admissionBusyDoesNotPublishFenceOrStopTheMission() = SwitchFixture(false).use { s ->
    val controller = s.controller(); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    s.f.open(false).use { lease -> refuses { controller.apply(p, s.grant(p)) }; lease.lease.validate() }
    check(s.f.control.binding(s.f.mission)!!.generation == 1L)
    controller.apply(p, s.grant(p))
}
private fun tamperedOwnerScopeAndOldTargetRefuseBeforeFence() = SwitchFixture(false).use { s ->
    val controller = s.controller()
    refuses { controller.propose(s.f.mission, s.f.b.id, UUID.randomUUID()) }
    val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    val other = controller.propose(s.f.mission, s.f.d.id, UUID.randomUUID())
    refuses { controller.apply(p, s.grant(other)) }
    check(s.f.control.binding(s.f.mission)!!.generation == 1L)
}
private fun changedCurrentJournalMakesProposalStaleAndDoesNotResetHistory() = SwitchFixture(false).use { s ->
    val controller = s.controller(); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    s.f.open(false, owner = true).use { session ->
        val r = Runner(session.store, Herd())
        check(r.human(Event(s.f.genesis.mission, "invented-stop", r.status().state.revision, s.f.human, Command.Stop("Invented"))) is Transition.Applied)
    }
    val newer = s.journal(); refuses { controller.apply(p, s.grant(p)) }
    check(s.journal().contentEquals(newer) && s.f.control.binding(s.f.mission)!!.generation == 1L)
}
private fun oldRootRemainsExportableAndNoNewGenerationRecordsAppear() = SwitchFixture().use { s ->
    val old = s.f.archive().store; val reg = old.registration(s.f.control.binding(s.f.mission)!!.plan.registration)
    val oldNames = old.files("captures").map { it.fileName.toString() }.sorted()
    val target = s.nextConfig(); val controller = s.controller(target); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    controller.apply(p, s.grant(p))
    check(old.files("captures").map { it.fileName.toString() }.sorted() == oldNames)
    check(old.captures(reg).all { it.origin?.generation == 1L && old.exportEligible(it) })
    check(ManagedCaptureHistory(s.f.config, s.f.control, true).eligible(reg.id).isNotEmpty())
    refuses { old.validateEnrollment(reg) } // Current marker moved; historical validation is deliberately separate.
}

private fun signedOwnerUsesSeparateScopeAndWrongKeyCannotAuthorize() = SwitchFixture(false).use { s ->
    val controller = s.controller(); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    val human = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val verifier = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val authority = TransitionOwnerAuthority(human.public.encoded)
    val payload = TransitionOwnerAuthority.signingBytes(p.template, UUID.randomUUID())
    fun signature(key: java.security.PrivateKey) = java.security.Signature.getInstance("Ed25519").run {
        initSign(key); update(payload); sign()
    }
    authority.verify(p.template, TransitionOwnerAuthority.grant(payload, signature(human.private)))
    refuses { authority.verify(p.template, TransitionOwnerAuthority.grant(payload, signature(verifier.private))) }
    refuses { authority.verify(p.template, s.grant(p)) }
    val wrongScope = p.template.copy(target = s.f.d.id)
    refuses { authority.verify(wrongScope, TransitionOwnerAuthority.grant(payload, signature(human.private))) }
    check(s.f.control.binding(s.f.mission)!!.generation == 1L)
}
private fun frozenProposalDoesNotBorrowMutableCallerBuffers() = SwitchFixture(false).use { s ->
    val controller = s.controller(); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    val before = p.proposalBytes(); val inputs = p.reviewInputs()
    inputs.values.filter { it.isNotEmpty() }.forEach { it[0] = 0 }
    p.proposalBytes()[0] = 0
    check(p.proposalBytes().contentEquals(before))
    controller.apply(p, s.grant(p))
}
private fun attemptsAreBoundedIncludingOrphansBeforeFence() = SwitchFixture(false).use { s ->
    val controller = s.controller(step = { if (it == TransitionStep.INTENT_RESERVED) error("Invented orphan") })
    repeat(8) {
        val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
        refuses { controller.apply(p, s.grant(p)) }
    }
    val ninth = s.controller().propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    refuses { s.controller().apply(ninth, s.grant(ninth)) }
    check(s.f.control.binding(s.f.mission)!!.generation == 1L)
    check(ManagedFiles.names(s.root.path.resolve("missions/${s.f.mission}"), 9).size == 8)
}
private fun partialSeedIsAbandonedButCanonicalPreparedCannotBeBypassed() {
    for (published in listOf(false, true)) SwitchFixture().use { s ->
        val target = s.nextConfig(); val edge = if (published) "PREPARED" else "RESERVED"
        val controller = s.controller(target, capture = { if (it == edge) error("Invented seed fault") })
        val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID()); val grant = s.grant(p)
        refuses { controller.apply(p, grant) }
        val blob = target.stateRoot.resolve("blobs/${p.template.captureAttempts.first()}.bin")
        if (Files.exists(blob)) Files.writeString(blob, "Invented corruption") else ManagedFiles.write(blob, "Invented partial".toByteArray())
        if (published) {
            refuses { s.controller(target).apply(p, grant) }
            check(s.f.control.observe(s.f.mission) == "FENCED")
            check(ManagedFiles.names(target.stateRoot.resolve("captures"), 100).count { it.endsWith(".reserved") } == 1)
        } else {
            s.controller(target).apply(p, grant)
            val registry = ManagedContinuousStore(target, s.f.control, true).store
            val seed = registry.captures(registry.registration(p.template.source.plan.registration)).single()
            check(seed.sequence == 2L && seed.id != p.template.captureAttempts.first())
            check(Files.readString(blob) == "Invented partial")
        }
    }
}
private fun missingTargetAfterFenceDoesNotRestoreOldReady() = SwitchFixture(false).use { s ->
    val controller = s.controller(step = { if (it == TransitionStep.FENCE_PUBLISHED) error("Invented crash") })
    val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID()); val grant = s.grant(p)
    refuses { controller.apply(p, grant) }; val fence = ManagedFiles.read(s.f.control.home(s.f.mission).resolve("active"))
    s.f.denyExecuting = true
    refuses { s.controller().apply(p, grant) }
    check(ManagedFiles.read(s.f.control.home(s.f.mission).resolve("active")).contentEquals(fence))
    refuses { s.f.open(false, owner = true) }
    s.f.denyExecuting = false; check(s.controller().resume(s.f.mission, p.template.transition, grant) == TransitionResult.APPLIED)
}
private fun alreadyAppliedAfterNewWriteDoesNotRequireOldJournalOrResetCounters() = SwitchFixture(false).use { s ->
    val controller = s.controller(); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID()); val grant = s.grant(p)
    controller.apply(p, grant)
    ManagedMissionFactory(s.f.control).open(s.f.mission, s.f.genesis, ManagedAccess.OWNER_RECOVERY, null) { s.f.choice() }.use { session ->
        val r = Runner(session.store, Herd()); val snapshot = r.status()
        check(r.human(Event(s.f.genesis.mission, "invented-after", snapshot.state.revision, s.f.human, Command.Stop("Invented"))) is Transition.Applied)
    }
    val newer = s.journal(); check(managedHash(newer) != p.template.journal)
    check(controller.apply(p, grant) == TransitionResult.ALREADY_APPLIED && s.journal().contentEquals(newer))
    val reverse = controller.propose(s.f.mission, s.f.d.id, UUID.randomUUID()); controller.apply(reverse, s.grant(reverse))
    refuses { controller.apply(p, grant) }
    check(s.journal().contentEquals(newer) && s.f.control.binding(s.f.mission)!!.generation == 3L)
    check(ManagedFiles.names(s.f.control.home(s.f.mission).resolve("owner"), 37).count { it.endsWith(".intent") } == 1)
}
private fun fullSelectionIndexIsChunkedAndOriginalRecordsStayInPlace() = SwitchFixture(false).use { s ->
    val ready = s.f.control.binding(s.f.mission)!!
    s.f.control.lease(s.f.mission, ManagedAccess.EXECUTE, ready.plan.profile).use { lease ->
        repeat(1023) { index ->
            val id = "invented-orphan-$index"
            val bytes = ManagedFiles.encode("breed-dispatch-selection-1") { o ->
                o.writeUTF(id); o.writeUTF(managedHash(ready.encode())); o.writeUTF("REVIEWER"); o.writeLong(0); o.writeUTF("invented")
                listOf("invented", "small", "low", "c".repeat(64), "d".repeat(64), "", "NONE").forEach(o::writeUTF)
            }
            lease.selection(id, bytes)
        }
    }
    val controller = s.controller(); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    check(p.template.inputs.count { it.kind.name.startsWith("INDEX_") } == 16)
    controller.apply(p, s.grant(p))
    check(ManagedFiles.names(s.f.control.home(s.f.mission).resolve("selections"), 1025).size == 1024)
    check(p.template.inputs.filter { it.kind.name.startsWith("INDEX_") }.all { it.bytes <= MANAGED_RECORD_BYTES })
}
private fun unrelatedMissionKeepsOldRootAllocatorAndWriter() = SwitchFixture().use { s ->
    val other = UUID.randomUUID(); val otherGenesis = Cooperation.start("invented-other", listOf(s.f.human, s.f.reviewer, s.f.implementor))
    val factory = s.f.factory()
    val ready = factory.create(UUID.randomUUID(), other, otherGenesis, s.f.profile, "invented-other", archiveRequired = true)
    val otherBefore = ManagedFiles.read(s.f.control.runtime(ready.plan).resolve("mission.bin"), MANAGED_JOURNAL_BYTES)
    val target = s.nextConfig(); val controller = s.controller(target); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    controller.apply(p, s.grant(p))
    check(ManagedFiles.read(s.f.control.runtime(ready.plan).resolve("mission.bin"), MANAGED_JOURNAL_BYTES).contentEquals(otherBefore))
    factory.open(other, otherGenesis, ManagedAccess.EXECUTE, ready.plan.profile) { s.f.choice() }.use { session ->
        val r = Runner(session.store, Herd(RunnerSpec("invented-other", s.f.reviewer, reporting { AgentOutput(Command.Propose("Invented other plan")) })))
        check(r.next() is Tick.Advanced)
    }
    val old = s.f.archive().store
    check(old.files("captures").filter { it.toString().endsWith(".reserved") }.map { old.decode(it, true) }.all { it.origin?.generation == 1L })
    check(s.f.control.binding(other) == ready)
}

private fun sameReleasePreparationHasNoEffectsOrNewBudget() = SwitchFixture(false).use { s ->
    val before = s.journal()
    val result = s.controller().prepare(s.f.mission, s.f.a.id, UUID.randomUUID())
    check(result is TransitionPreparation.Unchanged)
    check(ManagedFiles.names(s.root.path.resolve("missions"), 1).isEmpty())
    check(s.journal().contentEquals(before) && s.f.control.binding(s.f.mission)!!.generation == 1L)
}

private fun ownerWriteCreditsRemainExhaustedAcrossGeneration() = SwitchFixture(false).use { s ->
    s.f.open(false, owner = true).use { session -> repeat(4) { session.lease.reserveWrite() } }
    val controller = s.controller(); val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    controller.apply(p, s.grant(p))
    ManagedMissionFactory(s.f.control).open(s.f.mission, s.f.genesis, ManagedAccess.OWNER_RECOVERY, null) { s.f.choice() }.use { session ->
        refuses { session.lease.reserveWrite() }
    }
    check(ManagedFiles.names(s.f.control.home(s.f.mission).resolve("owner"), 37).count { it.endsWith(".intent") } == 4)
}
private fun missingCompatibilityCapabilityRefusesBeforeAnyTransitionAllocation() = SwitchFixture(false).use { s ->
    val unavailable = object : TransitionCompatibility {
        override fun evidence(source: ReleaseManifest, target: ReleaseManifest, journal: ByteArray, inspection: TransitionInspection): CompatibilityEvidence =
            throw ManagedFailure(ManagedCode.UNSUPPORTED)
        override fun recheck(template: TransitionTemplate, inspection: TransitionInspection, evidence: CompatibilityEvidence) =
            throw ManagedFailure(ManagedCode.UNSUPPORTED)
    }
    val controller = ManagedTransitionController(s.f.control, s.root, ManagedTransitionSource(s.f.control, s.f.genesis, InventedDrain(), s.namespace()),
        unavailable, TransitionOwnerAuthority(null))
    refuses { controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID()) }
    check(ManagedFiles.names(s.root.path.resolve("missions"), 1).isEmpty())
    check(s.f.control.binding(s.f.mission)!!.generation == 1L)
}


private fun nestedReady2CannotSupplyItsOwnBaseOrUnboundedDecodeDepth() = SwitchFixture(false).use { s ->
    val original = s.f.control.binding(s.f.mission)!!
    val a = ManagedActivation(s.root.path, s.root.id, UUID.randomUUID(), 2, s.f.c.id, "a".repeat(64), "b".repeat(64), "OFF", "OFF", "OFF")
    val ready = original.copy(activation = a).encode()
    val input = java.io.DataInputStream(ready.inputStream()); input.readUTF()
    val n = input.readInt(); input.skipNBytes(n.toLong()); val suffix = input.readAllBytes()
    var nested = ready
    repeat(20) {
        val previous = nested
        nested = ManagedFiles.encode("breed-managed-ready-2") { o -> o.writeInt(previous.size); o.write(previous); o.write(suffix) }
    }
    val error = runCatching { ReadyBinding.decode(nested) }.exceptionOrNull()
    check(error is ManagedFailure)
    check(ReadyBinding.decode(ready).generation == 2L)
}
private fun protectedNamespacesRejectRepositoryAndSpoolRootsBeforeAllocation() = SwitchFixture().use { s ->
    val repository = s.namespace().repository; ManagedFiles.mkdir(repository)
    val unsafe = TransitionRoot(repository.resolve("unsafe-transition"), UUID.randomUUID(), true)
    ManagedFiles.mkdir(unsafe.path); provisionTransitions(unsafe)
    val target = s.nextConfig()
    val controller = ManagedTransitionController(s.f.control, unsafe,
        ManagedTransitionSource(s.f.control, s.f.genesis, InventedDrain(), s.namespace()), InventedCompatibility(), TransitionOwnerAuthority(null),
        ManagedTransitionArchive(s.f.control, s.config, target, true))
    refuses { controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID()) }
    check(ManagedFiles.names(unsafe.path.resolve("missions"), 1).isEmpty())
    val inSpool = TransitionRoot(s.f.spool.resolve("unsafe-transition"), UUID.randomUUID(), true)
    ManagedFiles.mkdir(inSpool.path); provisionTransitions(inSpool)
    val spoolController = ManagedTransitionController(s.f.control, inSpool,
        ManagedTransitionSource(s.f.control, s.f.genesis, InventedDrain(), s.namespace()), InventedCompatibility(), TransitionOwnerAuthority(null),
        ManagedTransitionArchive(s.f.control, s.config, target, true))
    refuses { spoolController.propose(s.f.mission, s.f.c.id, UUID.randomUUID()) }
    check(ManagedFiles.names(inSpool.path.resolve("missions"), 1).isEmpty())
    // Capture roots also cannot move under the bound repository, even if they are empty and local.
    val underRepo = s.config.copy(stateRoot = repository.resolve("unsafe-capture"), installationId = UUID.randomUUID())
    ManagedFiles.mkdir(underRepo.stateRoot)
    refuses { s.controller(underRepo).propose(s.f.mission, s.f.c.id, UUID.randomUUID()) }
    check(ManagedFiles.names(underRepo.stateRoot, 1).isEmpty() && s.f.control.binding(s.f.mission)!!.generation == 1L)
}
private fun boundSignedPolicyCannotBeDowngradedByAnUnsignedController() = SwitchFixture(false).use { s ->
    val human = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val source = ManagedTransitionSource(s.f.control, s.f.genesis, InventedDrain(), s.namespace(human.public.encoded))
    val wrong = ManagedTransitionController(s.f.control, s.root, source, InventedCompatibility(), TransitionOwnerAuthority(null))
    val p = wrong.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    refuses { wrong.apply(p, s.grant(p)) }
    check(ManagedFiles.names(s.root.path.resolve("missions"), 1).isEmpty())
    val actual = ManagedTransitionController(s.f.control, s.root, source, InventedCompatibility(), TransitionOwnerAuthority(human.public.encoded))
    val bytes = TransitionOwnerAuthority.signingBytes(p.template, UUID.randomUUID())
    val sig = java.security.Signature.getInstance("Ed25519").run { initSign(human.private); update(bytes); sign() }
    check(actual.apply(p, TransitionOwnerAuthority.grant(bytes, sig)) == TransitionResult.APPLIED)
}
private fun tightCaptureSlotAndByteBudgetsRefuseBeforeFence() {
    val settings = listOf(ContinuousLimits(maxCaptures = 7), ContinuousLimits(maxCaptures = 14), ContinuousLimits(maxStoredBytes = 28L * 1024 * 1024, maxSnapshotBytes = 1_048_576))
    for (limits in settings) SwitchFixture(captures = limits).use { s ->
        val target = s.nextConfig(); val before = s.journal()
        refuses { s.controller(target).propose(s.f.mission, s.f.c.id, UUID.randomUUID()) }
        check(s.f.control.binding(s.f.mission)!!.generation == 1L && s.journal().contentEquals(before))
        check(ManagedFiles.names(target.stateRoot, 1).isEmpty() && ManagedFiles.names(s.root.path.resolve("missions"), 1).isEmpty())
    }
}


private fun exactFitCaptureHeadroomPreservesAllFourOwnerRecoveryWrites() = SwitchFixture(captures =
    ContinuousLimits(maxCaptures = 15, maxCapturesPerMission = 15, maxStoredBytes = 61L * 1024 * 1024, maxSnapshotBytes = 1_048_576)).use { s ->
    val target = s.nextConfig(); val controller = s.controller(target)
    val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    controller.apply(p, s.grant(p))
    ManagedMissionFactory(s.f.control, ManagedContinuousStore(target, s.f.control, true)).open(s.f.mission, s.f.genesis,
        ManagedAccess.OWNER_RECOVERY, null) { s.f.choice() }.use { session ->
        // Invented Owner-local metadata observations exercise the checked Store resource boundary,
        // not four Stop commands (a halted protocol correctly refuses another Stop).
        fun observation(n: Int) = session.store.transact { snapshot ->
            Update(snapshot.copy(usage = snapshot.usage + UsageRecord("invented-local-observation-$n", snapshot.state.revision,
                Role.HUMAN, null, DispatchOutcome.HISTORICAL)), Unit)
        }
        repeat(4) { observation(it) }
        val after = s.journal()
        refuses { observation(5) }
        check(s.journal().contentEquals(after))
    }
    val registry = ManagedContinuousStore(target, s.f.control, true).store
    val captures = registry.captures(registry.registration(p.template.source.plan.registration))
    check(captures.count { it.baseline == null && it.origin?.kind == "OWNER" } == 4)
}


private fun changedInheritedCaptureLedgerCannotResetSourceCharges() = SwitchFixture().use { s ->
    val target = s.nextConfig(); val controller = s.controller(target)
    val p = controller.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
    controller.apply(p, s.grant(p))
    val budget = target.stateRoot.resolve("enrollments/transition-budget")
    Files.write(budget, ManagedFiles.encode("breed-transition-capture-budget-1") { it.writeLong(0); it.writeLong(0); it.writeLong(0) })
    val before = s.journal()
    refuses { ManagedMissionFactory(s.f.control, ManagedContinuousStore(target, s.f.control, true)).open(s.f.mission, s.f.genesis,
        ManagedAccess.OWNER_RECOVERY, null) { s.f.choice() } }
    check(s.journal().contentEquals(before))
}


private fun boundFloor2DestinationAndLimitDriftCannotBecomeANewSourcePolicy() {
    for (change in listOf("destination", "captures", "stored-bytes")) SwitchFixture().use { s ->
        val target = s.nextConfig(); val first = s.controller(target)
        val p = first.propose(s.f.mission, s.f.c.id, UUID.randomUUID())
        first.apply(p, s.grant(p))
        val changed = when (change) {
            "destination" -> target.copy(archive = target.archive.copy(destination = s.f.root.resolve("changed-destination-NOT-OPENED")))
            "captures" -> target.copy(limits = target.limits.copy(maxCaptures = target.limits.maxCaptures - 1))
            else -> target.copy(limits = target.limits.copy(maxStoredBytes = target.limits.maxStoredBytes / 2))
        }
        check(changed.policyHash() == target.policyHash()) // Characterize the inherited partial hash, do not rewrite it.
        val before = s.journal()
        refuses { ManagedMissionFactory(s.f.control, ManagedContinuousStore(changed, s.f.control, true)).open(s.f.mission, s.f.genesis,
            ManagedAccess.OWNER_RECOVERY, null) { s.f.choice() } }
        val next = changed.copy(stateRoot = s.f.dir("next-${UUID.randomUUID()}"), installationId = UUID.randomUUID())
        val controller = ManagedTransitionController(s.f.control, s.root,
            ManagedTransitionSource(s.f.control, s.f.genesis, InventedDrain(), s.namespace()), InventedCompatibility(), TransitionOwnerAuthority(null),
            ManagedTransitionArchive(s.f.control, changed, next, true))
        refuses { controller.propose(s.f.mission, s.f.d.id, UUID.randomUUID()) }
        check(ManagedFiles.names(next.stateRoot, 1).isEmpty() && s.f.control.binding(s.f.mission)!!.generation == 2L)
        check(s.journal().contentEquals(before))
    }
}

fun main() {
    val cases = listOf(::fullDagAndTwoTransitionsKeepActualOldPayloadProducer, ::everyTransitionEdgeRecoversWithoutChangingTheJournal,
        ::captureSubedgesResumeExactlyOneSeed, ::admissionBusyDoesNotPublishFenceOrStopTheMission,
        ::tamperedOwnerScopeAndOldTargetRefuseBeforeFence, ::changedCurrentJournalMakesProposalStaleAndDoesNotResetHistory,
        ::oldRootRemainsExportableAndNoNewGenerationRecordsAppear, ::signedOwnerUsesSeparateScopeAndWrongKeyCannotAuthorize,
        ::frozenProposalDoesNotBorrowMutableCallerBuffers, ::attemptsAreBoundedIncludingOrphansBeforeFence,
        ::partialSeedIsAbandonedButCanonicalPreparedCannotBeBypassed, ::missingTargetAfterFenceDoesNotRestoreOldReady,
        ::alreadyAppliedAfterNewWriteDoesNotRequireOldJournalOrResetCounters, ::fullSelectionIndexIsChunkedAndOriginalRecordsStayInPlace,
        ::unrelatedMissionKeepsOldRootAllocatorAndWriter, ::sameReleasePreparationHasNoEffectsOrNewBudget, ::ownerWriteCreditsRemainExhaustedAcrossGeneration,
        ::missingCompatibilityCapabilityRefusesBeforeAnyTransitionAllocation,
        ::nestedReady2CannotSupplyItsOwnBaseOrUnboundedDecodeDepth, ::protectedNamespacesRejectRepositoryAndSpoolRootsBeforeAllocation,
        ::boundSignedPolicyCannotBeDowngradedByAnUnsignedController, ::tightCaptureSlotAndByteBudgetsRefuseBeforeFence,
        ::exactFitCaptureHeadroomPreservesAllFourOwnerRecoveryWrites, ::changedInheritedCaptureLedgerCannotResetSourceCharges, ::boundFloor2DestinationAndLimitDriftCannotBecomeANewSourcePolicy)
    cases.forEach { it(); println("PASS ${it.name}") }
    println("PASS P4: ${cases.size} invented in-process scenario groups; no actual release/probe/process/provider/E2E")
}
