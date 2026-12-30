package org.evoleq.breed.versions

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** All bytes/metadata are invented, including fake jars. No archive/pilot/provider executable is ever run. */
private class Fixture : AutoCloseable {
    val root=Files.createTempDirectory("breed78-invented-release-")
    fun dir(name: String): Path=Files.createDirectory(root.resolve(name),PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val source=dir("source");val catalog=dir("catalog");val report=dir("report")
    val identity=UUID.randomUUID()
    val configuration=ReleaseCatalog(catalog,identity,true)
    val metadata=ReleaseMetadata("a".repeat(40),"invented-A",ReleaseOs.LINUX,
        if(System.getProperty("os.arch") in setOf("aarch64","arm64"))ReleaseArch.ARM64 else ReleaseArch.AMD64)
    init {
        Files.writeString(catalog.resolve(".breed-versions-id"),"$identity\n")
        Files.createDirectory(source.resolve("bin"));Files.createDirectory(source.resolve("lib"))
        Files.writeString(source.resolve("bin/pilot"),"Invented non-executable script fixture; never launch\n")
        Files.setPosixFilePermissions(source.resolve("bin/pilot"),PosixFilePermissions.fromString("rwx------"))
        Files.writeString(source.resolve("bin/pilot.bat"),"Invented Windows fixture; never launch\n")
        for(component in pilotComponents)Files.writeString(source.resolve("lib/$component-0.1.0.jar"),"Invented jar bytes $component\n")
        Files.writeString(source.resolve("lib/invented-runtime-1.jar"),"Invented third-party runtime dependency")
    }
    fun service(at: (InstallStep)->Unit = {})=ReleaseService(true,at)
    fun manifest()=service().describe(source,metadata)
    fun install(manifest: ReleaseManifest=manifest(),service: ReleaseService=service())=
        service.install(source,manifest.encode(),manifest.id,configuration)
    fun final(id: String)=catalog.resolve(id)
    fun sourceBytes()=Files.walk(source).use { all->all.filter{Files.isRegularFile(it,LinkOption.NOFOLLOW_LINKS)}.toList().associate{source.relativize(it).toString() to Files.readAllBytes(it).toList()} }
    fun stages()=Files.list(catalog).use{it.filter{p->p.fileName.toString().startsWith("staging-")}.toList()}
    override fun close() {
        // Test-owned fixtures only; production never deletes or unseals a release.
        Files.walk(root).use{all->all.toList().forEach{
            if(!Files.isSymbolicLink(it))Files.setPosixFilePermissions(it,PosixFilePermissions.fromString(if(Files.isDirectory(it))"rwx------" else "rw-------"))
        }}
        root.toFile().deleteRecursively()
    }
}
private fun fails(code: ReleaseCode,action: ()->Any?) {
    val error=runCatching(action).exceptionOrNull()
    check(error is ReleaseFailure && error.code==code){"Expected $code; observed ${(error as? ReleaseFailure)?.code}"}
}
private fun fullManifestRoundTripAndDeterministicIdentity()=Fixture().use { f->
    val manifest=f.manifest();val encoded=manifest.encode()
    check(ReleaseManifest.parse(encoded).encode().contentEquals(encoded))
    check(ReleaseManifest(f.metadata,manifest.files.reversed()).id==manifest.id)
    check(manifest.files.size==13 && manifest.files.sumOf{it.bytes}>0)
    check(manifest.files.count{it.executable}==1 && "admission=legacy-unmanaged" in encoded.toString(Charsets.US_ASCII))
    val copy=manifest.files.toMutableList();val frozen=ReleaseManifest(f.metadata,copy);copy.clear();check(frozen.id==manifest.id)
}
private fun identityBindsEveryPayloadAndMetadataField()=Fixture().use { f->
    val manifest=f.manifest()
    val changed=listOf(manifest.metadata.copy(label="invented-B"),manifest.metadata.copy(sourceCommit="b".repeat(40)),
        manifest.metadata.copy(os=ReleaseOs.WINDOWS),manifest.metadata.copy(arch=if(f.metadata.arch==ReleaseArch.AMD64)ReleaseArch.ARM64 else ReleaseArch.AMD64))
    changed.forEach{check(ReleaseManifest(it,manifest.files).id!=manifest.id)}
    Files.writeString(f.source.resolve("lib/invented-runtime-1.jar"),"Invented changed dependency")
    check(f.manifest().id!=manifest.id)
}
private fun canonicalParserRefusesAliasesDuplicatesAndUnknownCapabilities()=Fixture().use { f->
    val text=f.manifest().encode().toString(Charsets.US_ASCII)
    val malformed=listOf(text.replace("java=21","java=22"),text.replace("legacy-unmanaged","managed"),text.replace("files=13","files=14"),
        text+"extra\n",text.replace("label=invented-A","label=invented-A\nlabel=invented-A"),text.replace("\nEND\n","\nEND\r\n"))
    malformed.forEach{check(runCatching{ReleaseManifest.parse(it.toByteArray())}.isFailure)}
    check(runCatching{ReleaseManifest.parse(ByteArray(MANIFEST_LIMIT+1))}.isFailure)
}
private fun portableNamespaceAndComponentClosureAreStrict()=Fixture().use { f->
    for(name in listOf("../escape","/absolute","lib/CON.jar","lib/a:b.jar","lib/a\\b.jar","lib/nul.txt","lib/x.","lib/../x.jar","lib//x.jar"))
        fails(ReleaseCode.UNSAFE_PATH){portablePath(name)}
    val manifest=f.manifest()
    fails(ReleaseCode.INVALID_INPUT){ReleaseManifest(f.metadata,manifest.files.filterNot{it.path.startsWith("lib/runner-")})}
    fails(ReleaseCode.INVALID_INPUT){ReleaseManifest(f.metadata,manifest.files+manifest.files.first().copy(path="BIN/PILOT"))}
    fails(ReleaseCode.INVALID_INPUT){ReleaseManifest(f.metadata,manifest.files.map{if(it.path=="bin/pilot")it.copy(executable=false)else it})}
}
private fun stagedCopyPublishesSealedFullTreeAndLeavesSourceUnchanged()=Fixture().use { f->
    val before=f.sourceBytes();val manifest=f.manifest();val receipt=f.install(manifest)
    check(receipt.state==InstallState.INSTALLED && receipt.releaseId==manifest.id)
    check(f.sourceBytes()==before && f.stages().isEmpty())
    val installed=f.final(manifest.id)
    for(file in manifest.files) {
        check(Files.readAllBytes(f.source.resolve(file.path)).contentEquals(Files.readAllBytes(installed.resolve(file.path))))
        check(Files.getAttribute(f.source.resolve(file.path),"unix:ino")!=Files.getAttribute(installed.resolve(file.path),"unix:ino"))
        check(Files.getPosixFilePermissions(installed.resolve(file.path))==PosixFilePermissions.fromString(if(file.executable)"r-x------"else"r--------"))
    }
    check(Files.getPosixFilePermissions(installed)==PosixFilePermissions.fromString("r-x------"))
    check(f.service().verify(f.configuration,manifest.id).releaseId==manifest.id)
    check(!Files.exists(f.root.resolve("mission.bin")) && !Files.exists(f.root.resolve("default")))
}
private fun approvedDigestRequiredBeforeAnySourceReadOrStage()=Fixture().use { f->
    val manifest=f.manifest()
    fails(ReleaseCode.INTEGRITY){f.service().install(f.root.resolve("not-opened"),manifest.encode(),"c".repeat(64),f.configuration)}
    check(f.stages().isEmpty() && !Files.exists(f.catalog.resolve(".install.lock")))
}
private fun exactIdempotenceRehashesPayloadAndModes()=Fixture().use { f->
    val manifest=f.manifest();f.install(manifest)
    check(f.install(manifest).state==InstallState.ALREADY_INSTALLED)
    val file=f.final(manifest.id).resolve("lib/runner-0.1.0.jar")
    Files.setPosixFilePermissions(file,PosixFilePermissions.fromString("rw-------"))
    fails(ReleaseCode.INTEGRITY){f.install(manifest)}
    Files.writeString(file,"Invented corruption");Files.setPosixFilePermissions(file,PosixFilePermissions.fromString("r--------"))
    fails(ReleaseCode.INTEGRITY){f.service().verify(f.configuration,manifest.id)}
    check(f.stages().isEmpty())
}
private fun parallelVersionsDoNotChangeEarlierRelease()=Fixture().use { f->
    val a=f.manifest();f.install(a);val old=Files.readAllBytes(f.final(a.id).resolve(MANIFEST))
    Files.writeString(f.source.resolve("lib/runner-0.1.0.jar"),"Invented B runner")
    val b=f.manifest();f.install(b)
    check(a.id!=b.id && Files.exists(f.final(a.id)) && Files.exists(f.final(b.id)))
    check(old.contentEquals(Files.readAllBytes(f.final(a.id).resolve(MANIFEST))))
    check(f.service().verify(f.configuration,a.id).releaseId==a.id)
}
private fun extraAndMissingTreeEntriesNeverBecomeReady() {
    Fixture().use { f->
        val manifest=f.manifest();Files.writeString(f.source.resolve("lib/unapproved-1.jar"),"Invented unexpected jar")
        fails(ReleaseCode.INTEGRITY){f.install(manifest)}
        check(!Files.exists(f.final(manifest.id)))
    }
    Fixture().use { f->
        val manifest=f.manifest();Files.delete(f.source.resolve("lib/core-0.1.0.jar"))
        fails(ReleaseCode.INTEGRITY){f.install(manifest)}
    }
    Fixture().use { f->
        Files.createDirectory(f.source.resolve("unexpected"))
        fails(ReleaseCode.UNSAFE_PATH){f.manifest()}
    }
}
private fun symlinksHardlinksAndLinkedAncestorsAreRefused() {
    Fixture().use { f->
        val file=f.source.resolve("lib/core-0.1.0.jar");Files.delete(file);Files.createSymbolicLink(file,f.source.resolve("lib/runner-0.1.0.jar"))
        fails(ReleaseCode.UNSAFE_PATH){f.manifest()}
    }
    Fixture().use { f->
        val file=f.source.resolve("lib/core-0.1.0.jar");Files.delete(file);Files.createLink(file,f.source.resolve("lib/runner-0.1.0.jar"))
        fails(ReleaseCode.UNSAFE_PATH){f.manifest()}
    }
    Fixture().use { f->
        val alias=f.root.resolve("alias");Files.createSymbolicLink(alias,f.source)
        fails(ReleaseCode.UNSAFE_PATH){f.service().describe(alias,f.metadata)}
    }
}
private fun sourceMutationAfterInventoryFailsBeforePublication()=Fixture().use { f->
    val manifest=f.manifest()
    val service=f.service { if(it==InstallStep.SOURCE_VERIFIED)Files.writeString(f.source.resolve("lib/core-0.1.0.jar"),"Invented replacement") }
    fails(ReleaseCode.INTEGRITY){f.install(manifest,service)}
    check(!Files.exists(f.final(manifest.id)) && f.stages().size==1)
}
private fun lateTreeAdditionCannotHideBehindManifest()=Fixture().use { f->
    val manifest=f.manifest()
    val service=f.service { if(it==InstallStep.SEALED)Files.writeString(f.source.resolve("lib/new-1.jar"),"Invented late jar") }
    fails(ReleaseCode.INTEGRITY){f.install(manifest,service)}
    check(!Files.exists(f.final(manifest.id)) && f.stages().size==1)
}
private fun foreignTargetAndIncompleteReleaseAreNeverOverwritten()=Fixture().use { f->
    val manifest=f.manifest()
    val service=f.service { if(it==InstallStep.BEFORE_PUBLISH){Files.createDirectory(f.final(manifest.id));Files.writeString(f.final(manifest.id).resolve("foreign"),"Invented foreign sentinel")} }
    fails(ReleaseCode.CONFLICT){f.install(manifest,service)}
    check(Files.readString(f.final(manifest.id).resolve("foreign"))=="Invented foreign sentinel")
    fails(ReleaseCode.IO){f.install(manifest)}
    check(f.stages().size==1)
}
private fun durableCheckpointsPreserveUncertaintyAndRetryWithoutOverwrite() {
    for(step in InstallStep.entries.filter{it!=InstallStep.AFTER_PUBLISH})Fixture().use { f->
        val manifest=f.manifest()
        fails(ReleaseCode.IO){f.install(manifest,f.service{if(it==step)error("Invented interruption")})}
        check(!Files.exists(f.final(manifest.id)))
        check(f.install(manifest).state==InstallState.INSTALLED)
    }
    Fixture().use { f->
        val manifest=f.manifest()
        fails(ReleaseCode.PUBLICATION_UNCERTAIN){f.install(manifest,f.service{if(it==InstallStep.AFTER_PUBLISH)error("Invented lost acknowledgment")})}
        check(Files.exists(f.final(manifest.id)))
        check(f.install(manifest).state==InstallState.ALREADY_INSTALLED)
    }
}
private fun markerPrivatePermissionsAndPersistenceAreRequired()=Fixture().use { f->
    val manifest=f.manifest()
    Files.writeString(f.catalog.resolve(".breed-versions-id"),"${UUID.randomUUID()}\n")
    fails(ReleaseCode.CONFLICT){f.install(manifest)}
    Files.writeString(f.catalog.resolve(".breed-versions-id"),"${f.identity}\n")
    Files.setPosixFilePermissions(f.catalog,PosixFilePermissions.fromString("rwxr-xr-x"))
    fails(ReleaseCode.UNSAFE_PATH){f.install(manifest)}
    Files.setPosixFilePermissions(f.catalog,PosixFilePermissions.fromString("rwx------"))
    fails(ReleaseCode.UNSAFE_PATH){ReleaseService().install(f.source,manifest.encode(),manifest.id,f.configuration)}
    fails(ReleaseCode.UNSAFE_PATH){f.service().install(f.source,manifest.encode(),manifest.id,f.configuration.copy(localPersistentConfirmed=false))}
}
private fun markerChangeBeforePublishRetainsUnpublishedStage()=Fixture().use { f->
    val manifest=f.manifest()
    fails(ReleaseCode.CONFLICT){f.install(manifest,f.service{if(it==InstallStep.BEFORE_PUBLISH)Files.writeString(f.catalog.resolve(".breed-versions-id"),"${UUID.randomUUID()}\n")})}
    check(!Files.exists(f.final(manifest.id)) && f.stages().size==1)
}
private fun resourceLimitsRejectOversizeAndRetainedBudget()=Fixture().use { f->
    fails(ReleaseCode.BUDGET){f.service().describe(f.source,f.metadata,ReleaseLimits(files=2))}
    fails(ReleaseCode.BUDGET){f.service().describe(f.source,f.metadata,ReleaseLimits(fileBytes=2))}
    val manifest=f.manifest()
    fails(ReleaseCode.BUDGET){f.service().install(f.source,manifest.encode(),manifest.id,f.configuration.copy(limits=ReleaseLimits(storedBytes=32)))}
    check(f.stages().isEmpty())
}
private fun catalogLockIsNonblockingAndDoesNotDropAnotherHolder()=Fixture().use { f->
    val manifest=f.manifest();val acquired=CountDownLatch(1);val release=CountDownLatch(1)
    var failure: Throwable?=null
    val holder=thread {
        try{f.install(manifest,f.service{if(it==InstallStep.STAGE_CREATED){acquired.countDown();check(release.await(5,TimeUnit.SECONDS))}})}catch(e:Throwable){failure=e}
    }
    check(acquired.await(5,TimeUnit.SECONDS))
    try{fails(ReleaseCode.BUSY){f.install(manifest)}}finally{release.countDown();holder.join()}
    check(failure==null && f.install(manifest).state==InstallState.ALREADY_INSTALLED)
}
private fun sourceAndCatalogOverlapAndUnsupportedTargetAreInert()=Fixture().use { f->
    val manifest=f.manifest()
    fails(ReleaseCode.UNSAFE_PATH){f.service().install(f.source,manifest.encode(),manifest.id,f.configuration.copy(root=f.source))}
    val windows=ReleaseManifest(f.metadata.copy(os=ReleaseOs.WINDOWS),manifest.files)
    fails(ReleaseCode.UNSUPPORTED){f.service().install(f.root.resolve("never-opened"),windows.encode(),windows.id,f.configuration)}
    check(!Files.exists(f.catalog.resolve(".install.lock")))
}
private fun verificationChecksManifestReadyAndUnexpectedFiles()=Fixture().use { f->
    val manifest=f.manifest();f.install(manifest);val target=f.final(manifest.id)
    Files.setPosixFilePermissions(target,PosixFilePermissions.fromString("rwx------"))
    Files.writeString(target.resolve("extra"),"Invented unexpected entry")
    fails(ReleaseCode.INTEGRITY){f.service().verify(f.configuration,manifest.id)}
    Files.delete(target.resolve("extra"));Files.setPosixFilePermissions(target,PosixFilePermissions.fromString("r-x------"))
    val ready=target.resolve(READY);Files.setPosixFilePermissions(ready,PosixFilePermissions.fromString("rw-------"));Files.writeString(ready,"Invented corrupt ready")
    fails(ReleaseCode.INTEGRITY){f.service().verify(f.configuration,manifest.id)}
}
private fun quietCommand(args: Array<String>,service: ReleaseService): Int {
    val out=ByteArrayOutputStream();val err=ByteArrayOutputStream();val oldOut=System.out;val oldErr=System.err
    try{System.setOut(PrintStream(out));System.setErr(PrintStream(err));return releaseCommand(args,service).also{check(out.size()==0 && err.size()==0)}}
    finally{System.setOut(oldOut);System.setErr(oldErr)}
}
private fun inProcessCommandsOnlyWriteExplicitPrivateReportsAndCatalog()=Fixture().use { f->
    val args=arrayOf("describe","--source",f.source.toString(),"--commit",f.metadata.sourceCommit,"--label",f.metadata.label,"--os","LINUX","--arch",f.metadata.arch.name,"--report",f.report.toString())
    check(quietCommand(args,f.service())==0)
    val manifest=f.manifest()
    check(Files.readString(f.report.resolve("release.sha256"))==manifest.id+"\n")
    check(quietCommand(args,f.service())==34)
    check(quietCommand(arrayOf("import","--source",f.source.toString(),"--manifest",f.report.resolve("release.manifest").toString(),"--approved",manifest.id,"--catalog",f.catalog.toString(),"--catalog-id",f.identity.toString(),"--local-persistent-confirmed"),f.service())==0)
    check(quietCommand(arrayOf("verify","--catalog",f.catalog.toString(),"--catalog-id",f.identity.toString(),"--release",manifest.id,"--local-persistent-confirmed"),f.service())==0)
    check(quietCommand(arrayOf("run","invented"),f.service())==20)
    check(quietCommand(arrayOf("describe","invented-private-path"),f.service())==20)
}
private fun interruptionIsFixedAndPreservesNoReady()=Fixture().use { f->
    val manifest=f.manifest()
    try{Thread.currentThread().interrupt();fails(ReleaseCode.INTERRUPTED){f.install(manifest)}}finally{Thread.interrupted()}
    check(!Files.exists(f.final(manifest.id)))
}
private fun lockAliasesAndEntryModeDriftFailClosed() {
    Fixture().use { f->
        val manifest=f.manifest()
        val original=f.root.resolve("unrelated-lock");Files.writeString(original,"")
        Files.setPosixFilePermissions(original,PosixFilePermissions.fromString("rw-------"))
        Files.createLink(f.catalog.resolve(".install.lock"),original)
        fails(ReleaseCode.UNSAFE_PATH){f.install(manifest)}
        check(f.stages().isEmpty())
    }
    Fixture().use { f->
        val manifest=f.manifest()
        Files.setPosixFilePermissions(f.source.resolve("bin/pilot"),PosixFilePermissions.fromString("rw-------"))
        fails(ReleaseCode.INVALID_INPUT){f.install(manifest)}
        check(!Files.exists(f.catalog.resolve(".install.lock")))
    }
}

private fun oversizedManifestIsRejectedBeforeCopyHashOrFilesystem()=Fixture().use { f->
    val bytes=ByteArray(MANIFEST_LIMIT+1)
    fails(ReleaseCode.BUDGET){f.service().install(f.root.resolve("never-opened"),bytes,"a".repeat(64),f.configuration)}
    check(!Files.exists(f.catalog.resolve(".install.lock")) && f.stages().isEmpty())
}
private fun retainedEntryQuotaReservesLockAndStagingBeforeMutation() {
    Fixture().use { f->
        val manifest=f.manifest();val full=f.configuration.copy(limits=ReleaseLimits(rootEntries=1))
        fails(ReleaseCode.BUDGET){f.service().install(f.source,manifest.encode(),manifest.id,full)}
        check(Files.list(f.catalog).use{it.count()}==1L && !Files.exists(f.catalog.resolve(".install.lock")))
    }
    Fixture().use { f->
        val manifest=f.manifest();val full=f.configuration.copy(limits=ReleaseLimits(rootEntries=2))
        fails(ReleaseCode.BUDGET){f.service().install(f.source,manifest.encode(),manifest.id,full)}
        check(Files.list(f.catalog).use{it.count()}==2L && f.stages().isEmpty())
    }
    Fixture().use { f->
        val manifest=f.manifest();val oneSlot=f.configuration.copy(limits=ReleaseLimits(rootEntries=3))
        check(f.service().install(f.source,manifest.encode(),manifest.id,oneSlot).state==InstallState.INSTALLED)
        check(Files.list(f.catalog).use{it.count()}==3L)
        check(f.service().install(f.source,manifest.encode(),manifest.id,oneSlot).state==InstallState.ALREADY_INSTALLED)
        Files.writeString(f.source.resolve("lib/core-0.1.0.jar"),"Invented B while catalog full")
        val next=f.manifest()
        fails(ReleaseCode.BUDGET){f.service().install(f.source,next.encode(),next.id,oneSlot)}
        check(Files.list(f.catalog).use{it.count()}==3L && !Files.exists(f.final(next.id)))
    }
}

fun main() {
    check(System.getProperty("os.name").lowercase().startsWith("linux")){"Native Linux component profile required; Windows is explicitly unsupported"}
    val checks=listOf(::fullManifestRoundTripAndDeterministicIdentity,::identityBindsEveryPayloadAndMetadataField,
        ::canonicalParserRefusesAliasesDuplicatesAndUnknownCapabilities,::portableNamespaceAndComponentClosureAreStrict,
        ::stagedCopyPublishesSealedFullTreeAndLeavesSourceUnchanged,::approvedDigestRequiredBeforeAnySourceReadOrStage,
        ::exactIdempotenceRehashesPayloadAndModes,::parallelVersionsDoNotChangeEarlierRelease,
        ::extraAndMissingTreeEntriesNeverBecomeReady,::symlinksHardlinksAndLinkedAncestorsAreRefused,
        ::sourceMutationAfterInventoryFailsBeforePublication,::lateTreeAdditionCannotHideBehindManifest,
        ::foreignTargetAndIncompleteReleaseAreNeverOverwritten,::durableCheckpointsPreserveUncertaintyAndRetryWithoutOverwrite,
        ::markerPrivatePermissionsAndPersistenceAreRequired,::markerChangeBeforePublishRetainsUnpublishedStage,
        ::resourceLimitsRejectOversizeAndRetainedBudget,::catalogLockIsNonblockingAndDoesNotDropAnotherHolder,
        ::sourceAndCatalogOverlapAndUnsupportedTargetAreInert,::verificationChecksManifestReadyAndUnexpectedFiles,
        ::inProcessCommandsOnlyWriteExplicitPrivateReportsAndCatalog,::interruptionIsFixedAndPreservesNoReady,
        ::lockAliasesAndEntryModeDriftFailClosed,::oversizedManifestIsRejectedBeforeCopyHashOrFilesystem,
        ::retainedEntryQuotaReservesLockAndStagingBeforeMutation)
    checks.forEach{it();println("PASS ${it.name}")}
    println("PASS versions: ${checks.size} focused synthetic Linux component scenarios; no release/app/provider/E2E or real data")
}
