package org.evoleq.breed.archive

import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Local fake ciphertext only, no rescue/encryption/restore pipeline, application or network. */
private class DeliveryFixture : AutoCloseable {
    val root: Path = Files.createTempDirectory("breed77-synthetic-delivery-")
    val spool: Path = Files.createDirectory(root.resolve("spool"), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val destination: Path = Files.createDirectory(root.resolve("destination"), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val source: Path = Files.createDirectory(root.resolve("unused-source"))
    val spoolId = UUID.randomUUID().toString()
    val destinationId = UUID.randomUUID()
    val id = UUID.randomUUID()
    val content = ByteArray(32_719) { (it % 239).toByte() }
    val receipt = SpoolReceipt(id, UUID.randomUUID(), content.size.toLong(), sha256(content))
    val age = AgeConfiguration(root.resolve("unused-age"), "v1.4.0", "a".repeat(64), root.resolve("unused-public-keys"), "b".repeat(64))
    val settings = RescueConfiguration(spool, spoolId, true, age)
    val config = InventoryConfiguration(InventoryRequest(listOf(SearchRoot(source))), destination, settings,
        delivery = DestinationConfiguration(destination, destinationId, RetryPolicy(2, 0)))
    init {
        Files.writeString(spool.resolve(".breed-spool-id"), spoolId)
        Files.writeString(destination.resolve(".breed-archive-id"), destinationId.toString())
        Files.write(spool.resolve("$id.zip.age"), content)
        Files.write(spool.resolve("$id.ready"), receipt.encode())
    }
    fun service(checkpoint: (DeliveryStep) -> Unit = {}) = DeliveryService(true, checkpoint)
    fun ready() = Files.exists(destination.resolve("$id.ready"))
    fun payload(): Path = Files.list(destination).use { files -> files.filter { it.toString().endsWith(".payload-pending") }.findFirst().orElseThrow() }
    fun preparePartial(bytes: ByteArray) {
        var once = true
        val result = service { step ->
            if (once && step == DeliveryStep.RESERVATION) {
                once = false
                val token = Files.readString(destination.resolve("$id.reservation")).lineSequence().first { it.startsWith("token=") }.removePrefix("token=")
                Files.write(destination.resolve("$id.$token.payload-pending"), bytes)
                throw TransferFailure(TransferCode.RECOVERY_REQUIRED)
            }
        }.deliver(config, id)
        check(result.state == DeliveryState.RECOVERY_REQUIRED)
    }
    override fun close() { root.toFile().deleteRecursively() }
}

private fun localDeliveryIsVerifiedAndIdempotent() = DeliveryFixture().use { f ->
    val before = Files.readAllBytes(f.spool.resolve("${f.id}.zip.age"))
    val result = f.service().deliver(f.config, f.id)
    check(result.state == DeliveryState.DELIVERED && f.ready())
    check(Files.readAllBytes(f.destination.resolve("${f.id}.zip.age")).contentEquals(before))
    check(readReceipt(f.destination, f.id) == f.receipt)
    check(f.service().localStatus(f.config, f.id) == DeliveryState.DELIVERED)
    check(f.service().deliver(f.config, f.id).state == DeliveryState.ALREADY_DELIVERED)
    check(before.contentEquals(Files.readAllBytes(f.spool.resolve("${f.id}.zip.age"))))
    val files = Files.list(f.spool).use { it.filter { p -> p.toString().endsWith(".status") }.toList() }
    check(files.isNotEmpty() && files.all { f.source.toString() !in Files.readString(it) && "unused" !in Files.readString(it) })
}

private fun offlineRetryDoesNotCreateDestinationRoot() = DeliveryFixture().use { f ->
    val offline = f.root.resolve("offline")
    var connects = 0
    val result = f.service { step ->
        if (step == DeliveryStep.CONNECT) {
            connects++
            if (connects == 1) Files.move(f.destination, offline)
            else Files.move(offline, f.destination)
        }
    }.deliver(f.config, f.id)
    check(result.state == DeliveryState.DELIVERED && result.attempts == 2)
    Files.move(f.destination, offline)
    val unavailable = f.service().deliver(f.config, f.id)
    check(unavailable.state == DeliveryState.OFFLINE && unavailable.attempts == 2)
    check(!Files.exists(f.destination))
}

private fun everyDurableCheckpointCanBeReconciled() {
    for (point in listOf(DeliveryStep.INTENT, DeliveryStep.RESERVATION, DeliveryStep.PAYLOAD, DeliveryStep.CIPHER, DeliveryStep.READY)) {
        DeliveryFixture().use { f ->
            val first = f.service { if (it == point) throw TransferFailure(TransferCode.RECOVERY_REQUIRED) }.deliver(f.config, f.id)
            check(first.state == DeliveryState.RECOVERY_REQUIRED)
            if (point == DeliveryStep.READY) {
                check(f.ready())
                check(f.service().localStatus(f.config, f.id) == DeliveryState.RECOVERY_REQUIRED)
            }
            val next = f.service().deliver(f.config, f.id)
            check(next.state in setOf(DeliveryState.DELIVERED, DeliveryState.ALREADY_DELIVERED))
            check(f.ready() && f.service().localStatus(f.config, f.id) == DeliveryState.DELIVERED)
        }
    }
}

private fun partialPayloadResumesOnlyAfterMatchingPrefix() = DeliveryFixture().use { f ->
    val prefix = f.content.copyOf(9001)
    f.preparePartial(prefix)
    check(Files.readAllBytes(f.payload()).contentEquals(prefix))
    check(f.service().deliver(f.config, f.id).state == DeliveryState.DELIVERED)
    check(Files.readAllBytes(f.payload()).contentEquals(f.content))
}

private fun mismatchingPartialAndForeignReservationArePreserved() = DeliveryFixture().use { f ->
    val prefix = "invented-wrong-prefix".toByteArray()
    f.preparePartial(prefix)
    check(f.service().deliver(f.config, f.id).state == DeliveryState.INTEGRITY_FAILURE)
    check(!f.ready() && Files.readAllBytes(f.payload()).contentEquals(prefix))
    val reservation = f.destination.resolve("${f.id}.reservation")
    Files.writeString(reservation, "invented-foreign-reservation")
    check(f.service().deliver(f.config, f.id).state == DeliveryState.FOREIGN_RESERVATION)
    check(Files.readString(reservation) == "invented-foreign-reservation")
}

private fun targetMismatchCollisionAndCorruptionNeverOverwrite() = DeliveryFixture().use { f ->
    Files.writeString(f.destination.resolve(".breed-archive-id"), UUID.randomUUID().toString())
    check(f.service().deliver(f.config, f.id).state == DeliveryState.CONFLICT)
    check(!f.ready())
    Files.writeString(f.destination.resolve(".breed-archive-id"), f.destinationId.toString())
    check(f.service().deliver(f.config, f.id).state == DeliveryState.DELIVERED)
    val before = Files.readAllBytes(f.destination.resolve("${f.id}.zip.age"))
    val changed = f.content.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
    Files.write(f.spool.resolve("${f.id}.zip.age"), changed)
    Files.write(f.spool.resolve("${f.id}.ready"), f.receipt.copy(sha256 = sha256(changed)).encode())
    check(f.service().deliver(f.config, f.id).state == DeliveryState.CONFLICT)
    check(Files.readAllBytes(f.destination.resolve("${f.id}.zip.age")).contentEquals(before))
    Files.write(f.spool.resolve("${f.id}.zip.age"), f.content)
    Files.write(f.spool.resolve("${f.id}.ready"), f.receipt.encode())
    Files.writeString(f.destination.resolve("${f.id}.zip.age"), "invented corrupt destination")
    check(f.service().deliver(f.config, f.id).state == DeliveryState.INTEGRITY_FAILURE)
}

private fun concurrentPublisherIsBusyAndDoesNotBreakReservation() = DeliveryFixture().use { f ->
    val executor = Executors.newSingleThreadExecutor()
    try {
        var checked = false
        val first = f.service { step ->
            if (step == DeliveryStep.RESERVATION) {
                val other = executor.submit<DeliveryResult> { f.service().deliver(f.config, f.id) }.get(5, TimeUnit.SECONDS)
                check(other.state == DeliveryState.BUSY)
                checked = true
            }
        }.deliver(f.config, f.id)
        check(checked && first.state == DeliveryState.DELIVERED)
    } finally { executor.shutdownNow() }
}

private fun strictReceiptsAndUnsafeRootsFailClosed() = DeliveryFixture().use { f ->
    val bad = f.receipt.encode().toString(Charsets.US_ASCII).replace("bytes=", "extra=1\nbytes=")
    check(runCatching { parseReceipt(bad.toByteArray(), f.id) }.exceptionOrNull() is TransferFailure)
    val alias = Files.createSymbolicLink(f.root.resolve("alias"), f.destination)
    val destinationSettings = requireNotNull(f.config.delivery)
    val linked = f.config.copy(destination = alias, delivery = destinationSettings.copy(directory = alias))
    check(f.service().deliver(linked, f.id).state == DeliveryState.UNSAFE_PATH)
    check(!f.ready())
    check(runCatching { f.service().deliver(f.config.copy(delivery = destinationSettings.copy(directory = f.source)), f.id) }
        .exceptionOrNull() is TransferFailure)
}

fun main() {
    val checks = listOf(::localDeliveryIsVerifiedAndIdempotent, ::offlineRetryDoesNotCreateDestinationRoot,
        ::everyDurableCheckpointCanBeReconciled, ::partialPayloadResumesOnlyAfterMatchingPrefix,
        ::mismatchingPartialAndForeignReservationArePreserved, ::targetMismatchCollisionAndCorruptionNeverOverwrite,
        ::concurrentPublisherIsBusyAndDoesNotBreakReservation, ::strictReceiptsAndUnsafeRootsFailClosed)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS delivery: ${checks.size} focused synthetic scenarios; local fake ciphertext only")
}
