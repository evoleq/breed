package org.evoleq.breed.versions

import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.util.UUID
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val quiet=PrintStream(OutputStream.nullOutputStream());System.setOut(quiet);System.setErr(quiet)
    Thread.setDefaultUncaughtExceptionHandler{_,_->}
    exitProcess(releaseCommand(args))
}

/** Fixed status only; all paths/manifest data stay in explicitly private local files. No subcommands launch releases. */
fun releaseCommand(args: Array<String>): Int = releaseCommand(args,ReleaseService())

internal fun releaseCommand(args: Array<String>,service: ReleaseService): Int {
    return try {
        fun path(index: Int)=Path.of(args[index]).toAbsolutePath().normalize()
        fun uuid(index: Int)=UUID.fromString(args[index]).also{require(it.toString()==args[index])}
        when(args.firstOrNull()) {
            "describe", "describe-managed", "describe-switch" -> {
                if(args.size!=13 || args[1]!="--source" || args[3]!="--commit" || args[5]!="--label" || args[7]!="--os" || args[9]!="--arch" || args[11]!="--report")return 20
                val source=path(2);val report=path(12)
                demand(!source.startsWith(report) && !report.startsWith(source),ReleaseCode.UNSAFE_PATH)
                LocalReleaseFiles.privateDirectory(report)
                // Validate fresh output names before opening source payloads.
                for(name in listOf("release.manifest","release.sha256"))demand(!LocalReleaseFiles.exists(report.resolve(name)),ReleaseCode.CONFLICT)
                val manifest=service.describe(source,ReleaseMetadata(args[4],args[6],ReleaseOs.valueOf(args[8]),ReleaseArch.valueOf(args[10])), profile = when (args[0]) { "describe-switch" -> ReleaseProfile.MANAGED_SWITCH; "describe-managed" -> ReleaseProfile.MANAGED_LOCAL; else -> ReleaseProfile.LEGACY })
                LocalReleaseFiles.write(report.resolve("release.manifest"),manifest.encode())
                LocalReleaseFiles.write(report.resolve("release.sha256"),(manifest.id+"\n").toByteArray(Charsets.US_ASCII))
            }
            "import" -> {
                if(args.size!=12 || args[11]!="--local-persistent-confirmed" || args[1]!="--source" || args[3]!="--manifest" || args[5]!="--approved" || args[7]!="--catalog" || args[9]!="--catalog-id")return 20
                demand(isHash(args[6]),ReleaseCode.INVALID_INPUT)
                val source=path(2);val manifest=path(4);val catalog=ReleaseCatalog(path(8),uuid(10),true)
                demand(!manifest.startsWith(source) && !manifest.startsWith(catalog.root),ReleaseCode.UNSAFE_PATH)
                service.install(source,LocalReleaseFiles.bytes(manifest,MANIFEST_LIMIT),args[6],catalog)
            }
            "verify" -> {
                if(args.size!=8 || args[7]!="--local-persistent-confirmed" || args[1]!="--catalog" || args[3]!="--catalog-id" || args[5]!="--release")return 20
                service.verify(ReleaseCatalog(path(2),uuid(4),true),args[6])
            }
            else ->return 20
        }
        0
    }catch(e: ReleaseFailure){when(e.code){
        ReleaseCode.INVALID_INPUT->20;ReleaseCode.UNSUPPORTED->30;ReleaseCode.UNSAFE_PATH->31;ReleaseCode.CHANGED->32
        ReleaseCode.BUDGET->33;ReleaseCode.CONFLICT,ReleaseCode.INTEGRITY->34;ReleaseCode.BUSY->35
        ReleaseCode.PUBLICATION_UNCERTAIN->36;ReleaseCode.INTERRUPTED->37;ReleaseCode.IO->38
    }}catch(_:Exception){20}
}
