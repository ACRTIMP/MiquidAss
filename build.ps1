[CmdletBinding()]
param([switch]$SkipLint)
$ErrorActionPreference = 'Stop'
$tasks = @(':core:test', ':app:assembleDebug')
if (-not $SkipLint) { $tasks += ':app:lintDebug' }
Push-Location $PSScriptRoot
try {
    & "$PSScriptRoot\gradlew.bat" @tasks '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed: $LASTEXITCODE" }
} finally { Pop-Location }
