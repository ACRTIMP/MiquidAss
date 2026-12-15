[CmdletBinding()]
param([switch]$SkipLint, [switch]$DebugApk)
$ErrorActionPreference = 'Stop'
$variant = if ($DebugApk) { 'Debug' } else { 'Compact' }
$tasks = @(':core:test', ':hook:testDebugUnitTest', ":app:assemble$variant")
if (-not $SkipLint) { $tasks += ":app:lint$variant" }
Push-Location $PSScriptRoot
try {
    & "$PSScriptRoot\gradlew.bat" @tasks '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed: $LASTEXITCODE" }
} finally { Pop-Location }
