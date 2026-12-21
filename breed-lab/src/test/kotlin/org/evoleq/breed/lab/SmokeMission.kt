package org.evoleq.breed.lab

import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.nio.file.Path

/** A real persisted mission for the disposable IDE smoke project. */
fun main(args: Array<String>) {
    val project = Path.of(args.single()).toRealPath()
    val folder = Files.createDirectories(project.resolve(".breed-operator/lab-smoke"))
    Files.writeString(folder.resolve("pilot.properties"), """
        mission=lab-smoke
        project=lab-smoke
        repository=../..
        runtimeDirectory=runtime
        verificationContract=lab-smoke-v1
    """.trimIndent())
    val reviewer = Participant("reviewer", Role.REVIEWER)
    val genesis = Cooperation.start("lab-smoke", listOf(Participant("owner", Role.HUMAN), reviewer,
        Participant("implementor", Role.IMPLEMENTOR)),
        verificationContract = VerificationContract("lab-smoke", "lab-smoke-v1", "verifier", true))
    val store = FileMissionStore(folder.resolve("runtime"), genesis)
    store.transact { snapshot ->
        require(snapshot.state.revision == 0L)
        val result = evolve(snapshot.state, Event("lab-smoke", "smoke-reviewer-plan", 0,
            reviewer, Command.Propose("Review the local test mission plan.")))
        require(result is Transition.Applied)
        Update(snapshot.copy(state = result.state), Unit)
    }
}
