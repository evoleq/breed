package org.evoleq.breed.archive

import java.nio.ByteBuffer
import java.nio.file.Path

/** Local planning aid, not a content approval, source read, or consistency assertion. */
fun writeApprovalDigest(directory: Path, selection: RescueSelection, request: InventoryRequest) {
    val target = directory.toAbsolutePath().normalize()
    if (request.roots.any {
        val source = it.path.toAbsolutePath().normalize()
        target.startsWith(source) || source.startsWith(target)
    } || selection.source?.startsWith(target) == true) throw RescueFailure(RescueCode.POLICY_BLOCKED)
    privateLocalDirectory(target) { dir ->
        createPrivateFile(dir, target.fileSystem.getPath("selection.sha256")).use { file ->
            val bytes = ByteBuffer.wrap((selection.digest() + "\n").toByteArray(Charsets.US_ASCII))
            while (bytes.hasRemaining()) file.write(bytes)
            file.force(true)
        }
    }
}
