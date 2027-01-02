package org.evoleq.breed.lab

import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.util.UUID
import kotlin.test.*

class LocalMissionsTest {
    @Test fun externalReplayThroughIdeaRoutingProviderPreservesAuthorization() {
        val resource = requireNotNull(javaClass.classLoader.getResource(
            "com/intellij/openapi/application/ApplicationManager.class"))
        // IDEA supplies its own jar URL connection and may omit CodeSource.
        val archive = resource.toExternalForm().removePrefix("jar:").substringBefore("!/")
        val jar = java.nio.file.Path.of(java.net.URI.create(archive)).parent.resolve("nio-fs.jar")
        assertTrue(Files.isRegularFile(jar), "IDE routing boundary jar must be available")
        java.net.URLClassLoader(arrayOf(jar.toUri().toURL()), ClassLoader.getPlatformClassLoader()).use { loader ->
            val type = loader.loadClass("com.intellij.platform.core.nio.fs.MultiRoutingFileSystemProvider")
            val provider = type.getConstructor(java.nio.file.spi.FileSystemProvider::class.java)
                .newInstance(java.nio.file.FileSystems.getDefault().provider()) as java.nio.file.spi.FileSystemProvider
            val project = Files.createTempDirectory("sample-routing-project")
            val external = Files.createTempDirectory("sample-routing-source")
            Files.writeString(external.resolve("pilot.properties"), """
                mission=sample
                project=sample-project
                repository=unused
                runtimeDirectory=runtime
                verificationContract=sample-contract
            """.trimIndent())
            val genesis = Cooperation.start("sample", listOf(Participant("owner", Role.HUMAN),
                Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
                verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true))
            FileMissionStore(external.resolve("runtime"), genesis).transact { Update(it, Unit) }
            val routedProject = provider.getPath(project.toUri()).toRealPath()
            val routedSource = provider.getPath(external.toUri())
            val opened = mutableListOf<java.nio.file.Path>()
            val local = LocalMissions(routedProject, opened::add)
            val outcome = runCatching { local.replayExternal(routedSource, routedProject, "sample-project", "sample") }
            assertTrue(outcome.isSuccess, "Authorized routed replay failed: ${outcome.exceptionOrNull()}")
            assertEquals(genesis, outcome.getOrThrow().snapshot.state)
            assertFailsWith<IllegalArgumentException> {
                local.replayExternal(routedSource, routedProject, "different-project", "sample")
            }
            Files.createDirectories(project.resolve(".breed-operator/sample"))
            opened.clear()
            assertFailsWith<IllegalArgumentException> {
                local.replayExternal(routedSource, routedProject, "sample-project", "sample")
            }
            assertTrue(opened.isEmpty())
        }
    }

    @Test fun repeatedListingsKeepExactDistinctValidAndRejectedSourceKeysReadOnly() {
        val project = Files.createTempDirectory("breed-lab-list-keys").toRealPath()
        val catalog = Files.createDirectories(project.resolve(".breed-operator"))
        fun createMission(folderName: String, configuredId: String = folderName): java.nio.file.Path {
            val folder = Files.createDirectory(catalog.resolve(folderName))
            Files.writeString(folder.resolve("pilot.properties"), """
                mission=$configuredId
                project=sample-project
                repository=../..
                runtimeDirectory=runtime
                verificationContract=sample-contract
            """.trimIndent())
            val genesis = Cooperation.start(configuredId, listOf(Participant("owner", Role.HUMAN),
                Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
                verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true))
            val runtime = folder.resolve("runtime")
            FileMissionStore(runtime, genesis).transact { Update(it, Unit) }
            Files.delete(runtime.resolve("mission.lock"))
            return folder
        }
        val first = createMission("first")
        val second = createMission("second")
        // A second directory declaring first's identity is rejected, not a second valid first.
        val mismatch = createMission("mismatch", "first")
        val missing = Files.createDirectory(catalog.resolve("missing"))
        val linkedConfig = Files.createDirectory(catalog.resolve("linked-config"))
        Files.createSymbolicLink(linkedConfig.resolve("pilot.properties"), first.resolve("pilot.properties"))
        Files.createSymbolicLink(catalog.resolve("linked-folder"), first)
        Files.writeString(catalog.resolve("ordinary-file"), "not a mission directory")
        val folders = listOf(first, second, mismatch, missing, linkedConfig)
        val journals = listOf(first, second, mismatch).associate {
            it.resolve("runtime/mission.bin").let { journal -> journal to Files.readAllBytes(journal) }
        }
        fun tree() = Files.walk(project).use { it.toList().toSet() }
        val before = tree()
        val local = LocalMissions(project)
        val initial = local.list()
        repeat(2) {
            val cards = local.list()
            assertEquals(initial, cards)
            val keys = cards.map { it.config to it.id }
            assertEquals(folders.map { it.resolve("pilot.properties") to it.fileName.toString() }.toSet(), keys.toSet())
            assertEquals(keys.size, keys.toSet().size, "Every actual exact Path+id key is distinct")
            assertEquals(cards.size, cards.map { it.config }.toSet().size)
            for (folder in listOf(first, second)) {
                val card = cards.single { it.config == folder.resolve("pilot.properties") }
                assertEquals(folder.fileName.toString(), card.id)
                assertNull(card.error)
                assertEquals(0L, card.revision)
            }
            for (folder in listOf(mismatch, missing, linkedConfig)) {
                val card = cards.single { it.config == folder.resolve("pilot.properties") }
                assertEquals(folder.fileName.toString(), card.id)
                assertNotNull(card.error)
                assertNull(card.revision)
                assertNull(card.approvalTarget)
            }
            assertEquals(before, tree(), "Listing creates no files or directories")
            journals.forEach { (journal, bytes) -> assertContentEquals(bytes, Files.readAllBytes(journal)) }
            folders.forEach { assertFalse(Files.exists(it.resolve("runtime/mission.lock"))) }
        }
    }

