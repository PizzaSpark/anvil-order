# Builds the mod using the tools in the workspace's .tools folder (found by walking up)
#   .tools\jdk-25         Java 25 used to run Gradle and compile
#   .tools\gradle-home    Gradle's downloads and caches (Gradle, Minecraft, Fabric)
#
# Usage:  .\build.ps1             (same as .\build.ps1 build)
#         .\build.ps1 runClient   (any Gradle task works)
# The built mod ends up in build\libs.

# Walk up from this folder to the workspace's .tools (works from mods\<mod> or any depth).
$dir = $PSScriptRoot
while ($dir -and -not (Test-Path (Join-Path $dir '.tools'))) { $dir = Split-Path $dir -Parent }
if (-not $dir) {
    Write-Error "No .tools folder found above $PSScriptRoot"
    exit 1
}
$tools = Join-Path $dir '.tools'
$jdk = Join-Path $tools 'jdk-25'
if (-not (Test-Path (Join-Path $jdk 'bin\javac.exe'))) {
    Write-Error "Java 25 not found at $jdk"
    exit 1
}

[string[]]$tasks = if ($args.Count -gt 0) { $args } else { 'build' }

$oldJavaHome = $env:JAVA_HOME
$oldGradleHome = $env:GRADLE_USER_HOME
try {
    $env:JAVA_HOME = $jdk
    $env:GRADLE_USER_HOME = Join-Path $tools 'gradle-home'
    & (Join-Path $PSScriptRoot 'gradlew.bat') @tasks
    $code = $LASTEXITCODE
} finally {
    $env:JAVA_HOME = $oldJavaHome
    $env:GRADLE_USER_HOME = $oldGradleHome
}
exit $code
