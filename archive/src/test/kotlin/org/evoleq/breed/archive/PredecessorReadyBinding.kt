package org.evoleq.breed.archive
import org.evoleq.breed.versions.*
import java.util.UUID
// Exact ReadyBinding excerpt from accepted7c6b36b, class name changed only for test coexistence.
// This characterizes that real predecessor codec, not an installed old process/whole-runtime guarantee.
data class PredecessorReadyBinding(val plan: BirthPlan, val controlId: UUID, val missionsId: UUID, val initialCapture: String,
    val admissionIdentity: String, val producerIdentity: String, val journalIdentity: String) {
    val generation: Long get() = 1
    fun encode(): ByteArray = ManagedFiles.encode("breed-managed-ready-1") { out ->
        val p = plan.encode(); out.writeInt(p.size); out.write(p)
        out.writeUTF(controlId.toString()); out.writeUTF(missionsId.toString()); out.writeLong(generation); out.writeUTF(initialCapture)
        listOf(admissionIdentity, producerIdentity, journalIdentity).forEach(out::writeUTF)
    }
    companion object {
        fun decode(bytes: ByteArray): PredecessorReadyBinding = ManagedFiles.decode(bytes, "breed-managed-ready-1") { i ->
            val n = i.readInt(); managedRequire(n in 1..MANAGED_RECORD_BYTES)
            val p = ByteArray(n); i.readFully(p)
            val control = UUID.fromString(i.readUTF()); val missions = UUID.fromString(i.readUTF())
            managedRequire(i.readLong() == 1L)
            PredecessorReadyBinding(BirthPlan.decode(p), control, missions, i.readUTF(), i.readUTF(), i.readUTF(), i.readUTF())
        }
    }
}