    @Test fun listingExistingMissionDoesNotCreateLock() {
        val project = Files.createTempDirectory("breed-lab-read-only")
        val folder = Files.createDirectories(project.resolve(".breed-operator/sample"))
        Files.writeString(folder.resolve("pilot.properties"), """
            mission=sample
            project=sample-project
            repository=../..
            runtimeDirectory=runtime
            verificationContract=sample-contract
        """.trimIndent())
        val genesis = Cooperation.start("sample", listOf(Participant("owner", Role.HUMAN),
            Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
            verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true))
        val runtime = folder.resolve("runtime")
        FileMissionStore(runtime, genesis).transact { Update(it, Unit) }
        Files.delete(runtime.resolve("mission.lock"))
        val journal = runtime.resolve("mission.bin")
        val before = Files.readAllBytes(journal)

        assertEquals(0L, LocalMissions(project).list().single().revision)
        assertFalse(Files.exists(runtime.resolve("mission.lock")))
        assertContentEquals(before, Files.readAllBytes(journal))
    }

    @Test fun rejectsLinkedRuntimeAndKeepsValidNeighbor() {
        val project = Files.createTempDirectory("breed-lab-source")
        fun createMission(id: String): java.nio.file.Path {
            val folder = Files.createDirectories(project.resolve(".breed-operator").resolve(id))
            Files.writeString(folder.resolve("pilot.properties"), """
                mission=$id
                project=sample-project
                repository=../..
                runtimeDirectory=runtime
                verificationContract=sample-contract
            """.trimIndent())
            val genesis = Cooperation.start(id, listOf(Participant("owner", Role.HUMAN),
                Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
                verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true))
            val runtime = folder.resolve("runtime")
            FileMissionStore(runtime, genesis).transact { Update(it, Unit) }
            return runtime
        }
        createMission("valid")
        val runtime = createMission("linked")
        val moved = Files.move(runtime, runtime.resolveSibling("moved"))
        Files.createSymbolicLink(runtime, moved.fileName)

        val missions = LocalMissions(project).list().associateBy { it.id }
        assertNotNull(missions.getValue("linked").error)
        assertEquals(0L, missions.getValue("valid").revision)
    }

    @Test fun missingConfigurationIsReportedAsRejectedSource() {
        val project = Files.createTempDirectory("breed-lab-missing-config")
        val folder = Files.createDirectories(project.resolve(".breed-operator/incomplete"))

        val source = LocalMissions(project).list().singleOrNull()

        assertEquals("incomplete", assertNotNull(source).id)
        assertNotNull(source.error)
        assertNull(source.revision)
        Files.list(folder).use { assertEquals(0L, it.count()) }
    }

