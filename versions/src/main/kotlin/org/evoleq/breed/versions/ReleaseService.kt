package org.evoleq.breed.versions

import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock

private val catalogWriter=ReentrantLock()
data class ReleaseCatalog(val root: Path,val expectedId: UUID,val localPersistentConfirmed: Boolean,
    val limits: ReleaseLimits=ReleaseLimits()) {
    init { require(root.isAbsolute && root==root.normalize()) }
}
enum class InstallState { INSTALLED, ALREADY_INSTALLED }
data class InstallReceipt(val releaseId: String,val state: InstallState)
internal enum class InstallStep { SOURCE_VERIFIED, STAGE_CREATED, FILE_COPIED, MANIFEST_WRITTEN, SEALED, BEFORE_PUBLISH, AFTER_PUBLISH }

/** No mission/default/runner capability is owned here. Publication is the final same-root directory rename. */
class ReleaseService internal constructor(private val syntheticCatalog: Boolean,
    private val checkpoint: (InstallStep)->Unit = {}) {
    constructor():this(false)

    /** Local Gradle output only, not a build/download operation. Complete exact tree becomes the approval proposal. */
    fun describe(source: Path,metadata: ReleaseMetadata,limits: ReleaseLimits=ReleaseLimits(), profile: ReleaseProfile=ReleaseProfile.LEGACY): ReleaseManifest = guarded {
        val files=mutableListOf<ReleaseFile>();var total=0L
        val paths=LocalReleaseFiles.tree(source,limits.files+2) { name,path ->
            portablePath(name);demand(payloadPath(name),ReleaseCode.UNSAFE_PATH)
            demand(files.size<limits.files,ReleaseCode.BUDGET)
            val observed=LocalReleaseFiles.stream(path,minOf(limits.fileBytes,limits.totalBytes-total)) { _,_-> }
            total+=observed.first
            if(name=="bin/pilot" && metadata.os==ReleaseOs.LINUX)
                demand(LocalReleaseFiles.permissions(path).contains(java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE),ReleaseCode.INVALID_INPUT)
            files+=ReleaseFile(name,observed.first,observed.second,name=="bin/pilot")
        }
        val manifest=ReleaseManifest(metadata,files,profile)
        demand(paths==manifest.files.map{it.path}.toSet()+LocalReleaseFiles.directories(manifest.files),ReleaseCode.INTEGRITY)
        manifest
    }

    /** Expected digest must have been approved independently, NOT read from an adjacent untrusted sidecar. */
    fun install(source: Path,manifestBytes: ByteArray,approvedDigest: String,catalog: ReleaseCatalog): InstallReceipt = guarded {
        demand(manifestBytes.size<=MANIFEST_LIMIT,ReleaseCode.BUDGET)
        val bytes=manifestBytes.copyOf()
        demand(isHash(approvedDigest) && digest(bytes)==approvedDigest,ReleaseCode.INTEGRITY)
        val manifest=ReleaseManifest.parse(bytes)
        platform(manifest)
        separation(source,catalog.root)
        validateTree(source,manifest,catalog.limits,false)
        checkpoint(InstallStep.SOURCE_VERIFIED)
        locked(catalog) {
            val target=catalog.root.resolve(manifest.id)
            if(LocalReleaseFiles.exists(target)) {
                verifyInstalled(target,manifest,catalog.limits)
                return@locked InstallReceipt(manifest.id,InstallState.ALREADY_INSTALLED)
            }
            capacity(catalog,manifest.files.sumOf{it.bytes}+bytes.size+256)
            val stage=catalog.root.resolve("staging-${UUID.randomUUID()}")
            LocalReleaseFiles.createDirectory(stage)
            checkpoint(InstallStep.STAGE_CREATED)
            for(name in LocalReleaseFiles.directories(manifest.files).sortedBy{it.count{c->c=='/'}})
                LocalReleaseFiles.createDirectory(stage.resolve(name))
            for(file in manifest.files) {
                LocalReleaseFiles.copy(source.resolve(file.path),stage.resolve(file.path),file)
                checkpoint(InstallStep.FILE_COPIED)
            }
            LocalReleaseFiles.write(stage.resolve(MANIFEST),bytes)
            LocalReleaseFiles.write(stage.resolve(READY),ready(manifest.id))
            checkpoint(InstallStep.MANIFEST_WRITTEN)
            seal(stage,manifest)
            checkpoint(InstallStep.SEALED)
            verifyInstalled(stage,manifest,catalog.limits)
            // Detect source tree additions/removals/changes without trusting the earlier inventory.
            validateTree(source,manifest,catalog.limits,false)
            checkpoint(InstallStep.BEFORE_PUBLISH)
            validateCatalog(catalog)
            demand(!LocalReleaseFiles.exists(target),ReleaseCode.CONFLICT)
            // Retained parent handles give same-filesystem atomic publication. SDS.move may replace a target,
            // so the stable catalog lock and explicit absence check own the owner-controlled namespace.
            // Never use an unlocked ATOMIC_MOVE as a no-replace guarantee.
            LocalReleaseFiles.directory(catalog.root) { parent -> parent.move(stage.fileName,parent,target.fileName) }
            try {
                checkpoint(InstallStep.AFTER_PUBLISH)
                validateCatalog(catalog)
                verifyInstalled(target,manifest,catalog.limits)
            } catch (_: Exception) { throw ReleaseFailure(ReleaseCode.PUBLICATION_UNCERTAIN) }
            InstallReceipt(manifest.id,InstallState.INSTALLED)
        }
    }
    fun verify(catalog: ReleaseCatalog,id: String): InstallReceipt = guarded {
        demand(isHash(id),ReleaseCode.INVALID_INPUT)
        locked(catalog) {
            val target=catalog.root.resolve(id)
            val manifest=ReleaseManifest.parse(LocalReleaseFiles.bytes(target.resolve(MANIFEST),MANIFEST_LIMIT))
            demand(manifest.id==id,ReleaseCode.INTEGRITY);platform(manifest)
            verifyInstalled(target,manifest,catalog.limits)
            InstallReceipt(id,InstallState.ALREADY_INSTALLED)
        }
    }
    /** Returns metadata only after complete installed-tree verification, under the same catalog lock. */
    fun manifest(catalog: ReleaseCatalog, id: String): ReleaseManifest = guarded {
        demand(isHash(id), ReleaseCode.INVALID_INPUT)
        locked(catalog) {
            val target = catalog.root.resolve(id)
            val manifest = ReleaseManifest.parse(LocalReleaseFiles.bytes(target.resolve(MANIFEST), MANIFEST_LIMIT))
            demand(manifest.id == id, ReleaseCode.INTEGRITY)
            platform(manifest); verifyInstalled(target, manifest, catalog.limits)
            manifest
        }
    }
    private fun platform(manifest: ReleaseManifest) {
        LocalReleaseFiles.requireHost()
        demand(manifest.metadata.os==ReleaseOs.LINUX,ReleaseCode.UNSUPPORTED)
        val arch=when(System.getProperty("os.arch")) { "amd64","x86_64"->ReleaseArch.AMD64;"aarch64","arm64"->ReleaseArch.ARM64;else->null }
        demand(arch==manifest.metadata.arch && Runtime.version().feature()>=21,ReleaseCode.UNSUPPORTED)
    }
    private fun separation(a: Path,b: Path) {
        demand(a.isAbsolute && a==a.normalize() && !a.startsWith(b) && !b.startsWith(a),ReleaseCode.UNSAFE_PATH)
    }
    private fun ready(id: String)="breed-release-ready-1\n$id\nEND\n".toByteArray(Charsets.US_ASCII)
    private fun seal(root: Path,manifest: ReleaseManifest) {
        for(file in manifest.files) LocalReleaseFiles.setMode(root.resolve(file.path),if(file.executable)"r-x------" else "r--------")
        for(name in listOf(MANIFEST,READY))LocalReleaseFiles.setMode(root.resolve(name),"r--------")
        for(name in LocalReleaseFiles.directories(manifest.files).sortedByDescending{it.count{c->c=='/'}})
            LocalReleaseFiles.setMode(root.resolve(name),"r-x------")
        LocalReleaseFiles.setMode(root,"r-x------")
    }
    private fun validateTree(root: Path,manifest: ReleaseManifest,limits: ReleaseLimits,sealed: Boolean) {
        demand(manifest.files.size<=limits.files && manifest.files.all{it.bytes<=limits.fileBytes} &&
            manifest.files.sumOf{it.bytes}<=limits.totalBytes,ReleaseCode.BUDGET)
        val expected=manifest.files.associateBy{it.path}
        val allowed=expected.keys+LocalReleaseFiles.directories(manifest.files)+(if(sealed)setOf(MANIFEST,READY) else emptySet())
        val observed=LocalReleaseFiles.tree(root,limits.files+4) { name,path ->
            val file=expected[name]
            if(file!=null) {
                val hash=LocalReleaseFiles.stream(path,file.bytes){_,_->}
                demand(hash==file.bytes to file.sha256,ReleaseCode.INTEGRITY)
                if(sealed) demand(LocalReleaseFiles.permissions(path)==PosixFilePermissions.fromString(if(file.executable)"r-x------" else "r--------"),ReleaseCode.INTEGRITY)
                else if(file.executable) demand(LocalReleaseFiles.permissions(path).contains(java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE),ReleaseCode.INVALID_INPUT)
            } else demand(sealed && name in setOf(MANIFEST,READY),ReleaseCode.INTEGRITY)
        }
        demand(observed==allowed,ReleaseCode.INTEGRITY)
        if(sealed) {
            for(name in LocalReleaseFiles.directories(manifest.files)+"")
                demand(LocalReleaseFiles.permissions(if(name.isEmpty())root else root.resolve(name))==PosixFilePermissions.fromString("r-x------"),ReleaseCode.INTEGRITY)
        }
    }
    private fun verifyInstalled(root: Path,manifest: ReleaseManifest,limits: ReleaseLimits) {
        demand(LocalReleaseFiles.bytes(root.resolve(MANIFEST),MANIFEST_LIMIT).contentEquals(manifest.encode()) &&
            LocalReleaseFiles.bytes(root.resolve(READY),256).contentEquals(ready(manifest.id)),ReleaseCode.INTEGRITY)
        for(name in listOf(MANIFEST,READY)) demand(LocalReleaseFiles.permissions(root.resolve(name))==PosixFilePermissions.fromString("r--------"),ReleaseCode.INTEGRITY)
        validateTree(root,manifest,limits,true)
    }
    private fun validateCatalog(catalog: ReleaseCatalog) {
        interrupted();LocalReleaseFiles.requireHost()
        demand(catalog.localPersistentConfirmed,ReleaseCode.UNSAFE_PATH)
        LocalReleaseFiles.privateDirectory(catalog.root)
        if(!syntheticCatalog) {
            demand(!catalog.root.startsWith(Path.of(System.getProperty("java.io.tmpdir"))) && !catalog.root.startsWith(Path.of("/var/tmp")),ReleaseCode.UNSAFE_PATH)
        }
        val type=Files.getFileStore(catalog.root).type().lowercase(java.util.Locale.ROOT)
        demand(listOf("nfs","cifs","smb","fuse","tmpfs","ramfs").none{it in type},ReleaseCode.UNSUPPORTED)
        demand(LocalReleaseFiles.bytes(catalog.root.resolve(".breed-versions-id"),128).toString(Charsets.US_ASCII)=="${catalog.expectedId}\n",ReleaseCode.CONFLICT)
    }
    private fun capacity(catalog: ReleaseCatalog,additional: Long) {
        var total=0L;var count=0
        LocalReleaseFiles.directory(catalog.root) { dir ->
            var topEntries=0
            fun sizes(d: SecureDirectoryStream<Path>,depth: Int) {
                demand(depth<=9,ReleaseCode.BUDGET)
                for(entry in d) {
                    if(depth==0)demand(++topEntries<=catalog.limits.rootEntries,ReleaseCode.BUDGET)
                    demand(++count<=catalog.limits.rootEntries*(catalog.limits.files+5),ReleaseCode.BUDGET)
                    val a=LocalReleaseFiles.attrs(d,entry.fileName)
                    demand(!a.isSymbolicLink && !a.isOther,ReleaseCode.UNSAFE_PATH)
                    if(a.isDirectory)d.newDirectoryStream(entry.fileName,LinkOption.NOFOLLOW_LINKS).use{sizes(it,depth+1)}
                    else {
                        demand(a.isRegularFile,ReleaseCode.UNSAFE_PATH)
                        demand(a.size() in 0..catalog.limits.storedBytes-total,ReleaseCode.BUDGET)
                        total+=a.size()
                    }
                }
            }
            sizes(dir,0)
            // Stage and final release occupy one additional top-level entry, including failed attempts.
            demand(topEntries<catalog.limits.rootEntries,ReleaseCode.BUDGET)
        }
        demand(additional<=catalog.limits.storedBytes-total,ReleaseCode.BUDGET)
    }
    private fun <T> locked(catalog: ReleaseCatalog,action: ()->T): T {
        validateCatalog(catalog)
        demand(!catalogWriter.isHeldByCurrentThread && catalogWriter.tryLock(),ReleaseCode.BUSY)
        try {
            return LocalReleaseFiles.directory(catalog.root) { dir ->
                val name=catalog.root.fileSystem.getPath(".install.lock")
                if(!LocalReleaseFiles.exists(catalog.root.resolve(name))) {
                    LocalReleaseFiles.directory(catalog.root) { contents ->
                        var entries=0
                        for(ignored in contents) demand(++entries<catalog.limits.rootEntries,ReleaseCode.BUDGET)
                    }
                }
                val channel=try{LocalReleaseFiles.createFile(dir,name)}catch(_:FileAlreadyExistsException){
                    demand(LocalReleaseFiles.permissions(catalog.root.resolve(name))==PosixFilePermissions.fromString("rw-------"),ReleaseCode.UNSAFE_PATH)
                    LocalReleaseFiles.regularMetadata(catalog.root.resolve(name))
                    dir.newByteChannel(name,setOf(StandardOpenOption.READ,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)) as? FileChannel
                        ?:throw ReleaseFailure(ReleaseCode.UNSUPPORTED)
                }
                channel.use {
                    val lock=try{it.tryLock()}catch(_:OverlappingFileLockException){null}
                    demand(lock!=null,ReleaseCode.BUSY)
                    lock!!.use{validateCatalog(catalog);action()}
                }
            }
        }finally{catalogWriter.unlock()}
    }
}
