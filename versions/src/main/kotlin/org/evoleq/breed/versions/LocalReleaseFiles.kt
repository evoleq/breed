package org.evoleq.breed.versions

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.*
import java.security.MessageDigest

/** Release-specific adapter: secure relative tree closure, bounded copying and POSIX sealing. */
internal object LocalReleaseFiles {
    private val owner get() = FileSystems.getDefault().userPrincipalLookupService.lookupPrincipalByName(System.getProperty("user.name"))
    fun requireHost() {
        demand(System.getProperty("os.name").lowercase(java.util.Locale.ROOT).startsWith("linux"), ReleaseCode.UNSUPPORTED)
    }
    fun <T> directory(path: Path, action: (SecureDirectoryStream<Path>) -> T): T = guarded {
        requireHost()
        demand(path.isAbsolute && path == path.normalize() && path.fileSystem == FileSystems.getDefault(), ReleaseCode.UNSAFE_PATH)
        Files.newDirectoryStream(path.root).use { stream ->
            val root = stream as? SecureDirectoryStream<Path> ?: throw ReleaseFailure(ReleaseCode.UNSUPPORTED)
            fun descend(dir: SecureDirectoryStream<Path>, index: Int): T {
                if (index == path.nameCount) return action(dir)
                val name = path.getName(index)
                val before = attrs(dir, name)
                demand(before.isDirectory && !before.isSymbolicLink && !before.isOther, ReleaseCode.UNSAFE_PATH)
                val result = dir.newDirectoryStream(name, NOFOLLOW_LINKS).use { child ->
                    demand(child.getFileAttributeView(BasicFileAttributeView::class.java).readAttributes().fileKey() == before.fileKey(), ReleaseCode.CHANGED)
                    descend(child,index+1)
                }
                demand(attrs(dir,name).fileKey() == before.fileKey(), ReleaseCode.CHANGED)
                return result
            }
            descend(root,0)
        }
    }
    fun attrs(dir: SecureDirectoryStream<Path>, name: Path): BasicFileAttributes =
        dir.getFileAttributeView(name,BasicFileAttributeView::class.java,NOFOLLOW_LINKS).readAttributes().also {
            demand(it.fileKey()!=null,ReleaseCode.UNSUPPORTED)
        }
    fun exists(path: Path): Boolean = directory(path.parent) {
        try { attrs(it,path.fileName); true } catch (_: NoSuchFileException) { false }
    }
    fun permissions(path: Path): Set<PosixFilePermission> = directory(path.parent) { dir ->
        val view = dir.getFileAttributeView(path.fileName,PosixFileAttributeView::class.java,NOFOLLOW_LINKS)
            ?: throw ReleaseFailure(ReleaseCode.UNSUPPORTED)
        val value = view.readAttributes()
        demand(value.owner()==owner && !value.isSymbolicLink && !value.isOther,ReleaseCode.UNSAFE_PATH)
        value.permissions()
    }
    fun privateDirectory(path: Path) {
        directory(path) { dir ->
            val value = (dir.getFileAttributeView(PosixFileAttributeView::class.java)
                ?: throw ReleaseFailure(ReleaseCode.UNSUPPORTED)).readAttributes()
            demand(value.owner()==owner && value.permissions().none { it.name.startsWith("GROUP_") || it.name.startsWith("OTHERS_") },ReleaseCode.UNSAFE_PATH)
        }
    }
    fun setMode(path: Path, mode: String) = directory(path.parent) { dir ->
        (dir.getFileAttributeView(path.fileName,PosixFileAttributeView::class.java,NOFOLLOW_LINKS)
            ?: throw ReleaseFailure(ReleaseCode.UNSUPPORTED)).setPermissions(PosixFilePermissions.fromString(mode))
    }
    fun createDirectory(path: Path) = directory(path.parent) { dir ->
        demand(!exists(path),ReleaseCode.CONFLICT)
        // Directory creation has no SDS API. Parent is owner-controlled and retained; validate its identity around all effects.
        Files.createDirectory(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        val created=attrs(dir,path.fileName)
        demand(created.isDirectory && !created.isSymbolicLink,ReleaseCode.UNSAFE_PATH)
    }
    fun createFile(dir: SecureDirectoryStream<Path>, name: Path): FileChannel =
        dir.newByteChannel(name,setOf(StandardOpenOption.CREATE_NEW,StandardOpenOption.READ,StandardOpenOption.WRITE,NOFOLLOW_LINKS),
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))) as? FileChannel
            ?: throw ReleaseFailure(ReleaseCode.UNSUPPORTED)
    fun write(path: Path, bytes: ByteArray) = directory(path.parent) { dir ->
        createFile(dir,path.fileName).use { channel ->
            val buffer=ByteBuffer.wrap(bytes); while(buffer.hasRemaining()) channel.write(buffer)
            channel.force(true)
        }
    }
    private fun regular(dir: SecureDirectoryStream<Path>, path: Path): BasicFileAttributes {
        val value=attrs(dir,path.fileName)
        demand(value.isRegularFile && !value.isSymbolicLink && !value.isOther,ReleaseCode.UNSAFE_PATH)
        // Linux-only additional link exclusion. Pathname metadata is compared to the retained handle; content opens remain relative.
        val full=Files.readAttributes(path,BasicFileAttributes::class.java,NOFOLLOW_LINKS)
        demand(full.fileKey()==value.fileKey() && (Files.getAttribute(path,"unix:nlink",NOFOLLOW_LINKS) as Number).toLong()==1L,ReleaseCode.UNSAFE_PATH)
        return value
    }
    fun regularMetadata(path: Path) = directory(path.parent) { regular(it,path) }
    private fun unchanged(a: BasicFileAttributes,b: BasicFileAttributes) = a.fileKey()==b.fileKey() && a.size()==b.size() && a.lastModifiedTime()==b.lastModifiedTime()
    fun stream(path: Path, max: Long, consume: (ByteArray,Int)->Unit): Pair<Long,String> = directory(path.parent) { dir ->
        interrupted()
        val before=regular(dir,path)
        demand(before.size()<=max,ReleaseCode.BUDGET)
        val hash=MessageDigest.getInstance("SHA-256");var size=0L
        dir.newByteChannel(path.fileName,setOf(StandardOpenOption.READ,NOFOLLOW_LINKS)).use { channel ->
            val buffer=ByteBuffer.allocate(8192)
            while(true) {
                interrupted();buffer.clear();buffer.limit(minOf(buffer.capacity().toLong(),max-size+1).toInt())
                val n=channel.read(buffer);if(n<0)break
                size+=n;demand(size<=max,ReleaseCode.BUDGET)
                hash.update(buffer.array(),0,n);consume(buffer.array(),n)
            }
            demand(channel.size()==size,ReleaseCode.CHANGED)
        }
        demand(unchanged(before,regular(dir,path)) && size==before.size(),ReleaseCode.CHANGED)
        size to hash.digest().hex()
    }
    fun bytes(path: Path,max: Int): ByteArray = ByteArrayOutputStream().also { out -> stream(path,max.toLong()) { b,n -> out.write(b,0,n) } }.toByteArray()
    fun copy(source: Path,target: Path,expected: ReleaseFile) = directory(target.parent) { dir ->
        createFile(dir,target.fileName).use { channel ->
            val observed=stream(source,expected.bytes) { b,n ->
                val buffer=ByteBuffer.wrap(b,0,n);while(buffer.hasRemaining()) channel.write(buffer)
            }
            demand(observed==expected.bytes to expected.sha256,ReleaseCode.INTEGRITY)
            channel.force(true)
        }
    }

    /** Exact regular tree. Directory identities remain held during traversal; no follow/find/copy recursion. */
    fun tree(root: Path,limit: Int,visit: (String,Path)->Unit): Set<String> = directory(root) { start ->
        val paths=linkedSetOf<String>();var count=0
        fun walk(dir: SecureDirectoryStream<Path>,base: String) {
            for(entry in dir) {
                interrupted();demand(++count<=limit,ReleaseCode.BUDGET)
                val name=entry.fileName.toString();val relative=if(base.isEmpty())name else "$base/$name"
                demand(relative.length<=240 && relative.split('/').size<=8,ReleaseCode.BUDGET)
                val value=attrs(dir,entry.fileName)
                demand(!value.isSymbolicLink && !value.isOther,ReleaseCode.UNSAFE_PATH)
                demand(paths.add(relative),ReleaseCode.CONFLICT)
                if(value.isDirectory) {
                    portablePath(relative)
                    demand(relative in setOf("bin","lib"),ReleaseCode.UNSAFE_PATH)
                    dir.newDirectoryStream(entry.fileName,NOFOLLOW_LINKS).use { child ->
                        demand(child.getFileAttributeView(BasicFileAttributeView::class.java).readAttributes().fileKey()==value.fileKey(),ReleaseCode.CHANGED)
                        walk(child,relative)
                    }
                    demand(attrs(dir,entry.fileName).fileKey()==value.fileKey(),ReleaseCode.CHANGED)
                } else {
                    demand(value.isRegularFile,ReleaseCode.UNSAFE_PATH)
                    visit(relative,root.resolve(relative))
                }
            }
        }
        walk(start,"");paths
    }
    fun directories(files: List<ReleaseFile>): Set<String> = files.flatMap { file ->
        val parts=file.path.split('/');(1 until parts.size).map { parts.take(it).joinToString("/") }
    }.toSet()
}