    @Test fun rejectsRepositoryAliasInImportedConfiguration() {
        val project = Files.createTempDirectory("breed-lab-repository-alias")
        val folder = Files.createDirectories(project.resolve(".breed-operator/sample"))
        Files.createSymbolicLink(folder.resolve("alias"), project)
        Files.writeString(folder.resolve("pilot.properties"), """
            mission=sample
            project=sample-project
            repository=alias
            runtimeDirectory=runtime
            verificationContract=sample-contract
        """.trimIndent())
        val genesis = Cooperation.start("sample", listOf(Participant("owner", Role.HUMAN),
            Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
            verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true))
        FileMissionStore(folder.resolve("runtime"), genesis).transact { Update(it, Unit) }

        assertNotNull(LocalMissions(project).list().single().error)
    }

    @Test fun externalSourceRequiresMatchingProjectAndMission() {
        val project = Files.createTempDirectory("breed-lab-authorized-project")
        val external = Files.createTempDirectory("breed-lab-external-copy")
        Files.writeString(external.resolve("pilot.properties"), """
            mission=sample
            project=sample-project
            repository=/unavailable/original/repository
            runtimeDirectory=runtime
            verificationContract=sample-contract
        """.trimIndent())
        val genesis = Cooperation.start("sample", listOf(Participant("owner", Role.HUMAN),
            Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
            verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true))
        val runtime = external.resolve("runtime")
        FileMissionStore(runtime, genesis).transact { Update(it, Unit) }
        Files.delete(runtime.resolve("mission.lock"))
        val journal = runtime.resolve("mission.bin")
        val before = Files.readAllBytes(journal)
        val local = LocalMissions(project)
        assertTrue(local.list().isEmpty())
        assertEquals(genesis, local.loadExternal(external, project, "sample-project", "sample").state)
        val config = external.resolve("pilot.properties")
        val originalConfig = Files.readString(config)
        Files.writeString(config, originalConfig.replace("runtimeDirectory=runtime", "runtimeDirectory=unselected"))
        assertEquals(genesis, local.loadExternal(external, project, "sample-project", "sample").state)
        Files.writeString(config, originalConfig)
        val replay = local.replayExternal(external, project, "sample-project", "sample")
        assertEquals(genesis, replay.snapshot.state)
        assertEquals(listOf(0L), replay.revisions.map { it.revision })
        assertFailsWith<IllegalArgumentException> {
            local.loadExternal(external, external, "sample-project", "sample")
        }
        assertFailsWith<IllegalArgumentException> {
            local.loadExternal(external, project, "different-project", "sample")
        }
        assertFailsWith<IllegalArgumentException> {
            local.loadExternal(external, project, "sample-project", "different-mission")
        }
        val duplicate = Files.createDirectories(project.resolve(".breed-operator/sample"))
        Files.writeString(duplicate.resolve("pilot.properties"),
            Files.readString(external.resolve("pilot.properties")).replace("/unavailable/original/repository", "../.."))
        FileMissionStore(duplicate.resolve("runtime"), genesis).transact { Update(it, Unit) }
        assertEquals(genesis, local.replayLocal(local.list().single()).snapshot.state)
        assertFailsWith<IllegalArgumentException> {
            local.replayExternal(external, project, "sample-project", "sample")
        }
        assertFalse(Files.exists(runtime.resolve("mission.lock")))
        assertContentEquals(before, Files.readAllBytes(journal))
    }

    @Test fun externalReplayOpensContentOnlyInSelectedSource() {
        val project = Files.createTempDirectory("breed-lab-authorized-project")
        val external = Files.createTempDirectory("breed-lab-external-copy")
        Files.writeString(external.resolve("pilot.properties"), """
            mission=sample
            project=sample-project
            repository=/unavailable/original/repository
            runtimeDirectory=runtime
            verificationContract=sample-contract
        """.trimIndent())
        val genesis = Cooperation.start("sample", listOf(Participant("owner", Role.HUMAN),
            Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
            verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true))
        val runtime = external.resolve("runtime")
        FileMissionStore(runtime, genesis).transact { Update(it, Unit) }
        Files.delete(runtime.resolve("mission.lock"))
        val localFolder = Files.createDirectories(project.resolve(".breed-operator/other"))
        Files.writeString(localFolder.resolve("pilot.properties"),
            Files.readString(external.resolve("pilot.properties"))
                .replace("mission=sample", "mission=other")
                .replace("repository=/unavailable/original/repository", "repository=../.."))
        FileMissionStore(localFolder.resolve("runtime"), Cooperation.start("other", listOf(Participant("owner", Role.HUMAN),
            Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)),
            verificationContract = VerificationContract("sample-project", "sample-contract", "verifier", true)))
            .transact { Update(it, Unit) }

