package org.evoleq.breed.archive

import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions

/** Shared local output capability; callers separately authorize source/config/target separation. */
internal fun <T> privateLocalDirectory(path: Path, action: (SecureDirectoryStream<Path>) -> T): T =
    secureDirectory(path) { directory ->
        val view = directory.getFileAttributeView(PosixFileAttributeView::class.java)
            ?: throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE)
        val attrs = view.readAttributes()
        val owner = path.fileSystem.userPrincipalLookupService.lookupPrincipalByName(System.getProperty("user.name"))
        if (attrs.owner() != owner || attrs.permissions().any { it.name.startsWith("GROUP_") || it.name.startsWith("OTHERS_") })
            throw InventoryFailure(GapCode.UNSAFE_PATH)
        action(directory)
    }

internal fun createPrivateFile(dir: SecureDirectoryStream<Path>, path: Path): FileChannel {
    val channel = dir.newByteChannel(path,
        setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS),
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
    return channel as? FileChannel ?: run { channel.close(); throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE) }
}
