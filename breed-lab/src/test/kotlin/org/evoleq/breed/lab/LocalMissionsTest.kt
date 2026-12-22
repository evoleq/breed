package org.evoleq.breed.lab

import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.util.UUID
import kotlin.test.*

class LocalMissionsTest {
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