        val opened = mutableListOf<java.nio.file.Path>()
        val replay = LocalMissions(project, opened::add)
            .replayExternal(external, project, "sample-project", "sample")

        assertEquals(genesis, replay.snapshot.state)
        assertEquals(listOf(
            external.resolve("pilot.properties"),
            runtime.resolve("mission.bin"),
            runtime.resolve("mission.bin"),
            external.resolve("pilot.properties")
        ), opened)
    }

    @Test fun externalCollisionDoesNotBypassCatalogBound() {
        val project = Files.createTempDirectory("breed-lab-authorized-project")
        val external = Files.createTempDirectory("breed-lab-external-copy")
        val catalog = Files.createDirectory(project.resolve(".breed-operator"))
        val matching = Files.createDirectory(catalog.resolve("sample"))
        repeat(99) { Files.createDirectory(catalog.resolve("other-$it")) }
        val opened = mutableListOf<java.nio.file.Path>()
        val local = LocalMissions(project, opened::add)

        fun rejection() = assertFailsWith<IllegalArgumentException> {
            local.replayExternal(external, project, "sample-project", matching.fileName.toString())
        }.message

        assertEquals("External source conflicts with a project-local mission", rejection())
        Files.createDirectory(catalog.resolve("overflow"))
        assertEquals("Too many local missions", rejection())
        assertEquals("Too many local missions", assertFailsWith<IllegalArgumentException> {
            local.replayExternal(external, project, "sample-project", "noncolliding")
        }.message)
        assertTrue(opened.isEmpty())
    }

    @Test fun externalReplayRejectsLinkedCatalogBeforeOpeningContent() {
        val project = Files.createTempDirectory("breed-lab-authorized-project")
        val external = Files.createTempDirectory("breed-lab-external-copy")
        val target = Files.createTempDirectory("breed-lab-catalog-target")
        Files.createSymbolicLink(project.resolve(".breed-operator"), target)
        val opened = mutableListOf<java.nio.file.Path>()

        assertEquals("Invalid local mission catalog path", assertFailsWith<IllegalArgumentException> {
            LocalMissions(project, opened::add).replayExternal(external, project, "sample-project", "sample")
        }.message)
        assertTrue(opened.isEmpty())
    }

    @Test fun replayKeepsKernelPrefixesAndPersistedEventIdentity() {
        val folder = Files.createTempDirectory("breed-lab-prefixes")
        val owner = Participant("owner", Role.HUMAN)
        val reviewer = Participant("reviewer", Role.REVIEWER)
        val implementor = Participant("implementor", Role.IMPLEMENTOR)
        val genesis = Cooperation.start("sample", listOf(owner, reviewer, implementor))
        val first = Event("sample", "reviewer-plan", 0, reviewer, Command.Propose("Initial plan"))
        val second = Event("sample", "owner-approval", 1, owner, Command.Approve(first.id))
        val firstState = assertIs<Transition.Applied>(evolve(genesis, first)).state
        val secondState = assertIs<Transition.Applied>(evolve(firstState, second)).state
        FileMissionStore(folder, genesis).transact { Update(Snapshot(secondState), Unit) }

        val projection = Files.newInputStream(folder.resolve("mission.bin")).use { projectReplay(it, genesis) }
        assertEquals(listOf(genesis.phase, firstState.phase, secondState.phase), projection.revisions.map { it.phase })
        assertEquals(secondState, projection.snapshot.state)
        assertEquals(listOf(0L, 1L, 2L), projection.revisions.map { it.revision })
        assertEquals(listOf(null, first.id), projection.timelineAt(1).map { it.event?.id })
        assertEquals(listOf(first.id), projection.componentEvents(Role.REVIEWER, 1).map { it.event?.id })
        assertEquals(emptyList(), projection.edgesThrough(0))
        assertEquals(listOf(first.id), projection.edgesThrough(1).single().eventIds)
        assertEquals(setOf(TransferKind.HANDOFF, TransferKind.APPROVAL),
            projection.edgesThrough(2).map { it.transfer.kind }.toSet())
        assertEquals(Role.REVIEWER, projection.edgesThrough(1).single().transfer.from)
        assertEquals(Role.HUMAN, projection.edgesThrough(1).single().transfer.to)
        assertEquals(null, projection.effectsAt(1))
        assertEquals(projection.snapshot, projection.effectsAt(2))

        val reopened = Files.newInputStream(folder.resolve("mission.bin")).use { projectReplay(it, genesis) }
        val handoff = ReplaySelection.AcceptedEvent(first.id)
        val missing = ReplaySelection.AcceptedEvent("missing-event")
        assertEquals(ReplayPosition.Frame(1), reopened.position(handoff))
        assertEquals(ReplayPosition.Frame(0), reopened.position(ReplaySelection.Origin))
        assertEquals(ReplayPosition.Invalidated(missing), reopened.position(missing))
        assertEquals(ReplayPosition.Frame(2), reopened.position(ReplaySelection.Latest))
        assertEquals(null, reopened.lastHandoffThrough(ReplayPosition.Frame(0)))
        assertEquals(handoff, reopened.lastHandoffThrough(ReplayPosition.Frame(2)))
        assertEquals(listOf(first.id), reopened.edgesThrough(1).single().eventIds)
    }

    @Test fun repeatedQuestionsAndAnswersRetainTheirOwnEvents() {
        val owner = Participant("owner", Role.HUMAN)
        val reviewer = Participant("reviewer", Role.REVIEWER)
        val genesis = Cooperation.start("sample", listOf(owner, reviewer, Participant("implementor", Role.IMPLEMENTOR)))
        val folder = Files.createTempDirectory("breed-lab-questions")
        var state = genesis
        repeat(2) { index ->
            val ask = Event("sample", "ask-$index", state.revision, reviewer, Command.Ask("Question $index"))
            state = assertIs<Transition.Applied>(evolve(state, ask)).state
            val resolve = Event("sample", "resolve-$index", state.revision, owner, Command.Resolve("Answer $index"))
            state = assertIs<Transition.Applied>(evolve(state, resolve)).state
        }
        FileMissionStore(folder, genesis).transact { Update(Snapshot(state), Unit) }
        val projection = Files.newInputStream(folder.resolve("mission.bin")).use { projectReplay(it, genesis) }

        assertEquals("Question 0", projection.revisions[1].question?.text)
        assertEquals(null, projection.revisions[2].question)
        assertEquals("Question 1", projection.revisions[3].question?.text)
        val edges = projection.edgesThrough(4)
        assertEquals(listOf("ask-0", "ask-1"), edges.single { it.transfer.from == Role.REVIEWER }.eventIds)
        assertEquals(TransferKind.INFORMATION, edges.single { it.transfer.from == Role.REVIEWER }.transfer.kind)
        val answers = edges.single { it.transfer.from == Role.HUMAN }
        assertEquals(listOf("resolve-0", "resolve-1"), answers.eventIds)
        assertEquals(TransferKind.INFORMATION, answers.transfer.kind)
        assertEquals(Role.REVIEWER, answers.transfer.to)
    }

    @Test fun longQuestionPrefixMatchesAnIndependentlyCapturedHistory() {
        val owner = Participant("owner", Role.HUMAN)
        val reviewer = Participant("reviewer", Role.REVIEWER)
        val genesis = Cooperation.start("sample", listOf(owner, reviewer, Participant("implementor", Role.IMPLEMENTOR)),
            turnLimit = 64)
        var state = genesis
        fun accept(id: String, participant: Participant, command: Command) {
            val event = Event("sample", id, state.revision, participant, command)
            state = assertIs<Transition.Applied>(evolve(state, event)).state
        }
        fun capture(): ReplayProjection {
            val folder = Files.createTempDirectory("breed-lab-long-question")
            FileMissionStore(folder, genesis).transact { Update(Snapshot(state), Unit) }
            return Files.newInputStream(folder.resolve("mission.bin")).use { projectReplay(it, genesis) }
        }

        repeat(28) { index ->
            accept("ask-$index", reviewer, Command.Ask("Question $index"))
            accept("resolve-$index", owner, Command.Resolve("Answer $index"))
        }
        val text = "What evidence supports the preceding decision? ".repeat(100)
        accept("long-question", reviewer, Command.Ask(text))
        val atQuestion = capture()
        accept("latest-answer", owner, Command.Resolve("Later evidence"))
        val afterAnswer = capture()

        val question = ReplaySelection.AcceptedEvent("long-question")
        val position = assertIs<ReplayPosition.Frame>(afterAnswer.position(question))
        assertEquals(57, position.index)
        val frame = afterAnswer.revisions[position.index]
        assertEquals(57L, frame.revision)
        assertEquals(Role.HUMAN, frame.phase.actor)
        assertEquals(text, frame.question?.text)
        assertEquals(frame, atQuestion.revisions.last())
        assertEquals(atQuestion.timelineAt(57), afterAnswer.timelineAt(57))
        assertEquals(atQuestion.edgesThrough(57), afterAnswer.edgesThrough(57))
        assertEquals(null, afterAnswer.lastHandoffThrough(position))
        assertEquals(null, afterAnswer.effectsAt(57))
        assertEquals(58L, afterAnswer.revisions.last().revision)
        assertEquals(null, afterAnswer.revisions.last().question)
        assertEquals(position, afterAnswer.position(question))
    }

    @Test fun terminalResultKeepsItsReasonAtTheAcceptedRevision() {
        val human = Participant("owner", Role.HUMAN)
        val genesis = Cooperation.start("sample", listOf(human, Participant("reviewer", Role.REVIEWER),
            Participant("implementor", Role.IMPLEMENTOR)))
        val stop = Event("sample", "stop", 0, human, Command.Stop("Operator requested stop"))
        val halted = assertIs<Transition.Applied>(evolve(genesis, stop)).state
        val folder = Files.createTempDirectory("breed-lab-stop")
        FileMissionStore(folder, genesis).transact { Update(Snapshot(halted), Unit) }
        val replay = Files.newInputStream(folder.resolve("mission.bin")).use { projectReplay(it, genesis) }

        assertEquals(null, replay.revisions[0].terminalReason)
        assertEquals(Phase.HALTED, replay.revisions[1].phase)
        assertEquals("Operator requested stop", replay.revisions[1].terminalReason)
        assertEquals(listOf(stop.id), replay.componentEvents(null, 1).map { it.event?.id })
    }

    @Test fun replayDistinguishesFailedVerificationFromAcceptedRiskClosure() {
        val human = Participant("owner", Role.HUMAN)
        val reviewer = Participant("reviewer", Role.REVIEWER)
        val implementor = Participant("implementor", Role.IMPLEMENTOR)
        val contract = VerificationContract("sample-project", "sample-contract", "verifier")
        val genesis = Cooperation.start("sample", listOf(human, reviewer, implementor),
            verificationContract = contract)
        var state = genesis
        fun apply(id: String, participant: Participant, command: Command) {
            state = assertIs<Transition.Applied>(evolve(state,
                Event(state.mission, id, state.revision, participant, command))).state
        }
        apply("initial", reviewer, Command.Propose("Initial plan"))
        apply("initial-approval", human, Command.Approve("initial"))
        apply("independent", implementor, Command.Propose("Independent plan"))
        apply("joint", reviewer, Command.Propose("Joint plan"))
        apply("agreement", implementor, Command.Agree("joint"))
        apply("plan-approval", human, Command.Approve("joint"))
        val candidate = Evidence("a".repeat(40), listOf("synthetic evidence"))
        apply("first-handover", implementor, Command.Handover(candidate))
        val failed = VerificationReceipt(contract.repository, contract.id, "first-handover",
            candidate.commit, false, "local", "failed.xml")
        apply("failed", contract.verifier, Command.Verify(failed))
        apply("second-handover", implementor, Command.Handover(candidate))
        apply("passed", contract.verifier, Command.Verify(failed.copy(
            handoverId = "second-handover", passed = true, artifact = "passed.xml")))
        apply("review", reviewer, Command.Review(candidate, true, "Accepted"))
        val receipt = CiReceipt(contract.repository, contract.id, candidate.commit,
            "run", "job", false, "CI", "report.xml")
        apply("close", human, Command.Close("review", receipt, "Risk accepted", listOf("Follow-up")))
        val folder = Files.createTempDirectory("breed-lab-risk")
        FileMissionStore(folder, genesis).transact { Update(Snapshot(state), Unit) }
        val replay = Files.newInputStream(folder.resolve("mission.bin")).use { projectReplay(it, genesis) }

        val milestones = listOf(
            Triple(1L, "initial", ReplayTransfer(Role.REVIEWER, Role.HUMAN, TransferKind.HANDOFF)),
            Triple(5L, "agreement", ReplayTransfer(Role.IMPLEMENTOR, Role.HUMAN, TransferKind.HANDOFF)),
            Triple(7L, "first-handover", ReplayTransfer(Role.IMPLEMENTOR, Role.VERIFIER, TransferKind.HANDOFF)),
        )
        for ((revision, id, transfer) in milestones) {
            assertTrue(replay.edgesThrough(revision - 1).none { id in it.eventIds })
            assertEquals(transfer, replay.edgesThrough(revision).single { id in it.eventIds }.transfer)
            assertTrue(replay.componentEvents(transfer.from, revision - 1).none { it.event?.id == id })
            assertEquals(id, replay.componentEvents(transfer.from, revision).last().event?.id)
        }
        assertEquals(listOf("first-handover"), replay.edgesThrough(7)
            .single { it.transfer.to == Role.VERIFIER }.eventIds)
        assertEquals(listOf("first-handover", "second-handover"), replay.edgesThrough(9)
            .single { it.transfer.to == Role.VERIFIER }.eventIds)
        assertTrue(replay.edgesThrough(8).any { it.transfer.kind == TransferKind.EVIDENCE && "failed" in it.eventIds })
        assertEquals(Phase.IMPLEMENT, replay.revisions[8].phase)
        assertEquals(Phase.FINAL_GATE, replay.revisions[11].phase)
        assertNull(replay.revisions[11].terminalReason)
        assertEquals(Phase.DONE_WITH_ACCEPTED_RISK, replay.revisions[12].phase)
        assertEquals("Risk accepted", replay.revisions[12].terminalReason)
        assertEquals(listOf("close"), replay.edgesThrough(12)
            .single { it.transfer.kind == TransferKind.RESULT }.eventIds)
        assertEquals(emptySet(), replay.edgesThrough(11)
            .filter { it.transfer.from == Role.VERIFIER && it.transfer.kind.name == "EXECUTION" }
            .flatMap { it.eventIds }.toSet())
    }

    @Test fun approvalsPersistAndRejectStaleCards() {
        val project = Files.createTempDirectory("breed-lab-project")
        val folder = Files.createDirectories(project.resolve(".breed-operator/test-mission"))
        Files.writeString(folder.resolve("pilot.properties"), """
            mission=test-mission
            project=test-project
            repository=../..
            runtimeDirectory=runtime
            verificationContract=test-contract
        """.trimIndent())
        val owner = Participant("owner", Role.HUMAN)
        val reviewer = Participant("reviewer", Role.REVIEWER)
        val implementor = Participant("implementor", Role.IMPLEMENTOR)
        val genesis = Cooperation.start("test-mission", listOf(owner, reviewer, implementor),
            verificationContract = VerificationContract("test-project", "test-contract", "verifier", true))
        // The persisted journal can be populated by any authenticated boundary; no agent is dispatched here.
        val store = FileMissionStore(folder.resolve("runtime"), genesis)
        fun persist(role: Participant, command: Command): String {
            val id = UUID.randomUUID().toString()
            store.transact { snapshot ->
                val result = evolve(snapshot.state, Event("test-mission", id,
                    snapshot.state.revision, role, command))
                assertIs<Transition.Applied>(result)
                Update(snapshot.copy(state = result.state), Unit)
            }
            return id
        }
        persist(reviewer, Command.Propose("First reviewer plan"))
        val local = LocalMissions(project)
        val first = local.list().single()
        assertEquals(Phase.INITIAL_GATE, first.phase)
        assertEquals(1L, first.revision)
        assertTrue(first.next.contains("First reviewer plan"))
        assertTrue(local.approve(first).contains("revision 2"))
        assertFailsWith<IllegalArgumentException> { local.approve(first) }
        assertEquals(Phase.IMPLEMENTOR_PLAN, LocalMissions(project).list().single().phase)
        persist(implementor, Command.Propose("Implementor plan"))
        val plan = persist(reviewer, Command.Propose("Shared cooperation plan"))
        persist(implementor, Command.Agree(plan))
        val second = LocalMissions(project).list().single()
        assertEquals(Phase.PLAN_GATE, second.phase)
        assertEquals(5L, second.revision)
        assertTrue(local.approve(second).contains("revision 6"))
        val final = LocalMissions(project).list().single()
        assertEquals(6L, final.revision)
        assertTrue(final.history.any { it.contains("Approved") })
        assertTrue(Files.size(folder.resolve("runtime/mission.bin")) > 0)
    }
}
