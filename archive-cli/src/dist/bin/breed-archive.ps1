# Run only in an owner-controlled terminal. Do not forward inventory output to AI systems.
try {
    [Console]::SetOut([System.IO.TextWriter]::Null)
    [Console]::SetError([System.IO.TextWriter]::Null)
    $ErrorActionPreference = 'Stop'
    Set-PSDebug -Off
    foreach ($name in @('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'JAVA_OPTS', 'CLASSPATH')) {
        [Environment]::SetEnvironmentVariable($name, $null, 'Process')
    }
    $appHome = Split-Path -Parent $PSScriptRoot
    $java = 'java.exe'
    if ($env:JAVA_HOME) { $java = Join-Path $env:JAVA_HOME 'bin/java.exe' }
    & $java '-Xmx256m' '-XX:ActiveProcessorCount=2' '-cp' (Join-Path $appHome 'lib/*') 'org.evoleq.breed.archive.cli.MainKt' @args *> $null
    exit $LASTEXITCODE
} catch { exit 30 }
