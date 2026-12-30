$ErrorActionPreference = 'Stop'
try {
    Remove-Item Env:JAVA_TOOL_OPTIONS, Env:JDK_JAVA_OPTIONS, Env:_JAVA_OPTIONS -ErrorAction SilentlyContinue
    $root = Split-Path -Parent $PSScriptRoot
    & java '-Xmx256m' '-XX:ActiveProcessorCount=2' '-cp' "$root/lib/*" 'org.evoleq.breed.versions.MainKt' @args *> $null
    exit $LASTEXITCODE
} catch { exit 38 }
